package com.tk.gun.item;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * World-persistent per-player counter allocating sequential gun codes:
 * {@code <PlayerName>：A1..A10, B1..B10, ...}
 */
public final class FortressCapsuleBindingState extends PersistentState {
	private static final String STATE_KEY = "mechaniciancombat_fortress_capsule_bindings";
	private static final String PLAYER_COUNTERS_KEY = "PlayerCounters";
	private static final Type<FortressCapsuleBindingState> TYPE = new Type<>(
			FortressCapsuleBindingState::new,
			FortressCapsuleBindingState::fromNbt,
			null);

	private final Map<UUID, Integer> nextIndexByPlayer = new HashMap<>();

	public FortressCapsuleBindingState() {
	}

	private static FortressCapsuleBindingState fromNbt(
			NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
		FortressCapsuleBindingState state = new FortressCapsuleBindingState();
		if (nbt.contains(PLAYER_COUNTERS_KEY)) {
			NbtCompound counters = nbt.getCompound(PLAYER_COUNTERS_KEY);
			for (String key : counters.getKeys()) {
				try {
					UUID uuid = UUID.fromString(key);
					state.nextIndexByPlayer.put(uuid, Math.max(0, counters.getInt(key)));
				} catch (IllegalArgumentException ignored) {
				}
			}
		}
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
		NbtCompound counters = new NbtCompound();
		for (Map.Entry<UUID, Integer> entry : nextIndexByPlayer.entrySet()) {
			counters.putInt(entry.getKey().toString(), entry.getValue());
		}
		nbt.put(PLAYER_COUNTERS_KEY, counters);
		return nbt;
	}

	public static String allocateCode(ServerPlayerEntity player) {
		String playerName = player.getName().getString();
		MinecraftServer server = player.getServer();
		if (server == null || server.getOverworld() == null) {
			return playerName + "：" + FortressCapsuleBindingData.formatCode(0);
		}
		FortressCapsuleBindingState state = server.getOverworld()
				.getPersistentStateManager()
				.getOrCreate(TYPE, STATE_KEY);
		UUID playerUuid = player.getUuid();
		int next = state.nextIndexByPlayer.getOrDefault(playerUuid, 0);
		state.nextIndexByPlayer.put(playerUuid, next + 1);
		state.markDirty();
		return playerName + "：" + FortressCapsuleBindingData.formatCode(next);
	}
}
