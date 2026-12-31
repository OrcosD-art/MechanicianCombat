package com.tk.gun.block;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.UUID;

/**
 * Legacy workstation backpack binding stub retained for screen-handler source
 * compatibility after removing the Accessories dependency. Backpack storage is
 * now integrated directly into the equipped undersuit via {@code BackpackPlatform}.
 */
public final class BackpackWorkstationBinding {
	public static ItemStack equipped(LivingEntity player) {
		return ItemStack.EMPTY;
	}

	public static boolean equip(ServerPlayerEntity player, ItemStack stack,
			UUID bindingId) {
		return false;
	}

	public static boolean update(ServerPlayerEntity player, ItemStack stack) {
		return false;
	}

	public static ItemStack remove(ServerPlayerEntity player) {
		return ItemStack.EMPTY;
	}

	private BackpackWorkstationBinding() {
	}
}
