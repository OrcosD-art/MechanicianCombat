package com.tk.gun.neoforge;

import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/**
 * Fabric-side shim for {@code com.tk.gun.neoforge.RegistryBridge}, registering
 * directly into Minecraft's built-in registries during mod initialization.
 */
public final class RegistryBridge {
	private RegistryBridge() {
	}

	public static <T> T register(Registry<? super T> registry, Identifier id, T value) {
		return Registry.register(registry, id, value);
	}
}
