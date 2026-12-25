package com.tk.gun.client;

import net.minecraft.client.MinecraftClient;

import java.util.UUID;

/**
 * Tracks fixed-idle preview state for armor/equipment modification screens.
 * Actual locomotion, backpack flight, and non-weapon skill poses are evaluated
 * directly by GeckoLib {@code PlayerLocomotionRig}.
 */
public final class PlayerLocomotionAnimation {
	private static int fixedPreviewEntityId = -1;

	public static void register() {
	}

	public static void tick(MinecraftClient client) {
		if (client == null || client.world == null) {
			fixedPreviewEntityId = -1;
		}
	}

	public static void beginFixedIdlePreview(int entityId) {
		fixedPreviewEntityId = entityId;
	}

	public static void endFixedIdlePreview(int entityId) {
		if (fixedPreviewEntityId == entityId) {
			fixedPreviewEntityId = -1;
		}
	}

	public static boolean isFixedIdlePreview(int entityId) {
		return fixedPreviewEntityId >= 0 && fixedPreviewEntityId == entityId;
	}

	public static void clear(UUID uuid) {
	}

	public static void clearAll() {
		fixedPreviewEntityId = -1;
	}

	private PlayerLocomotionAnimation() {
	}
}
