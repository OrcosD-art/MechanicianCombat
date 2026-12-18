package com.tk.gun.item;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Crash-safe ledger for ammunition removed from a backpack before it can be
 * returned to the player. Entries carry a stable transaction id so a pending
 * return cannot be queued twice for the same backpack.
 */
public final class BackpackAmmoReturnState extends PersistentState {
	private static final String STATE_KEY =
			"mechaniciancombat_backpack_ammo_returns";
	private static final String ENTRIES_KEY = "Returns";
	private static final Type<BackpackAmmoReturnState> TYPE = new Type<>(
			BackpackAmmoReturnState::new,
			BackpackAmmoReturnState::fromNbt,
			null);

	public record Entry(UUID transactionId, UUID playerUuid,
			UUID backpackId, ItemStack backpackTemplate,
			ItemStack storedAmmo, long createdAt, int attempts,
			long nextRetryAt) {
	}

	private final List<Entry> entries = new ArrayList<>();

	public static BackpackAmmoReturnState get(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null || server.getOverworld() == null) {
			return null;
		}
		return server.getOverworld().getPersistentStateManager()
				.getOrCreate(TYPE, STATE_KEY);
	}

	public List<Entry> entriesFor(UUID playerUuid) {
		return entries.stream()
				.filter(entry -> entry.playerUuid().equals(playerUuid))
				.toList();
	}

	public void enqueue(UUID playerUuid, UUID backpackId,
			ItemStack backpackTemplate, ItemStack storedAmmo) {
		entries.removeIf(existing ->
				existing.playerUuid().equals(playerUuid)
						&& sameBackpack(existing, backpackId,
								backpackTemplate));
		entries.add(new Entry(UUID.randomUUID(), playerUuid, backpackId,
				backpackTemplate.copy(), storedAmmo.copy(),
				System.currentTimeMillis(), 0, 0L));
		markDirty();
	}

	public void defer(UUID transactionId, int attempts,
			long nextRetryAt) {
		for (int index = 0; index < entries.size(); index++) {
			Entry entry = entries.get(index);
			if (!entry.transactionId().equals(transactionId)) {
				continue;
			}
			entries.set(index, new Entry(entry.transactionId(),
					entry.playerUuid(), entry.backpackId(),
					entry.backpackTemplate(), entry.storedAmmo(),
					entry.createdAt(), attempts, nextRetryAt));
			markDirty();
			return;
		}
	}

	public void consume(UUID transactionId) {
		if (entries.removeIf(
				entry -> entry.transactionId().equals(transactionId))) {
			markDirty();
		}
	}

	public void discardPlayer(UUID playerUuid) {
		if (entries.removeIf(
				entry -> entry.playerUuid().equals(playerUuid))) {
			markDirty();
		}
	}

	private static boolean sameBackpack(Entry entry, UUID backpackId,
			ItemStack template) {
		if (entry.backpackId() != null || backpackId != null) {
			return backpackId != null
					&& backpackId.equals(entry.backpackId());
		}
		return ItemStack.areEqual(entry.backpackTemplate(), template);
	}

	private static BackpackAmmoReturnState fromNbt(NbtCompound nbt,
			RegistryWrapper.WrapperLookup lookup) {
		BackpackAmmoReturnState state = new BackpackAmmoReturnState();
		if (!nbt.contains(ENTRIES_KEY)) {
			return state;
		}
		NbtList list = nbt.getList(
				ENTRIES_KEY, NbtElement.COMPOUND_TYPE);
		for (int index = 0; index < list.size(); index++) {
			NbtCompound entry = list.getCompound(index);
			try {
				UUID transactionId = entry.getUuid("Transaction");
				UUID playerUuid = entry.getUuid("Player");
				UUID backpackId = entry.containsUuid("BackpackId")
						? entry.getUuid("BackpackId") : null;
				ItemStack backpack = ItemStack.fromNbtOrEmpty(lookup,
						entry.getCompound("Backpack"));
				ItemStack stored = ItemStack.fromNbtOrEmpty(lookup,
						entry.getCompound("StoredAmmo"));
				if (playerUuid == null || backpack.isEmpty()
						|| stored.isEmpty()) {
					continue;
				}
				state.entries.add(new Entry(transactionId, playerUuid,
						backpackId, backpack, stored,
						entry.getLong("CreatedAt"),
						Math.max(0, entry.getInt("Attempts")),
						Math.max(0L, entry.getLong("NextRetryAt"))));
			} catch (RuntimeException ignored) {
				// A malformed entry must not prevent the world from loading.
			}
		}
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt,
			RegistryWrapper.WrapperLookup lookup) {
		NbtList list = new NbtList();
		for (Entry entry : entries) {
			NbtCompound encoded = new NbtCompound();
			encoded.putUuid("Transaction", entry.transactionId());
			encoded.putUuid("Player", entry.playerUuid());
			if (entry.backpackId() != null) {
				encoded.putUuid("BackpackId", entry.backpackId());
			}
			encoded.put("Backpack",
					entry.backpackTemplate().encodeAllowEmpty(lookup));
			encoded.put("StoredAmmo",
					entry.storedAmmo().encodeAllowEmpty(lookup));
			encoded.putLong("CreatedAt", entry.createdAt());
			encoded.putInt("Attempts", entry.attempts());
			encoded.putLong("NextRetryAt", entry.nextRetryAt());
			list.add(encoded);
		}
		nbt.put(ENTRIES_KEY, list);
		return nbt;
	}
}
