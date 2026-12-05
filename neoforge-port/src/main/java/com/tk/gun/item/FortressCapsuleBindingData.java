package com.tk.gun.item;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunServer;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.UUID;

/**
 * Persistent UUID + sequential code (A1..A10, B1..B10, ..., Z1..Z10) binding
 * between a specific Fortress Destroyer Gun and a Fortress Dispatch Capsule.
 */
public final class FortressCapsuleBindingData {
	private static final String GUN_UUID = "mechaniciancombat_fortress_gun_uuid";
	private static final String GUN_CODE = "mechaniciancombat_fortress_gun_code";
	private static final String CAPSULE_GUN_UUID =
			"mechaniciancombat_fortress_capsule_gun_uuid";
	private static final String CAPSULE_GUN_CODE =
			"mechaniciancombat_fortress_capsule_gun_code";

	private FortressCapsuleBindingData() {
	}

	public static boolean isFortressGun(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& TkGunServer.BOWGUN != null
				&& stack.isOf(TkGunServer.BOWGUN);
	}

	public static boolean isFortressCapsule(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.getItem() instanceof BackpackPartItem part
				&& part.kind() == BackpackPartItem.Kind.FORTRESS_CAPSULE;
	}

	public static String formatCode(int index) {
		int safe = Math.max(0, index);
		char letter = (char) ('A' + ((safe / 10) % 26));
		int number = (safe % 10) + 1;
		return letter + Integer.toString(number);
	}

	public static UUID gunUuid(ItemStack gun) {
		if (!isFortressGun(gun)) {
			return null;
		}
		NbtCompound data = customData(gun);
		return data.containsUuid(GUN_UUID) ? data.getUuid(GUN_UUID) : null;
	}

	public static String gunCode(ItemStack gun) {
		if (!isFortressGun(gun)) {
			return "";
		}
		return customData(gun).getString(GUN_CODE);
	}

	public static boolean hasGunBinding(ItemStack gun) {
		return gunUuid(gun) != null && !gunCode(gun).isEmpty();
	}

	public static void setGunBinding(ItemStack gun, UUID uuid, String code) {
		if (!isFortressGun(gun)) {
			return;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, gun, nbt -> {
			if (uuid == null || code == null || code.isEmpty()) {
				nbt.remove(GUN_UUID);
				nbt.remove(GUN_CODE);
			} else {
				nbt.putUuid(GUN_UUID, uuid);
				nbt.putString(GUN_CODE, code);
			}
		});
	}

	public static UUID capsuleGunUuid(ItemStack capsule) {
		if (!isFortressCapsule(capsule)) {
			return null;
		}
		NbtCompound data = customData(capsule);
		return data.containsUuid(CAPSULE_GUN_UUID)
				? data.getUuid(CAPSULE_GUN_UUID) : null;
	}

	public static String capsuleCode(ItemStack capsule) {
		if (!isFortressCapsule(capsule)) {
			return "";
		}
		return customData(capsule).getString(CAPSULE_GUN_CODE);
	}

	public static boolean hasCapsuleBinding(ItemStack capsule) {
		return capsuleGunUuid(capsule) != null && !capsuleCode(capsule).isEmpty();
	}

	public static void setCapsuleBinding(ItemStack capsule, UUID uuid, String code) {
		if (!isFortressCapsule(capsule)) {
			return;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, capsule, nbt -> {
			if (uuid == null || code == null || code.isEmpty()) {
				nbt.remove(CAPSULE_GUN_UUID);
				nbt.remove(CAPSULE_GUN_CODE);
			} else {
				nbt.putUuid(CAPSULE_GUN_UUID, uuid);
				nbt.putString(CAPSULE_GUN_CODE, code);
			}
		});
	}

	/**
	 * Performs right-click binding between a Fortress Dispatch Capsule and a
	 * Fortress Destroyer Gun inside any GUI container.
	 */
	public static boolean bindInContainer(PlayerEntity player,
										  ItemStack capsule, ItemStack gun) {
		if (player == null || !isFortressCapsule(capsule) || !isFortressGun(gun)) {
			return false;
		}
		if (player.getWorld().isClient()) {
			return true;
		}
		if (!(player instanceof ServerPlayerEntity serverPlayer)) {
			return false;
		}
		UUID uuid = gunUuid(gun);
		String code = gunCode(gun);
		if (uuid == null || code.isEmpty()) {
			if (uuid == null) {
				uuid = UUID.randomUUID();
			}
			code = FortressCapsuleBindingState.allocateCode(serverPlayer);
			setGunBinding(gun, uuid, code);
		} else if (!code.contains("：") && !code.contains(":")) {
			code = serverPlayer.getName().getString() + "：" + code;
			setGunBinding(gun, uuid, code);
		}
		setCapsuleBinding(capsule, uuid, code);
		serverPlayer.getServerWorld().playSound(null,
				serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
				SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE,
				SoundCategory.PLAYERS, 1.0F, 1.0F);
		serverPlayer.sendMessage(
				Text.translatable("message.mechaniciancombat.fortress_capsule.bound", code),
				true);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 破垒重炮遣迫胶囊绑定成功 code={} uuid={} 玩家={}",
				code, uuid, serverPlayer.getName().getString());
		return true;
	}

	private static NbtCompound customData(ItemStack stack) {
		return stack.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
	}
}
