package com.tk.gun.item;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunServer;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.UUID;

/**
 * Persistent UUID + sequential code (A1..A10, B1..B10, ..., Z1..Z10) + cannon
 * variant binding between a heavy cannon (Fortress Destroyer Gun, Silent Storm,
 * or Veritas et Justitia) and a Universal Cannon Dispatch Capsule.
 */
public final class FortressCapsuleBindingData {
	public static final int VARIANT_FORTRESS = 0;
	public static final int VARIANT_SILENT_STORM = 1;
	public static final int VARIANT_VERITAS = 2;

	private static final String GUN_UUID = "mechaniciancombat_fortress_gun_uuid";
	private static final String GUN_CODE = "mechaniciancombat_fortress_gun_code";
	private static final String CAPSULE_GUN_UUID =
			"mechaniciancombat_fortress_capsule_gun_uuid";
	private static final String CAPSULE_GUN_CODE =
			"mechaniciancombat_fortress_capsule_gun_code";
	private static final String CAPSULE_GUN_VARIANT =
			"mechaniciancombat_fortress_capsule_gun_variant";

	private FortressCapsuleBindingData() {
	}

	/** True for any of the three heavy cannons eligible for drop-pod dispatch. */
	public static boolean isFortressGun(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (TkGunServer.BOWGUN != null && stack.isOf(TkGunServer.BOWGUN)
						|| TkGunServer.ABYSSAL_ANCIENT_CANNON != null
								&& stack.isOf(TkGunServer.ABYSSAL_ANCIENT_CANNON)
						|| TkGunServer.VERITAS_ET_JUSTITIA != null
								&& stack.isOf(TkGunServer.VERITAS_ET_JUSTITIA));
	}

	public static int gunVariant(ItemStack gun) {
		if (gun != null && !gun.isEmpty()) {
			if (TkGunServer.ABYSSAL_ANCIENT_CANNON != null
					&& gun.isOf(TkGunServer.ABYSSAL_ANCIENT_CANNON)) {
				return VARIANT_SILENT_STORM;
			}
			if (TkGunServer.VERITAS_ET_JUSTITIA != null
					&& gun.isOf(TkGunServer.VERITAS_ET_JUSTITIA)) {
				return VARIANT_VERITAS;
			}
		}
		return VARIANT_FORTRESS;
	}

	public static Item itemForVariant(int variant) {
		if (variant == VARIANT_SILENT_STORM
				&& TkGunServer.ABYSSAL_ANCIENT_CANNON != null) {
			return TkGunServer.ABYSSAL_ANCIENT_CANNON;
		}
		if (variant == VARIANT_VERITAS
				&& TkGunServer.VERITAS_ET_JUSTITIA != null) {
			return TkGunServer.VERITAS_ET_JUSTITIA;
		}
		return TkGunServer.BOWGUN;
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

	public static int capsuleVariant(ItemStack capsule) {
		if (!isFortressCapsule(capsule)) {
			return VARIANT_FORTRESS;
		}
		int v = customData(capsule).getInt(CAPSULE_GUN_VARIANT);
		return v == VARIANT_SILENT_STORM || v == VARIANT_VERITAS
				? v : VARIANT_FORTRESS;
	}

	public static boolean hasCapsuleBinding(ItemStack capsule) {
		return capsuleGunUuid(capsule) != null && !capsuleCode(capsule).isEmpty();
	}

	public static void setCapsuleBinding(ItemStack capsule, UUID uuid, String code) {
		setCapsuleBinding(capsule, uuid, code, VARIANT_FORTRESS);
	}

	public static void setCapsuleBinding(ItemStack capsule, UUID uuid,
										 String code, int variant) {
		if (!isFortressCapsule(capsule)) {
			return;
		}
		int clampedVariant = variant == VARIANT_SILENT_STORM || variant == VARIANT_VERITAS
				? variant : VARIANT_FORTRESS;
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, capsule, nbt -> {
			if (uuid == null || code == null || code.isEmpty()) {
				nbt.remove(CAPSULE_GUN_UUID);
				nbt.remove(CAPSULE_GUN_CODE);
				nbt.remove(CAPSULE_GUN_VARIANT);
			} else {
				nbt.putUuid(CAPSULE_GUN_UUID, uuid);
				nbt.putString(CAPSULE_GUN_CODE, code);
				nbt.putInt(CAPSULE_GUN_VARIANT, clampedVariant);
			}
		});
	}

	/**
	 * Performs right-click binding between a Universal Cannon Dispatch Capsule
	 * and any supported heavy cannon inside any GUI container.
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
		int variant = gunVariant(gun);
		setCapsuleBinding(capsule, uuid, code, variant);
		serverPlayer.getServerWorld().playSound(null,
				serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
				SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE,
				SoundCategory.PLAYERS, 1.0F, 1.0F);
		serverPlayer.sendMessage(
				Text.translatable("message.mechaniciancombat.fortress_capsule.bound", code),
				true);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 通用重炮遣迫胶囊绑定成功 code={} variant={} uuid={} 玩家={}",
				code, variant, uuid, serverPlayer.getName().getString());
		return true;
	}

	/**
	 * Binds a heavy cannon directly to the player's Herald undersuit carrier
	 * when clicking the Dispatch Fortress node with a cannon on the cursor.
	 */
	public static boolean bindGunToCarrier(ServerPlayerEntity serverPlayer,
			ItemStack carrier, ItemStack gun) {
		if (serverPlayer == null || carrier == null || carrier.isEmpty()
				|| !BackpackUpgradeData.isCarrier(carrier)
				|| !isFortressGun(gun)) {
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
		int variant = gunVariant(gun);
		BackpackUpgradeData.setFortressCapsuleBinding(
				carrier, uuid, code, variant);
		serverPlayer.getServerWorld().playSound(null,
				serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
				SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE,
				SoundCategory.PLAYERS, 1.0F, 1.0F);
		serverPlayer.sendMessage(
				Text.translatable("message.mechaniciancombat.fortress_capsule.bound", code),
				true);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 召令底衣重炮绑定成功 code={} variant={} uuid={} 玩家={}",
				code, variant, uuid, serverPlayer.getName().getString());
		return true;
	}

	/**
	 * Clears the binding from a bound Universal Cannon Dispatch Capsule or a
	 * bound heavy cannon when Shift+right-clicking an empty GUI slot.
	 */
	public static boolean unbindInContainer(PlayerEntity player,
											ItemStack stack) {
		if (player == null || stack == null || stack.isEmpty()) {
			return false;
		}
		boolean isCapsule = isFortressCapsule(stack) && hasCapsuleBinding(stack);
		boolean isGun = !isCapsule && isFortressGun(stack) && hasGunBinding(stack);
		if (!isCapsule && !isGun) {
			return false;
		}
		String previousCode = isCapsule ? capsuleCode(stack) : gunCode(stack);
		if (isCapsule) {
			setCapsuleBinding(stack, null, null, VARIANT_FORTRESS);
		} else {
			setGunBinding(stack, null, null);
		}
		if (player.getWorld().isClient()) {
			if (player.isCreative()) {
				player.playSound(SoundEvents.BLOCK_GRINDSTONE_USE, 0.9F, 1.1F);
				player.sendMessage(Text.translatable(
						"message.mechaniciancombat.fortress_capsule.unbound",
						previousCode), true);
			}
			return true;
		}
		if (player instanceof ServerPlayerEntity serverPlayer) {
			serverPlayer.getServerWorld().playSound(null,
					serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
					SoundEvents.BLOCK_GRINDSTONE_USE,
					SoundCategory.PLAYERS, 0.9F, 1.1F);
			serverPlayer.sendMessage(Text.translatable(
					"message.mechaniciancombat.fortress_capsule.unbound",
					previousCode), true);
			TkGun.LOGGER.info(
					"[mechaniciancombat] 潜行右键空槽解除空降绑定 type={} code={} 玩家={}",
					isCapsule ? "capsule" : "cannon", previousCode,
					serverPlayer.getName().getString());
		}
		return true;
	}

	private static NbtCompound customData(ItemStack stack) {
		return stack.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
	}
}
