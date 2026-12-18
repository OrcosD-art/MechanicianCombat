package com.tk.gun.client;

import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.MechanicianUndersuitItem;
import com.tk.gun.net.HelmetStatePayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Client mirror used by both the vanilla head layer and the gun rig skin layer. */
public final class HelmetClientState {
	private static final float EXPAND_HAIR_HIDE_SECONDS = 0.25F;
	private static final float FOLD_HAIR_REVEAL_SECONDS = 0.38F;
	private static final float HELMET_STABLE_SECONDS = 0.75F;

	public record Pose(String animation, float seconds) {
	}

	public record Transition(boolean expanded, long startedAt,
			int durationTicks) {
	}

	private record State(boolean expanded, long startedAt, int durationTicks) {
	}

	private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

	private HelmetClientState() {
	}

	public static void apply(HelmetStatePayload payload) {
		STATES.put(payload.playerUuid(), new State(
				payload.expanded(),
				payload.transitionStartedAt(),
				payload.transitionDurationTicks()));
	}

	public static void reset() {
		STATES.clear();
	}

	public static Pose pose(LivingEntity entity) {
		State state = resolveState(entity);
		if (state == null) {
			return new Pose("收起", HELMET_STABLE_SECONDS);
		}
		if (state.expanded()) {
			return state.durationTicks() > 0
					? new Pose("展开", elapsedSeconds(state))
					: new Pose("展开", HELMET_STABLE_SECONDS);
		}
		return state.durationTicks() > 0
				? new Pose("收起", elapsedSeconds(state))
				: new Pose("收起", HELMET_STABLE_SECONDS);
	}

	public static Transition transition(LivingEntity entity) {
		State state = resolveState(entity);
		return state == null ? null : new Transition(state.expanded(),
				state.startedAt(), state.durationTicks());
	}

	public static boolean isClosedState(LivingEntity entity) {
		State state = resolveState(entity);
		return state != null && state.expanded();
	}

	/**
	 * True only while the visor actually covers the screen. Closing remains
	 * unoccluded until its authored animation completes; opening stops being
	 * occluded immediately when the fold animation begins.
	 */
	public static boolean isVisorOccluded(LivingEntity entity) {
		State state = resolveState(entity);
		if (state == null) {
			return false;
		}
		if (state.durationTicks() <= 0) {
			return state.expanded();
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return state.expanded();
		}
		float tickDelta = client.getRenderTickCounter().getTickDelta(false);
		float elapsed = (client.world.getTime() + tickDelta) - state.startedAt();
		if (elapsed >= state.durationTicks()) {
			return state.expanded();
		}
		float progress = Math.max(0.0F, elapsed / state.durationTicks());
		return state.expanded()
				? progress >= HelmetScreenCoverAnimation.CLOSE_HUD_SWITCH_PROGRESS
				: progress < HelmetScreenCoverAnimation.OPEN_HUD_SWITCH_PROGRESS;
	}

	/**
	 * The head's second skin layer remains visible through the first 0.25
	 * seconds of expansion. Folding keeps it hidden until the original 0.38
	 * second reveal point.
	 */
	public static boolean shouldHideHair(LivingEntity entity) {
		if (!MechanicianUndersuitItem.isWearingOuterSet(entity)) {
			return false;
		}
		State state = resolveState(entity);
		if (state == null) {
			return false;
		}
		if (state.expanded()) {
			return state.durationTicks() <= 0
					|| !transitionActive(state)
					|| elapsedSeconds(state) >= EXPAND_HAIR_HIDE_SECONDS;
		}
		return state.durationTicks() > 0 && transitionActive(state)
				&& elapsedSeconds(state) < FOLD_HAIR_REVEAL_SECONDS;
	}

	private static float elapsedSeconds(State state) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return state.durationTicks() / 20.0F;
		}
		float tickDelta = client.getRenderTickCounter().getTickDelta(false);
		float elapsedTicks = client.world.getTime() - state.startedAt()
				+ tickDelta;
		return Math.max(0.0F,
				Math.min(state.durationTicks(), elapsedTicks)) / 20.0F;
	}

	/**
	 * The server packet can arrive before the client world-change reset. Falling
	 * back to the synchronized chestplate keeps a closed helmet visually closed
	 * without requiring the player to press G after re-entering a save.
	 */
	private static State resolveState(LivingEntity entity) {
		if (entity == null) {
			return null;
		}
		State networked = STATES.get(entity.getUuid());
		if (networked != null) {
			return networked;
		}
		if (!(entity instanceof PlayerEntity player)
				|| !MechanicianUndersuitItem.isWearingOuterSet(player)) {
			return null;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (chest.isEmpty()) {
			return null;
		}
		return new State(
				ArmorUpgradeData.helmetExpanded(chest),
				ArmorUpgradeData.helmetTransitionStarted(chest),
				ArmorUpgradeData.helmetTransitionDuration(chest));
	}

	private static boolean transitionActive(State state) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || state.durationTicks() <= 0) {
			return false;
		}
		float tickDelta = client.getRenderTickCounter().getTickDelta(false);
		return client.world.getTime() + tickDelta
				< state.startedAt() + state.durationTicks();
	}
}
