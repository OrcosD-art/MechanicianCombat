package com.tk.gun.item;

import com.tk.gun.TkGun;
import com.tk.gun.ArmorEquipmentTransaction;
import com.tk.gun.block.ArmorDressingStationService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stable runtime facade for the integrated Warden backpack.
 *
 * <p>The equipped undersuit is the single persistent data root. The legacy
 * Accessories-backed virtual backpack is migrated once and then removed.
 * Business systems read {@link #stack(LivingEntity)}; renderers use the
 * synthetic {@link #renderStack(LivingEntity)} view.</p>
 */
public final class BackpackPlatform {
	public static final int CURRENT_SCHEMA_VERSION = 2;
	public static final String SCHEMA_VERSION_KEY =
			"mechaniciancombat_suit_schema_version";
	public static final String VISIBLE_DATA_KEY =
			"mechaniciancombat_backpack_visible";
	private static final String LEGACY_MIGRATED_DATA_KEY =
			"mechaniciancombat_suit_backpack_migrated";
	private static final int RECONCILE_INTERVAL_TICKS = 10;
	private static final Set<UUID> DIRTY_STATES =
			ConcurrentHashMap.newKeySet();
	private static final Map<UUID, PlatformState> LAST_SENT_STATES =
			new HashMap<>();
	private static final Map<UUID, RenderCache> RENDER_CACHE =
			new ConcurrentHashMap<>();

	private record PlatformState(boolean unlocked, boolean visible) {
	}

	private record RenderCache(ItemStack stack, long tick) {
	}

	public static ItemStack stack(LivingEntity entity) {
		ItemStack suit = suit(entity);
		return suit.isEmpty()
				|| !MechanicianUndersuitItem.isWearingFullSet(entity)
				|| !SuitProfessionRegistry.supportsBackpack(suit)
				? ItemStack.EMPTY : suit;
	}

	/**
	 * Backpack functionality stays enabled while the model is hidden.
	 */
	public static boolean isUnlocked(LivingEntity entity) {
		return entity != null && !stack(entity).isEmpty();
	}

	public static boolean isVisible(LivingEntity entity) {
		return isVisible(stack(entity));
	}

	public static boolean isVisible(ItemStack backpack) {
		if (backpack == null || backpack.isEmpty()) {
			return false;
		}
		var data = backpack.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
		return !data.contains(VISIBLE_DATA_KEY)
				|| data.getBoolean(VISIBLE_DATA_KEY);
	}

	/**
	 * Model-only stack. Returning empty here must never disable backpack logic.
	 */
	public static ItemStack renderStack(LivingEntity entity) {
		long tick = entity == null || entity.getWorld() == null
				? 0L : entity.getWorld().getTime();
		if (tick > 0L && tick % 200L == 0L) {
			RENDER_CACHE.values().removeIf(
					entry -> entry.tick() < tick - 200L);
		}
		RenderCache cached = entity == null ? null
				: RENDER_CACHE.get(entity.getUuid());
		if (cached != null && cached.tick() == tick) {
			return cached.stack();
		}
		ItemStack backpack = stack(entity);
		SuitProfession profession = backpack.isEmpty()
				? null : SuitProfessionRegistry.resolve(backpack);
		if (backpack.isEmpty() || !isVisible(backpack)
				|| profession == null
				|| profession.resolveBackpackVisual(backpack) == null) {
			if (entity != null) {
				RENDER_CACHE.put(entity.getUuid(),
						new RenderCache(ItemStack.EMPTY, tick));
			}
			return ItemStack.EMPTY;
		}
		ItemStack render = new ItemStack(
				com.tk.gun.TkGunServer.COMBAT_BACKPACK);
		NbtCompound data = backpack.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
		data.putString(SuitProfessionRegistry.PROFESSION_DATA_KEY,
				profession.id().toString());
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, render,
				custom -> custom.copyFrom(data));
		if (entity != null) {
			RENDER_CACHE.put(entity.getUuid(),
					new RenderCache(render, tick));
		}
		return render;
	}

	public static void clearRenderCache() {
		RENDER_CACHE.clear();
	}

	public static boolean setVisible(LivingEntity entity, boolean visible) {
		if (!(entity instanceof ServerPlayerEntity player)
				|| !isUnlocked(player)) {
			return false;
		}
		ItemStack suit = suit(player);
		if (suit.isEmpty()) {
			return false;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, suit,
					nbt -> nbt.putBoolean(VISIBLE_DATA_KEY, visible));
		markSuitChanged(player);
		return true;
	}

	public static boolean toggleVisible(ServerPlayerEntity player) {
		boolean visible = !isVisible(player);
		return setVisible(player, visible) && visible == isVisible(player);
	}

	/**
	 * Guards the future dressing-station button against remote or stale UI
	 * requests. The caller must still be mounted on the matching active station.
	 */
	public static boolean canToggleAtStation(ServerPlayerEntity player,
			BlockPos stationPos) {
		return player != null
				&& stationPos != null
				&& ArmorDressingStationService.isMounted(player)
				&& stationPos.equals(
						ArmorDressingStationService.mountedStationPos(player))
				&& isUnlocked(player);
	}

	public static void broadcastState(ServerPlayerEntity owner) {
		MinecraftServer server = owner.getServer();
		if (server == null) {
			return;
		}
		PlatformState state = state(owner);
		for (ServerPlayerEntity viewer :
				server.getPlayerManager().getPlayerList()) {
			sendState(viewer, owner, state);
		}
		LAST_SENT_STATES.put(owner.getUuid(), state);
		DIRTY_STATES.remove(owner.getUuid());
	}

	public static void markStateDirty(ServerPlayerEntity owner) {
		if (owner != null) {
			DIRTY_STATES.add(owner.getUuid());
		}
	}

	/**
	 * Flushes only changed player states. A low-frequency O(players) scan acts
	 * as a safety net for armor mutations coming from third-party code.
	 */
	public static void tick(MinecraftServer server) {
		if (server.getTicks() % RECONCILE_INTERVAL_TICKS == 0) {
			for (ServerPlayerEntity player :
					server.getPlayerManager().getPlayerList()) {
				if (!state(player).equals(
						LAST_SENT_STATES.get(player.getUuid()))) {
					DIRTY_STATES.add(player.getUuid());
				}
			}
		}
		if (DIRTY_STATES.isEmpty()) {
			return;
		}
		for (UUID uuid : new HashSet<>(DIRTY_STATES)) {
			ServerPlayerEntity owner =
					server.getPlayerManager().getPlayer(uuid);
			if (owner == null) {
				DIRTY_STATES.remove(uuid);
				LAST_SENT_STATES.remove(uuid);
				continue;
			}
			if (state(owner).equals(LAST_SENT_STATES.get(uuid))) {
				DIRTY_STATES.remove(uuid);
				continue;
			}
			broadcastState(owner);
		}
	}

	public static void onPlayerJoin(ServerPlayerEntity viewer) {
		MinecraftServer server = viewer.getServer();
		if (server == null) {
			return;
		}
		for (ServerPlayerEntity owner :
				server.getPlayerManager().getPlayerList()) {
			PlatformState state = state(owner);
			sendState(viewer, owner, state);
			LAST_SENT_STATES.put(owner.getUuid(), state);
		}
		broadcastState(viewer);
	}

	public static void onPlayerDisconnect(UUID playerUuid) {
		if (playerUuid != null) {
			DIRTY_STATES.remove(playerUuid);
			LAST_SENT_STATES.remove(playerUuid);
		}
	}

	public static void clearServerState() {
		DIRTY_STATES.clear();
		LAST_SENT_STATES.clear();
	}

	private static void sendState(ServerPlayerEntity viewer,
			ServerPlayerEntity owner, PlatformState state) {
		ServerPlayNetworking.send(viewer,
				new com.tk.gun.net.BackpackPlatformStatePayload(
						owner.getId(), state.unlocked(), state.visible()));
	}

	private static PlatformState state(ServerPlayerEntity player) {
		return new PlatformState(isUnlocked(player), isVisible(player));
	}

	/**
	 * Runs all item-component schema migrations before consumers read the
	 * undersuit. Version 2 consolidates legacy armor-piece module storage and
	 * the Accessories virtual backpack into the undersuit root.
	 */
	public static boolean ensureDataCurrent(ServerPlayerEntity player) {
		ItemStack suit = suit(player);
		if (suit.isEmpty()) {
			return false;
		}
		NbtCompound data = suit.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
		int fromVersion = data.contains(SCHEMA_VERSION_KEY)
				? data.getInt(SCHEMA_VERSION_KEY) : 0;
		if (fromVersion >= CURRENT_SCHEMA_VERSION) {
			return false;
		}
		if (fromVersion < 2) {
			migrateLegacyVirtualBackpack(player);
			ArmorUpgradeData.migrateLegacyPartsToSuit(player);
		}
		suit = suit(player);
		if (suit.isEmpty()) {
			return false;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, suit,
				nbt -> nbt.putInt(
						SCHEMA_VERSION_KEY, CURRENT_SCHEMA_VERSION));
		markSuitChanged(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] suit data schema {} -> {} player={}",
				fromVersion, CURRENT_SCHEMA_VERSION,
				player.getName().getString());
		return true;
	}

	/**
	 * Copies all backpack-owned component keys from the old virtual
	 * Accessories item into the undersuit, then clears and removes the virtual
	 * item. Ammunition is cleared only after it has been copied so the legacy
	 * unequip callback cannot return the same payload a second time.
	 */
	public static boolean migrateLegacyVirtualBackpack(
			ServerPlayerEntity player) {
		ItemStack suit = suit(player);
		if (suit.isEmpty() || !SuitProfessionRegistry.supportsBackpack(suit)) {
			return false;
		}
		NbtCompound suitData = suit.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
		if (suitData.getBoolean(LEGACY_MIGRATED_DATA_KEY)) {
			return false;
		}
		ItemStack legacy = CombatBackpackItem.equippedStack(player);
		if (legacy.isEmpty()
				|| !CombatBackpackItem.isVirtualWardenStack(legacy)) {
			NbtComponent.set(DataComponentTypes.CUSTOM_DATA, suit,
					data -> data.putBoolean(
							LEGACY_MIGRATED_DATA_KEY, true));
			markSuitChanged(player);
			return false;
		}
		NbtCompound legacyData = legacy.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT)
				.copyNbt();
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, suit, data -> {
			for (String key : legacyData.getKeys()) {
				if (key.startsWith("mechaniciancombat_backpack_")) {
					data.put(key, legacyData.get(key).copy());
				}
			}
			data.putBoolean(LEGACY_MIGRATED_DATA_KEY, true);
		});
		BackpackAmmoData.clearStored(legacy);
		CombatBackpackItem.removeVirtualWardenStack(player);
		BackpackUpgradeData.setCore(suit, true);
		BackpackUpgradeData.setCoreSlot(suit, 0);
		markSuitChanged(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] migrated backpack data to undersuit player={}",
				player.getName().getString());
		return true;
	}

	/** Rebuilds the equipped-head component snapshot so all clients see changes. */
	public static void markSuitChanged(ServerPlayerEntity player) {
		ItemStack suit = suit(player);
		if (suit.isEmpty()) {
			return;
		}
		ArmorEquipmentTransaction.begin(player);
		try {
			player.equipStack(EquipmentSlot.HEAD, suit.copy());
		} finally {
			ArmorEquipmentTransaction.end(player);
		}
		player.getInventory().markDirty();
		RENDER_CACHE.remove(player.getUuid());
		markStateDirty(player);
	}

	private static ItemStack suit(LivingEntity entity) {
		if (entity == null) {
			return ItemStack.EMPTY;
		}
		ItemStack head = entity.getEquippedStack(EquipmentSlot.HEAD);
		return head.getItem() instanceof MechanicianUndersuitItem
				? head : ItemStack.EMPTY;
	}

	private BackpackPlatform() {
	}
}
