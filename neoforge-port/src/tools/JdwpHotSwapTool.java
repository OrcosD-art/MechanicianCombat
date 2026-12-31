import com.sun.jdi.Bootstrap;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lightweight JDK 21 JDI HotSwap client.
 * Compares remapped .class entries against a hash snapshot (or baseline JAR)
 * and pushes only modified, already-loaded classes to a running Minecraft JVM
 * via JDWP {@code VirtualMachine#redefineClasses}.
 */
public final class JdwpHotSwapTool {
	private JdwpHotSwapTool() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length < 4) {
			System.err.println("Usage: JdwpHotSwapTool <host> <port> <remappedClassesJar> <snapshotTsv> [baselineJar] [--force-all]");
			System.exit(2);
		}
		String host = args[0];
		String port = args[1];
		Path classesJar = Path.of(args[2]);
		Path snapshotFile = Path.of(args[3]);
		Path baselineJar = null;
		boolean forceAll = false;
		for (int i = 4; i < args.length; i++) {
			if ("--force-all".equals(args[i])) {
				forceAll = true;
			} else if (!args[i].isBlank()) {
				baselineJar = Path.of(args[i]);
			}
		}

		if (!Files.isRegularFile(classesJar)) {
			System.err.println("[HotSwap] Classes jar not found: " + classesJar);
			System.exit(1);
		}

		Map<String, byte[]> incomingBytes = readClasses(classesJar);
		Map<String, String> incomingHashes = new TreeMap<>();
		for (Map.Entry<String, byte[]> e : incomingBytes.entrySet()) {
			incomingHashes.put(e.getKey(), sha256Hex(e.getValue()));
		}

		Map<String, String> snapshot = loadSnapshot(snapshotFile, baselineJar);

		Map<String, byte[]> changed = new LinkedHashMap<>();
		for (Map.Entry<String, byte[]> e : incomingBytes.entrySet()) {
			String entryName = e.getKey();
			String newHash = incomingHashes.get(entryName);
			String oldHash = snapshot.get(entryName);
			if (forceAll || !newHash.equals(oldHash)) {
				changed.put(entryName, e.getValue());
			}
		}

		if (changed.isEmpty()) {
			System.out.println("[HotSwap] No bytecode changes detected; nothing to push.");
			return;
		}

		System.out.printf("[HotSwap] Detected %d modified class file(s). Connecting to %s:%s...%n",
				changed.size(), host, port);

		VirtualMachine vm = attach(host, port);
		long startedNs = System.nanoTime();
		try {
			if (!vm.canRedefineClasses()) {
				System.err.println("[HotSwap] Target JVM does not support class redefinition.");
				System.exit(1);
			}

			Map<ReferenceType, byte[]> toRedefine = new LinkedHashMap<>();
			Map<ReferenceType, String> refToEntry = new LinkedHashMap<>();
			List<String> mixinWarnings = new ArrayList<>();
			List<String> notLoaded = new ArrayList<>();

			for (Map.Entry<String, byte[]> e : changed.entrySet()) {
				String entryName = e.getKey();
				String binaryName = entryName.substring(0, entryName.length() - 6).replace('/', '.');
				if (binaryName.startsWith("com.tk.gun.mixin.")) {
					mixinWarnings.add(binaryName);
					continue;
				}
				List<ReferenceType> loaded = vm.classesByName(binaryName);
				if (loaded.isEmpty()) {
					notLoaded.add(binaryName);
					continue;
				}
				for (ReferenceType ref : loaded) {
					toRedefine.put(ref, e.getValue());
					refToEntry.put(ref, entryName);
				}
			}

			if (!mixinWarnings.isEmpty()) {
				System.out.println("[HotSwap][WARN] Mixin classes are woven at startup and require a game restart:");
				for (String name : mixinWarnings) {
					System.out.println("  - " + name);
				}
			}

			if (toRedefine.isEmpty()) {
				System.out.printf("[HotSwap] None of the %d changed non-Mixin class(es) are loaded in the running JVM yet.%n",
						notLoaded.size());
				if (!notLoaded.isEmpty()) {
					for (int i = 0; i < Math.min(8, notLoaded.size()); i++) {
						System.out.println("  (unloaded) " + notLoaded.get(i));
					}
					if (notLoaded.size() > 8) {
						System.out.printf("  ... and %d more%n", notLoaded.size() - 8);
					}
				}
				return;
			}

			List<String> succeeded = new ArrayList<>();
			Map<String, String> failed = new LinkedHashMap<>();
			try {
				vm.redefineClasses(toRedefine);
				for (Map.Entry<ReferenceType, String> e : refToEntry.entrySet()) {
					String entryName = e.getValue();
					snapshot.put(entryName, incomingHashes.get(entryName));
					succeeded.add(e.getKey().name());
				}
			} catch (UnsupportedOperationException batchEx) {
				System.out.println("[HotSwap] Batch redefine rejected (" + batchEx.getMessage()
						+ "); retrying per class so compatible classes still apply...");
				for (Map.Entry<ReferenceType, byte[]> e : toRedefine.entrySet()) {
					ReferenceType ref = e.getKey();
					String entryName = refToEntry.get(ref);
					try {
						vm.redefineClasses(Map.of(ref, e.getValue()));
						snapshot.put(entryName, incomingHashes.get(entryName));
						succeeded.add(ref.name());
					} catch (UnsupportedOperationException | NoClassDefFoundError | VerifyError singleEx) {
						failed.put(ref.name(), singleEx.getMessage() == null
								? singleEx.getClass().getSimpleName() : singleEx.getMessage());
					}
				}
			}

			saveSnapshot(snapshotFile, snapshot);
			long elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L;

			if (!succeeded.isEmpty()) {
				System.out.printf("[HotSwap] OK: redefined %d class(es) in %d ms:%n",
						succeeded.size(), elapsedMs);
				for (String name : succeeded) {
					System.out.println("  + " + name);
				}
			}
			if (!notLoaded.isEmpty()) {
				System.out.printf("[HotSwap] Skipped %d unloaded class(es).%n", notLoaded.size());
			}
			if (!failed.isEmpty()) {
				System.err.println("[HotSwap] Failed to redefine " + failed.size()
						+ " class(es) (schema changes such as new/removed methods, fields, or lambdas require a game restart or JBR 21 with -XX:+AllowEnhancedClassRedefinition):");
				for (Map.Entry<String, String> f : failed.entrySet()) {
					System.err.println("  ! " + f.getKey() + " -> " + f.getValue());
				}
				System.exit(1);
			}
		} finally {
			try {
				vm.dispose();
			} catch (Throwable ignored) {
			}
		}
	}

	private static VirtualMachine attach(String host, String port) {
		AttachingConnector socketConnector = null;
		for (AttachingConnector connector : Bootstrap.virtualMachineManager().attachingConnectors()) {
			if ("com.sun.jdi.SocketAttach".equals(connector.name())) {
				socketConnector = connector;
				break;
			}
		}
		if (socketConnector == null) {
			throw new IllegalStateException("com.sun.jdi.SocketAttach connector not found in JDK");
		}
		Map<String, Connector.Argument> args = socketConnector.defaultArguments();
		args.get("hostname").setValue(host);
		args.get("port").setValue(port);
		if (args.containsKey("timeout")) {
			args.get("timeout").setValue("3000");
		}
		try {
			return socketConnector.attach(args);
		} catch (Exception ex) {
			System.err.println("[HotSwap] Could not connect to Minecraft JDWP at " + host + ":" + port
					+ " (" + ex.getMessage() + ")");
			System.err.println("[HotSwap] Launch Minecraft with JVM argument:");
			System.err.println("          -agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:" + port);
			System.exit(1);
			return null;
		}
	}

	private static Map<String, byte[]> readClasses(Path jarPath) throws IOException {
		Map<String, byte[]> classes = new TreeMap<>();
		try (ZipFile zip = new ZipFile(jarPath.toFile())) {
			var entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
					continue;
				}
				try (InputStream in = zip.getInputStream(entry)) {
					classes.put(entry.getName(), in.readAllBytes());
				}
			}
		}
		return classes;
	}

	private static Map<String, String> loadSnapshot(Path snapshotFile, Path baselineJar) throws Exception {
		Map<String, String> map = new TreeMap<>();
		if (Files.isRegularFile(snapshotFile)) {
			for (String line : Files.readAllLines(snapshotFile, StandardCharsets.UTF_8)) {
				int tab = line.indexOf('\t');
				if (tab > 0) {
					map.put(line.substring(0, tab), line.substring(tab + 1));
				}
			}
			return map;
		}
		if (baselineJar != null && Files.isRegularFile(baselineJar)) {
			Map<String, byte[]> base = readClasses(baselineJar);
			for (Map.Entry<String, byte[]> e : base.entrySet()) {
				map.put(e.getKey(), sha256Hex(e.getValue()));
			}
		}
		return map;
	}

	private static void saveSnapshot(Path snapshotFile, Map<String, String> snapshot) throws IOException {
		if (snapshotFile.getParent() != null) {
			Files.createDirectories(snapshotFile.getParent());
		}
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, String> e : snapshot.entrySet()) {
			sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
		}
		Files.writeString(snapshotFile, sb.toString(), StandardCharsets.UTF_8);
	}

	private static String sha256Hex(byte[] data) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		byte[] digest = md.digest(data);
		StringBuilder sb = new StringBuilder(digest.length * 2);
		for (byte b : digest) {
			sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
			sb.append(Character.forDigit(b & 0xF, 16));
		}
		return sb.toString();
	}
}
