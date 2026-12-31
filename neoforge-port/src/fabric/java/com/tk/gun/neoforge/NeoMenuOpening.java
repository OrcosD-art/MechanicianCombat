package com.tk.gun.neoforge;

import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Fabric-side shim for {@code com.tk.gun.neoforge.NeoMenuOpening}, delegating
 * directly to Fabric's {@code ExtendedScreenHandlerFactory}-aware {@code openHandledScreen}.
 */
public final class NeoMenuOpening {
	private NeoMenuOpening() {
	}

	public static void openBlock(Object player, Object menuProvider, Object blockPos) {
		if (player instanceof ServerPlayerEntity serverPlayer
				&& menuProvider instanceof NamedScreenHandlerFactory factory) {
			serverPlayer.openHandledScreen(factory);
		}
	}

	public static void openByte(Object player, Object menuProvider, byte value) {
		if (player instanceof ServerPlayerEntity serverPlayer
				&& menuProvider instanceof NamedScreenHandlerFactory factory) {
			serverPlayer.openHandledScreen(factory);
		}
	}
}
