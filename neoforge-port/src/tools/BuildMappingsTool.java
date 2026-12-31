import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.MappingWriter;
import net.fabricmc.mappingio.adapter.MappingNsRenamer;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.format.proguard.ProGuardFileReader;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Generates all Tiny v2 mapping tables and PostRemapFixer TSV lookups from
 * official Mojang ProGuard mappings + Fabric Intermediary + Yarn v2 jars.
 *
 * <p>No pre-baked mapping blobs need to be committed to Git.</p>
 */
public final class BuildMappingsTool {
	private BuildMappingsTool() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length < 4) {
			System.err.println("Usage: BuildMappingsTool <client.txt> <intermediary-v2.jar> <yarn-v2.jar> <outDir>");
			System.exit(2);
		}
		Path mojmapTxt = Path.of(args[0]);
		Path intermediaryJar = Path.of(args[1]);
		Path yarnJar = Path.of(args[2]);
		Path outDir = Path.of(args[3]);
		Files.createDirectories(outDir);

		// 1. Read official (obf) <-> mojmap from Mojang ProGuard client.txt
		// ProGuard format maps mojmap (source) -> obf (target); switch source to obf ("official").
		MemoryMappingTree mojTree = new MemoryMappingTree();
		try (BufferedReader reader = Files.newBufferedReader(mojmapTxt, StandardCharsets.UTF_8)) {
			ProGuardFileReader.read(reader, "mojmap", "official", mojTree);
		}
		MemoryMappingTree merged = new MemoryMappingTree();
		mojTree.accept(new MappingSourceNsSwitch(merged, "official"));

		// 2. Merge Fabric intermediary (official -> intermediary)
		readTinyFromJar(intermediaryJar, merged);

		// 3. Switch source namespace to intermediary and merge Yarn (intermediary -> named)
		MemoryMappingTree byIntermediary = new MemoryMappingTree();
		merged.accept(new MappingSourceNsSwitch(byIntermediary, "intermediary"));
		readTinyFromJar(yarnJar, byIntermediary);

		// Build convenient views
		MemoryMappingTree byOfficial = new MemoryMappingTree();
		byIntermediary.accept(new MappingSourceNsSwitch(byOfficial, "official"));

		MemoryMappingTree byYarn = new MemoryMappingTree();
		byIntermediary.accept(new MappingSourceNsSwitch(byYarn, "named"));

		MemoryMappingTree byMojmap = new MemoryMappingTree();
		byIntermediary.accept(new MappingSourceNsSwitch(byMojmap, "mojmap"));

		// 4. Write Tiny v2 files
		writeTwoNsTiny(byOfficial, "official", "mojmap",
				"official", "mojmap", outDir.resolve("obf-mojmap.tiny"));
		writeTwoNsTiny(byOfficial, "official", "intermediary",
				"official", "intermediary", outDir.resolve("obf-intermediary.tiny"));
		writeTwoNsTiny(byIntermediary, "intermediary", "named",
				"intermediary", "named", outDir.resolve("intermediary-yarn.tiny"));
		writeTwoNsTiny(byYarn, "named", "intermediary",
				"named", "intermediary", outDir.resolve("yarn-intermediary.tiny"));
		// NeoForge PostRemapFixer & tiny-remapper expect "named" -> "official" (where official = mojmap)
		writeTwoNsTiny(byYarn, "named", "mojmap",
				"named", "official", outDir.resolve("yarn-mojang.tiny"));
		writeTwoNsTiny(byMojmap, "mojmap", "named",
				"official", "named", outDir.resolve("mojang-yarn.tiny"));

		// 5. Write runtime-annotations.tsv and post-remap-members.tsv for PostRemapFixer
		writePostRemapTsvs(byMojmap,
				outDir.resolve("runtime-annotations.tsv"),
				outDir.resolve("post-remap-members.tsv"));

		System.out.println("Generated all mappings in " + outDir.toAbsolutePath());
	}

	private static void readTinyFromJar(Path jarPath, MemoryMappingTree target) throws Exception {
		try (ZipFile zip = new ZipFile(jarPath.toFile())) {
			ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
			if (entry == null) {
				throw new IllegalStateException("Missing mappings/mappings.tiny in " + jarPath);
			}
			try (InputStream in = zip.getInputStream(entry);
					InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				MappingReader.read(reader, MappingFormat.TINY_2_FILE, target);
			}
		}
	}

	private static void writeTwoNsTiny(MemoryMappingTree tree,
			String srcNs, String dstNs,
			String outSrcNs, String outDstNs,
			Path outFile) throws Exception {
		int dstIdx = tree.getNamespaceId(dstNs);
		if (dstIdx < 0) {
			throw new IllegalStateException("Namespace not found: " + dstNs);
		}
		MemoryMappingTree filtered = new MemoryMappingTree();
		filtered.visitNamespaces(outSrcNs, List.of(outDstNs));
		for (MappingTree.ClassMapping cls : tree.getClasses()) {
			String srcName = cls.getSrcName();
			if (srcName == null) {
				continue;
			}
			String dstName = cls.getDstName(dstIdx);
			if (dstName == null) {
				dstName = srcName;
			}
			filtered.visitClass(srcName);
			filtered.visitDstName(net.fabricmc.mappingio.MappedElementKind.CLASS, 0, dstName);
			// Detect any target field/method names that would collide with another
			// mapped OR unmapped member in the same class (e.g. DimensionType.MIN_Y -> MIN_HEIGHT
			// colliding with unmapped MIN_HEIGHT).
			Map<String, Integer> fieldTargetCounts = new HashMap<>();
			for (MappingTree.FieldMapping field : cls.getFields()) {
				String fSrc = field.getSrcName();
				String fDesc = field.getSrcDesc();
				if (fSrc == null || fDesc == null) {
					continue;
				}
				String fDst = field.getDstName(dstIdx);
				String eff = fDst != null ? fDst : fSrc;
				fieldTargetCounts.merge(eff + '\u0000' + fDesc, 1, Integer::sum);
			}
			for (MappingTree.FieldMapping field : cls.getFields()) {
				String fSrc = field.getSrcName();
				String fDesc = field.getSrcDesc();
				String fDst = field.getDstName(dstIdx);
				if (fSrc == null || fDesc == null || fDst == null || fDst.equals(fSrc)) {
					continue;
				}
				if (fieldTargetCounts.getOrDefault(fDst + '\u0000' + fDesc, 0) > 1) {
					continue;
				}
				filtered.visitField(fSrc, fDesc);
				filtered.visitDstName(net.fabricmc.mappingio.MappedElementKind.FIELD, 0, fDst);
			}
			Map<String, Integer> methodTargetCounts = new HashMap<>();
			for (MappingTree.MethodMapping method : cls.getMethods()) {
				String mSrc = method.getSrcName();
				String mDesc = method.getSrcDesc();
				if (mSrc == null || mDesc == null) {
					continue;
				}
				String mDst = method.getDstName(dstIdx);
				String eff = mDst != null ? mDst : mSrc;
				methodTargetCounts.merge(eff + '\u0000' + mDesc, 1, Integer::sum);
			}
			for (MappingTree.MethodMapping method : cls.getMethods()) {
				String mSrc = method.getSrcName();
				String mDesc = method.getSrcDesc();
				String mDst = method.getDstName(dstIdx);
				if (mSrc == null || mDesc == null || mDst == null || mDst.equals(mSrc)) {
					continue;
				}
				if (methodTargetCounts.getOrDefault(mDst + '\u0000' + mDesc, 0) > 1) {
					continue;
				}
				filtered.visitMethod(mSrc, mDesc);
				filtered.visitDstName(net.fabricmc.mappingio.MappedElementKind.METHOD, 0, mDst);
			}
		}
		filtered.visitEnd();
		try (MappingWriter writer = MappingWriter.create(outFile, MappingFormat.TINY_2_FILE)) {
			filtered.accept(writer);
		}
	}

	private static void writePostRemapTsvs(MemoryMappingTree byMojmap,
			Path runtimeAnnotationsTsv, Path postRemapMembersTsv) throws Exception {
		int intermIdx = byMojmap.getNamespaceId("intermediary");
		int yarnIdx = byMojmap.getNamespaceId("named");
		Set<String> annLines = new HashSet<>();
		Set<String> memberLines = new HashSet<>();

		try (BufferedWriter annOut = Files.newBufferedWriter(runtimeAnnotationsTsv, StandardCharsets.UTF_8);
				BufferedWriter memOut = Files.newBufferedWriter(postRemapMembersTsv, StandardCharsets.UTF_8)) {
			for (MappingTree.ClassMapping cls : byMojmap.getClasses()) {
				String mojCls = cls.getSrcName();
				if (mojCls == null) {
					continue;
				}
				String yarnCls = cls.getDstName(yarnIdx);
				String intermCls = cls.getDstName(intermIdx);
				if (yarnCls != null && annLines.add("C\t" + yarnCls + "\t" + mojCls)) {
					annOut.write("C\t" + yarnCls + "\t" + mojCls);
					annOut.newLine();
				}
				if (intermCls != null && annLines.add("C\t" + intermCls + "\t" + mojCls)) {
					annOut.write("C\t" + intermCls + "\t" + mojCls);
					annOut.newLine();
				}

				for (MappingTree.FieldMapping field : cls.getFields()) {
					String mojName = field.getSrcName();
					String mojDesc = field.getSrcDesc();
					if (mojName == null || mojDesc == null) {
						continue;
					}
					String intermName = field.getDstName(intermIdx);
					String yarnName = field.getDstName(yarnIdx);
					if (intermName != null && annLines.add("F\t" + mojCls + "\t" + intermName + "\t" + mojName)) {
						annOut.write("F\t" + mojCls + "\t" + intermName + "\t" + mojName);
						annOut.newLine();
					}
					if (yarnName != null && !yarnName.equals(intermName)
							&& annLines.add("F\t" + mojCls + "\t" + yarnName + "\t" + mojName)) {
						annOut.write("F\t" + mojCls + "\t" + yarnName + "\t" + mojName);
						annOut.newLine();
					}
					if (yarnName != null && memberLines.add("F\t" + mojCls + "\t" + yarnName + "\t" + mojDesc + "\t" + mojName)) {
						memOut.write("F\t" + mojCls + "\t" + yarnName + "\t" + mojDesc + "\t" + mojName);
						memOut.newLine();
					}
					if (intermName != null && !intermName.equals(yarnName)
							&& memberLines.add("F\t" + mojCls + "\t" + intermName + "\t" + mojDesc + "\t" + mojName)) {
						memOut.write("F\t" + mojCls + "\t" + intermName + "\t" + mojDesc + "\t" + mojName);
						memOut.newLine();
					}
				}

				for (MappingTree.MethodMapping method : cls.getMethods()) {
					String mojName = method.getSrcName();
					String mojDesc = method.getSrcDesc();
					if (mojName == null || mojDesc == null) {
						continue;
					}
					String intermName = method.getDstName(intermIdx);
					String intermDesc = method.getDstDesc(intermIdx);
					String yarnName = method.getDstName(yarnIdx);
					String yarnDesc = method.getDstDesc(yarnIdx);
					if (intermName != null && intermDesc != null) {
						String line = "M\t" + mojCls + "\t" + intermName + intermDesc + "\t" + mojName + mojDesc;
						if (annLines.add(line)) {
							annOut.write(line);
							annOut.newLine();
						}
					}
					if (yarnName != null && yarnDesc != null && !yarnName.equals(intermName)) {
						String line = "M\t" + mojCls + "\t" + yarnName + yarnDesc + "\t" + mojName + mojDesc;
						if (annLines.add(line)) {
							annOut.write(line);
							annOut.newLine();
						}
					}
					if (yarnName != null) {
						String line = "M\t" + mojCls + "\t" + yarnName + "\t" + mojDesc + "\t" + mojName;
						if (memberLines.add(line)) {
							memOut.write(line);
							memOut.newLine();
						}
					}
					if (intermName != null && !intermName.equals(yarnName)) {
						String line = "M\t" + mojCls + "\t" + intermName + "\t" + mojDesc + "\t" + mojName;
						if (memberLines.add(line)) {
							memOut.write(line);
							memOut.newLine();
						}
					}
				}
			}
		}
	}
}
