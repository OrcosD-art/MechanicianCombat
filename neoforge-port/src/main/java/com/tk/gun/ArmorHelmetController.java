package com.tk.gun;

import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.MechanicianUndersuitItem;
import com.tk.gun.net.HelmetStatePayload;
import com.tk.gun.net.HelmetTogglePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-authoritative expansion state for the head piece included with the full suit. */
public final class ArmorHelmetController {
	private static final Map<UUID, HelmetSound> HELMET_SOUNDS =
			new HashMap<>();
	private static final Set<UUID> DIRTY_HELMETS =
			ConcurrentHashMap.newKeySet();
	private static final Map<UUID, HelmetWireState> LAST_SENT_STATES =
			new HashMap<>();
	private static final int[] FOLD_SOUND_TICKS = {0, 8, 9};
	private static final net.minecraft.util.Identifier[] FOLD_SOUNDS = {
			TkGun.SND_HELMET_STEAM_HISS,
			TkGun.SND_HELMET_MECH5,
			TkGun.SND_HELMET_MECH3
	};
	private static final int[] EXPAND_SOUND_TICKS = {2, 3, 7};
	private static final net.minecraft.util.Identifier[] EXPAND_SOUNDS = {
			TkGun.SND_HELMET_MECH5,
			TkGun.SND_HELMET_MECH2,
			TkGun.SND_HELMET_MECH3
	};

	private static final class HelmetSound {
		final long startedAt;
		final int durationTicks;
		final boolean expanded;
		int mask;

		private HelmetSound(long startedAt, int durationTicks,
				boolean expanded) {
			this.startedAt = startedAt;
			this.durationTicks = durationTicks;
			this.expanded = expanded;
		}
	}

	private record HelmetWireState(
			boolean expanded, long transitionStarted, int transitionDuration,
			String dimension) {
	}

	private ArmorHelmetController() {
	}

	public static void register() {
		PayloadTypeRegistry.playC2S().register(
				HelmetTogglePayload.ID, HelmetTogglePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				HelmetStatePayload.ID, HelmetStatePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(
				HelmetTogglePayload.ID,
				(payload, context) -> context.server().execute(
						() -> toggle(context.player())));

		ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, server) ->
						onPlayerJoin(handler.getPlayer(), server));
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) ->
						onPlayerDisconnect(handler.getPlayer().getUuid()));

		// A low-frequency reconciliation catches third-party chest mutations;
		// normal toggles are sent immediately through the dirty queue.
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tickHelmetSounds(server);
			if (server.getTicks() % 20 == 0) {
				for (ServerPlayerEntity target :
						server.getPlayerManager().getPlayerList()) {
					if (!state(target).equals(
							LAST_SENT_STATES.get(target.getUuid()))) {
						DIRTY_HELMETS.add(target.getUuid());
					}
				}
			}
			if (DIRTY_HELMETS.isEmpty()) {
				return;
			}
			for (UUID uuid : Set.copyOf(DIRTY_HELMETS)) {
				ServerPlayerEntity target =
						server.getPlayerManager().getPlayer(uuid);
				if (target == null) {
					DIRTY_HELMETS.remove(uuid);
					LAST_SENT_STATES.remove(uuid);
					continue;
				}
				HelmetWireState state = state(target);
				if (state.equals(LAST_SENT_STATES.get(uuid))) {
					DIRTY_HELMETS.remove(uuid);
					continue;
				}
				broadcastTarget(target, state);
			}
		});
	}

	/**
	 * True while the player is wearing the full Mechanician armor set with the
	 * helmet visor closed (expanded). Used to pause underwater oxygen countdown.
	 */
	public static boolean isHelmetClosed(
			net.minecraft.entity.player.PlayerEntity player) {
		if (player == null) {
			return false;
		}
		boolean wearing = player.getWorld().isClient
				? MechanicianUndersuitItem.isWearingOuterSet(player)
				: MechanicianUndersuitItem.isWearingFullSet(player);
		if (!wearing) {
			return false;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		return ArmorUpgradeData.helmetExpanded(chest);
	}

	private static void toggle(ServerPlayerEntity player) {
		if (!MechanicianUndersuitItem.isWearingFullSet(player)) {
			return;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		long now = player.getWorld().getTime();
		long startedAt = ArmorUpgradeData.helmetTransitionStarted(chest);
		int duration = ArmorUpgradeData.helmetTransitionDuration(chest);
		if (startedAt > 0L && duration > 0 && now < startedAt + duration) {
			// Deliberately discard the press instead of queueing it. The next
			// accepted toggle must start only after the current tail frame.
			TkGun.LOGGER.info(
					"[mechaniciancombat] helmet toggle ignored while animation is active "
							+ "(remaining {} ticks)",
					startedAt + duration - now);
			return;
		}
		ArmorUpgradeData.beginHelmetTransition(
				chest, !ArmorUpgradeData.helmetExpanded(chest), now);
		boolean expanded = ArmorUpgradeData.helmetExpanded(chest);
		HELMET_SOUNDS.put(player.getUuid(), new HelmetSound(
				now, expanded ? ArmorUpgradeData.HELMET_EXPAND_TICKS
						: ArmorUpgradeData.HELMET_FOLD_TICKS,
				expanded));
		broadcastTarget(player);
	}

	/**
	 * Mirrors the helmet state of the chestplate selected for the dressing
	 * sequence, including a chestplate still waiting in the player inventory.
	 */
	public static void syncForDressingStation(
			ServerPlayerEntity player) {
		ItemStack chest = stationChestplate(player);
		if (chest.isEmpty()) {
			return;
		}
		HelmetWireState state = state(chest, player);
		for (ServerPlayerEntity viewer :
				player.getServerWorld().getPlayers()) {
			send(viewer, player, state);
		}
	}

	/**
	 * Commits the closed pose authored by the dressing animation to the real
	 * equipped chestplate. The station animation owns the visual transition;
	 * this call only persists its completed final state.
	 */
	public static boolean finishClosedForDressingStation(
			ServerPlayerEntity player) {
		ItemStack equipped = player.getEquippedStack(EquipmentSlot.CHEST);
		if (!ArmorUpgradeData.isChestplate(equipped)) {
			TkGun.LOGGER.warn(
					"[mechaniciancombat] Dressing finished without an equipped chestplate; "
							+ "helmet state cannot be committed player={}",
					player.getGameProfile().getName());
			return false;
		}
		boolean coveredBefore = ArmorUpgradeData.helmetExpanded(equipped);
		ItemStack closed = equipped.copy();
		ArmorUpgradeData.setHelmetClosed(closed);
		ArmorEquipmentTransaction.begin(player);
		try {
			player.equipStack(EquipmentSlot.CHEST, closed);
		} finally {
			ArmorEquipmentTransaction.end(player);
		}
		player.currentScreenHandler.syncState();

		ItemStack committed = player.getEquippedStack(EquipmentSlot.CHEST);
		boolean coveredAfter = ArmorUpgradeData.helmetExpanded(committed);
		if (!coveredAfter) {
			TkGun.LOGGER.error(
					"[mechaniciancombat] Failed to commit closed helmet state "
							+ "to equipped chestplate player={} before={} after={}",
					player.getGameProfile().getName(),
					coveredBefore, coveredAfter);
			return false;
		}
		HELMET_SOUNDS.remove(player.getUuid());
		broadcastTarget(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] Dressing helmet committed closed "
						+ "player={} before={} after={}",
				player.getGameProfile().getName(),
				coveredBefore, coveredAfter);
		return true;
	}

	private static ItemStack stationChestplate(
			ServerPlayerEntity player) {
		ItemStack equipped = ArmorUpgradeData.equippedChestplate(player);
		if (!equipped.isEmpty()) {
			return equipped;
		}
		for (int slot = 0; slot < player.getInventory().size(); slot++) {
			ItemStack stack = player.getInventory().getStack(slot);
			if (ArmorUpgradeData.isChestplate(stack)) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	private static void tickHelmetSounds(MinecraftServer server) {
		long now = server.getOverworld().getTime();
		Iterator<Map.Entry<UUID, HelmetSound>> iterator =
				HELMET_SOUNDS.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, HelmetSound> entry = iterator.next();
			ServerPlayerEntity player = server.getPlayerManager()
					.getPlayer(entry.getKey());
			HelmetSound sound = entry.getValue();
			if (player == null) {
				iterator.remove();
				continue;
			}
			long elapsed = now - sound.startedAt;
			if (elapsed > sound.durationTicks + 2L) {
				iterator.remove();
				continue;
			}
			int[] ticks = sound.expanded
					? EXPAND_SOUND_TICKS : FOLD_SOUND_TICKS;
			net.minecraft.util.Identifier[] sounds = sound.expanded
					? EXPAND_SOUNDS : FOLD_SOUNDS;
			for (int index = 0; index < ticks.length; index++) {
				int bit = 1 << index;
				if (elapsed >= ticks[index]
						&& (sound.mask & bit) == 0) {
					sound.mask |= bit;
					playHelmetSound(player, sounds[index]);
				}
			}
		}
	}

	private static void playHelmetSound(ServerPlayerEntity player,
			net.minecraft.util.Identifier soundId) {
		player.getServerWorld().playSound(null,
				player.getX(), player.getY() + 1.6D, player.getZ(),
				SoundEvent.of(soundId), SoundCategory.PLAYERS,
				1.0F, 1.0F);
	}

	private static void onPlayerJoin(ServerPlayerEntity viewer,
			MinecraftServer server) {
		for (ServerPlayerEntity target :
				server.getPlayerManager().getPlayerList()) {
			if (viewer.getServerWorld() != target.getServerWorld()) {
				continue;
			}
			HelmetWireState state = state(target);
			send(viewer, target, state);
			LAST_SENT_STATES.put(target.getUuid(), state);
		}
		broadcastTarget(viewer);
	}

	private static void onPlayerDisconnect(UUID playerUuid) {
		DIRTY_HELMETS.remove(playerUuid);
		LAST_SENT_STATES.remove(playerUuid);
	}

	public static void clearServerState() {
		DIRTY_HELMETS.clear();
		LAST_SENT_STATES.clear();
		HELMET_SOUNDS.clear();
	}

	private static void broadcastTarget(ServerPlayerEntity target) {
		broadcastTarget(target, state(target));
	}

	private static void broadcastTarget(ServerPlayerEntity target,
			HelmetWireState state) {
		for (ServerPlayerEntity viewer :
				target.getServerWorld().getPlayers()) {
			send(viewer, target, state);
		}
		LAST_SENT_STATES.put(target.getUuid(), state);
		DIRTY_HELMETS.remove(target.getUuid());
	}

	private static HelmetWireState state(ServerPlayerEntity player) {
		return state(ArmorUpgradeData.equippedChestplate(player), player);
	}

	private static HelmetWireState state(ItemStack chest,
			ServerPlayerEntity player) {
		return new HelmetWireState(
				ArmorUpgradeData.helmetExpanded(chest),
				ArmorUpgradeData.helmetTransitionStarted(chest),
				ArmorUpgradeData.helmetTransitionDuration(chest),
				player.getWorld().getRegistryKey().getValue().toString());
	}

	private static void send(ServerPlayerEntity viewer,
			ServerPlayerEntity target, HelmetWireState state) {
		ServerPlayNetworking.send(viewer, new HelmetStatePayload(
				target.getUuid(),
				state.expanded(),
				state.transitionStarted(),
				state.transitionDuration()));
	}
}
