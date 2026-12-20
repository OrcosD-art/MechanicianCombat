package com.tk.gun.item;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.UUID;

/** Persistent ammunition stored by an ammo-using combat backpack. */
public final class BackpackAmmoData {
	private static final long RETURN_RETRY_BASE_MS = 20_000L;
	private static final long RETURN_RETRY_MAX_MS = 6L * 60L * 60L * 1000L;
	private static final String STORED_AMMO =
			"mechaniciancombat_backpack_stored_ammo";
	private static final String BACKPACK_ID =
			"mechaniciancombat_backpack_id";

	public static ItemStack stored(LivingEntity entity) {
		if (entity == null) {
			return ItemStack.EMPTY;
		}
		ItemStack backpack = BackpackPlatform.stack(entity);
		ItemStack decoded = stored(backpack,
				entity.getWorld().getRegistryManager());
		return BackpackLauncherRules.usesAmmoStorage(entity)
				&& storageAccepts(backpack, decoded)
				? decoded : ItemStack.EMPTY;
	}

	public static ItemStack stored(ItemStack backpack,
			RegistryWrapper.WrapperLookup registries) {
		ItemStack decoded = decodedStored(backpack, registries);
		return storageAccepts(backpack, decoded)
				? decoded : ItemStack.EMPTY;
	}

	public static void setStored(ItemStack backpack, ItemStack stack,
			RegistryWrapper.WrapperLookup registries) {
		if (backpack == null || backpack.isEmpty()
				|| !BackpackUpgradeData.isCarrier(backpack)) {
			return;
		}
		if (stack != null && !stack.isEmpty()) {
			if (!storageAccepts(backpack, stack)) {
				return;
			}
			stack = stack.copyWithCount(
					Math.min(stack.getCount(),
							maxStoredCount(backpack, stack)));
		}
		ItemStack persisted = stack;
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, backpack, nbt -> {
			if (persisted == null || persisted.isEmpty()) {
				nbt.remove(STORED_AMMO);
			} else {
				nbt.put(STORED_AMMO,
						persisted.copy().encodeAllowEmpty(registries));
			}
		});
	}

	public static boolean storageAccepts(LivingEntity entity, ItemStack stack) {
		if (entity == null
				|| !BackpackLauncherRules.usesAmmoStorage(entity)) {
			return false;
		}
		return storageAccepts(
				BackpackPlatform.stack(entity), stack);
	}

	private static boolean storageAccepts(ItemStack backpack,
			ItemStack stack) {
		if (backpack == null || backpack.isEmpty()
				|| !BackpackUpgradeData.canUseLauncher(backpack)) {
			return false;
		}
		BackpackUpgradeData.LauncherType type = BackpackUpgradeData.launcherType(
				backpack);
		if (!isSingleAcceptedStack(stack)
				|| stack.getCount() > maxStoredCount(backpack, stack)) {
			return false;
		}
		return switch (type) {
			case AUTO -> ArmorUpgradeData.hasGunnerLauncher(backpack)
					&& BackpackLauncherRules.isLaunchable(stack);
			case JUMP_THRUSTER -> stack.isOf(Items.FIREWORK_ROCKET);
			case BATTLE_BANNER -> isBannerTotem(stack);
			default -> false;
		};
	}

	/** The dedicated slot always contains one logical stack. */
	public static boolean isSingleAcceptedStack(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getCount() > 0
				&& (BackpackLauncherRules.isLaunchable(stack)
						|| isBannerTotem(stack));
	}

	public static int maxStoredCount(LivingEntity entity, ItemStack stack) {
		return entity == null ? 0 : maxStoredCount(
				BackpackPlatform.stack(entity), stack);
	}

	private static int maxStoredCount(ItemStack backpack, ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 0;
		}
		if (BackpackUpgradeData.launcherType(backpack)
						== BackpackUpgradeData.LauncherType.BATTLE_BANNER
				&& isBannerTotem(stack)) {
			return 16;
		}
		return stack.getMaxCount();
	}

	public static void absorbOffhand(ServerPlayerEntity player) {
		PlayerInventory inventory = player.getInventory();
		ItemStack offhand = inventory.getStack(
				PlayerInventory.OFF_HAND_SLOT);
		if (offhand.isEmpty()) {
			return;
		}
		ItemStack backpack = BackpackPlatform.stack(player);
		ItemStack incoming = offhand.copy();
		inventory.setStack(PlayerInventory.OFF_HAND_SLOT, ItemStack.EMPTY);
		storeIncoming(player, backpack, incoming);
		if (!incoming.isEmpty()) {
			inventory.offerOrDrop(incoming);
		}
		markChanged(player);
	}

	public static boolean storeIncoming(ServerPlayerEntity player,
			ItemStack incoming) {
		return storeIncoming(player, BackpackPlatform.stack(player),
				incoming);
	}

	private static boolean storeIncoming(ServerPlayerEntity player,
			ItemStack backpack, ItemStack incoming) {
		if (!storageAccepts(player, incoming)) {
			return false;
		}
		RegistryWrapper.WrapperLookup registries =
				player.getServerWorld().getRegistryManager();
		ItemStack current = stored(backpack, registries);
		if (!current.isEmpty()
				&& !ItemStack.areItemsAndComponentsEqual(current, incoming)) {
			return false;
		}
		int count = Math.min(incoming.getCount(),
				maxStoredCount(player, incoming) - current.getCount());
		if (count <= 0) {
			return false;
		}
		ItemStack merged = current.isEmpty()
				? incoming.copyWithCount(count) : current.copy();
		if (!current.isEmpty()) {
			merged.increment(count);
		}
		setStored(backpack, merged, registries);
		incoming.decrement(count);
		markChanged(player);
		com.tk.gun.FloatingTridentService.syncWithSlot(player);
		return true;
	}

	/** Updates the stored ammo stack in place (e.g. slot-backed trident durability). */
	public static void updateStoredInPlace(ServerPlayerEntity player,
			ItemStack updated) {
		if (player == null) {
			return;
		}
		ItemStack backpack = BackpackPlatform.stack(player);
		if (backpack == null || backpack.isEmpty()) {
			return;
		}
		setStored(backpack, updated,
				player.getServerWorld().getRegistryManager());
		markChanged(player);
	}

	public static boolean consumeOne(ServerPlayerEntity player) {
		ItemStack backpack = BackpackPlatform.stack(player);
		RegistryWrapper.WrapperLookup registries =
				player.getServerWorld().getRegistryManager();
		ItemStack stored = stored(backpack, registries);
		if (stored.isEmpty()) {
			return false;
		}
		stored.decrement(1);
		setStored(backpack, stored, registries);
		markChanged(player);
		return true;
	}

	public static void returnStoredIfUnsupported(ServerPlayerEntity player) {
		ItemStack backpack = BackpackPlatform.stack(player);
		if (backpack.isEmpty()) {
			return;
		}
		RegistryWrapper.WrapperLookup registries =
				player.getServerWorld().getRegistryManager();
		ItemStack stored = decodedStored(backpack, registries);
		if (stored.isEmpty() || storageAccepts(backpack, stored)) {
			return;
		}
		setStored(backpack, ItemStack.EMPTY, registries);
		player.getInventory().offerOrDrop(stored);
		markChanged(player);
		com.tk.gun.FloatingTridentService.syncWithSlot(player);
	}

	/**
	 * Removes the dedicated-slot contents from the stack that is leaving the
	 * accessory slot. The player inventory receives them first; offerOrDrop
	 * drops any remainder when no inventory space is available.
	 */
	public static void returnStoredOnUnequip(ItemStack backpack,
			LivingEntity entity) {
		if (!(entity instanceof ServerPlayerEntity player)
				|| backpack == null || backpack.isEmpty()) {
			return;
		}
		RegistryWrapper.WrapperLookup registries =
				player.getServerWorld().getRegistryManager();
		ItemStack stored = decodedStored(backpack, registries);
		if (stored.isEmpty()) {
			return;
		}
		BackpackAmmoReturnState state =
				BackpackAmmoReturnState.get(player);
		if (state == null) {
			return;
		}
		state.enqueue(player.getUuid(), backpackId(backpack),
				backpack, stored);
		processPendingAmmoReturns(player);
		com.tk.gun.FloatingTridentService.syncWithSlot(player);
	}

	/** Clears only the persisted slot payload, without consuming the backpack. */
	public static void clearStored(ItemStack backpack) {
		if (backpack == null || backpack.isEmpty()
				|| !BackpackUpgradeData.isCarrier(backpack)) {
			return;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, backpack,
				nbt -> nbt.remove(STORED_AMMO));
	}

	/** Assigns the identity used to find the real stack after an unequip. */
	public static void ensureBackpackId(ItemStack backpack) {
		if (backpack == null || backpack.isEmpty()
				|| !BackpackUpgradeData.isCarrier(backpack)
				|| backpackId(backpack) != null) {
			return;
		}
		UUID id = UUID.randomUUID();
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, backpack,
				nbt -> nbt.putUuid(BACKPACK_ID, id));
	}

	public static void tickAmmoReturns(ServerPlayerEntity player) {
		ensureBackpackId(BackpackPlatform.stack(player));
		processPendingAmmoReturns(player);
	}

	private static void processPendingAmmoReturns(
			ServerPlayerEntity player) {
		BackpackAmmoReturnState state =
				BackpackAmmoReturnState.get(player);
		if (state == null) {
			return;
		}
		long now = System.currentTimeMillis();
		for (BackpackAmmoReturnState.Entry pending :
				state.entriesFor(player.getUuid())) {
			if (pending.nextRetryAt() > now) {
				continue;
			}
			ItemStack actual = findUnequippedBackpack(player, pending);
			if (actual.isEmpty()) {
				int attempts = pending.attempts() + 1;
				long delay = retryDelayMs(attempts);
				state.defer(pending.transactionId(), attempts,
						now + delay);
				continue;
			}
			ItemStack stored = pending.storedAmmo().copy();
			int maximum = maxStoredCount(actual, stored);
			if (maximum > 0 && stored.getCount() > maximum) {
				stored.setCount(maximum);
			}
			clearStored(actual);
			player.getInventory().offerOrDrop(stored);
			markChanged(player);
			state.consume(pending.transactionId());
		}
	}

	private static long retryDelayMs(int attempts) {
		int shift = Math.min(10, Math.max(0, attempts - 1));
		long delay = RETURN_RETRY_BASE_MS << shift;
		return Math.min(RETURN_RETRY_MAX_MS, delay);
	}

	private static ItemStack findUnequippedBackpack(
			ServerPlayerEntity player,
			BackpackAmmoReturnState.Entry pending) {
		ItemStack equipped = BackpackPlatform.stack(player);
		UUID equippedId = backpackId(equipped);
		PlayerInventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.size(); slot++) {
			ItemStack candidate = inventory.getStack(slot);
			if (matchesRemovedBackpack(candidate, pending, equipped,
					equippedId)) {
				return candidate;
			}
		}
		ItemStack cursor = player.currentScreenHandler.getCursorStack();
		if (matchesRemovedBackpack(cursor, pending, equipped, equippedId)) {
			return cursor;
		}
		for (Slot slot : player.currentScreenHandler.slots) {
			ItemStack candidate = slot.getStack();
			if (matchesRemovedBackpack(candidate, pending, equipped,
					equippedId)) {
				return candidate;
			}
		}
		for (ItemEntity item : player.getWorld().getEntitiesByClass(
				ItemEntity.class, player.getBoundingBox().expand(8.0D),
				item -> matchesRemovedBackpack(
						item.getStack(), pending, equipped, equippedId))) {
			return item.getStack();
		}
		return ItemStack.EMPTY;
	}

	private static boolean matchesRemovedBackpack(ItemStack candidate,
			BackpackAmmoReturnState.Entry pending,
			ItemStack equipped, UUID equippedId) {
		if (candidate == null || candidate.isEmpty()
				|| !BackpackUpgradeData.isCarrier(candidate)
				|| candidate == equipped) {
			return false;
		}
		if (pending.backpackId() != null) {
			return pending.backpackId().equals(backpackId(candidate))
					&& !pending.backpackId().equals(equippedId);
		}
		return ItemStack.areEqual(candidate, pending.backpackTemplate());
	}

	public static void markChanged(ServerPlayerEntity player) {
		BackpackPlatform.markSuitChanged(player);
		player.getInventory().markDirty();
		player.playerScreenHandler.syncState();
		if (player.currentScreenHandler != player.playerScreenHandler) {
			player.currentScreenHandler.syncState();
		}
	}

	private static NbtCompound rawStored(ItemStack backpack) {
		if (backpack == null || backpack.isEmpty()) {
			return new NbtCompound();
		}
		NbtCompound data = backpack.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt();
		if (!data.contains(STORED_AMMO, NbtElement.COMPOUND_TYPE)) {
			return new NbtCompound();
		}
		return data.getCompound(STORED_AMMO);
	}

	private static ItemStack decodedStored(ItemStack backpack,
			RegistryWrapper.WrapperLookup registries) {
		NbtCompound raw = rawStored(backpack);
		if (raw.getKeys().isEmpty()) {
			return ItemStack.EMPTY;
		}
		return ItemStack.fromNbtOrEmpty(registries, raw);
	}

	private static boolean isBannerTotem(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.isOf(Items.TOTEM_OF_UNDYING);
	}

	private static UUID backpackId(ItemStack backpack) {
		if (backpack == null || backpack.isEmpty()) {
			return null;
		}
		NbtCompound data = backpack.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt();
		return data.containsUuid(BACKPACK_ID)
				? data.getUuid(BACKPACK_ID) : null;
	}

	private BackpackAmmoData() {
	}
}
