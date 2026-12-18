package com.tk.gun;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Local-only development controls. Public distributions contain the code but
 * do not create the marker, so cooldown, entity-removal and recipe-editor tools
 * are never registered unless the instance is explicitly marked as a test end.
 */
public final class LocalTestTools {
	public static final String MARKER_FILE =
			"mechaniciancombat-local-test-tools.enabled";
	private static final boolean ENABLED = detect();

	public static boolean enabled() {
		return ENABLED;
	}

	private static boolean detect() {
		String property = System.getProperty(
				"mechaniciancombat.localTestTools");
		if ("true".equalsIgnoreCase(property)
				|| "1".equals(property)) {
			return true;
		}
		try {
			Path gameDir = Path.of(
					System.getProperty("user.dir", "."));
			return Files.isRegularFile(
					gameDir.resolve("config").resolve(MARKER_FILE));
		} catch (Throwable ignored) {
			return false;
		}
	}

	private LocalTestTools() {
	}
}
