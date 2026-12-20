package com.tk.gun.client;

import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.net.BackpackPlatformStatePayload;
import com.tk.gun.net.BackpackPlatformTogglePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/** Client mirror and future button entry point for integrated backpack visibility. */
public final class BackpackPlatformClientState {
	private record State(boolean unlocked, boolean visible) {
	}

	private static final Map<Integer, State> STATES = new HashMap<>();

	public static void apply(BackpackPlatformStatePayload payload) {
		State next = new State(payload.unlocked(), payload.visible());
		State previous = STATES.put(payload.playerId(), next);
		if (!next.equals(previous)) {
			BackpackPlatform.clearRenderCache();
			CombatBackpackGeoRenderer.evictPlayer(payload.playerId());
		}
	}

	public static void requestVisibility(BlockPos stationPos,
			boolean visible) {
		if (stationPos != null) {
			ClientPlayNetworking.send(new BackpackPlatformTogglePayload(
					stationPos, visible));
		}
	}

	public static boolean isUnlocked(int playerId) {
		State state = STATES.get(playerId);
		return state != null && state.unlocked();
	}

	public static boolean isVisible(int playerId) {
		State state = STATES.get(playerId);
		if (state != null) {
			return state.unlocked() && state.visible();
		}
		return false;
	}

	public static boolean isVisible(LivingEntity entity) {
		if (entity == null) {
			return false;
		}
		State state = STATES.get(entity.getId());
		if (state != null) {
			return state.unlocked() && state.visible();
		}
		return BackpackPlatform.isUnlocked(entity)
				&& BackpackPlatform.isVisible(entity);
	}

	/**
	 * Rendering-only resolution. Logic must always use BackpackPlatform.stack.
	 */
	public static ItemStack renderStack(LivingEntity entity) {
		if (entity == null) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = BackpackPlatform.renderStack(entity);
		if (stack.isEmpty()) {
			return ItemStack.EMPTY;
		}
		State state = STATES.get(entity.getId());
		boolean visible = state == null || state.visible();
		return visible ? stack : ItemStack.EMPTY;
	}

	public static void clearAll() {
		STATES.clear();
	}

	private BackpackPlatformClientState() {
	}
}
