package com.tk.gun.item;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;

/** Marks only the firework rockets launched by the combat backpack. */
public final class BackpackFireworkData {
	private static final String NO_SELF_DAMAGE = "mechaniciancombat_backpack_no_self_damage";
	private static final String MISSILE_VISUAL = "mechaniciancombat_missile_box_visual";
	private static final String TNT_PAYLOAD = "mechaniciancombat_tnt_missile_payload";

	public static void markNoSelfDamage(ItemStack rocket) {
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, rocket,
				nbt -> nbt.putBoolean(NO_SELF_DAMAGE, true));
	}

	public static boolean preventsSelfDamage(ItemStack rocket) {
		return rocket.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt().getBoolean(NO_SELF_DAMAGE);
	}

	public static void markMissileVisual(ItemStack rocket) {
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, rocket,
				nbt -> nbt.putBoolean(MISSILE_VISUAL, true));
	}

	public static boolean usesMissileVisual(ItemStack rocket) {
		return rocket.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt().getBoolean(MISSILE_VISUAL);
	}

	public static void markTntPayload(ItemStack rocket) {
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, rocket,
				nbt -> nbt.putBoolean(TNT_PAYLOAD, true));
	}

	public static boolean isTntPayload(ItemStack rocket) {
		return rocket.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt().getBoolean(TNT_PAYLOAD);
	}

	private BackpackFireworkData() {
	}
}
