package com.tk.gun.client;

import com.tk.gun.GunAirborneRules;
import com.tk.gun.TkGun;
import dev.kosmx.playerAnim.api.IPlayable;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IActualAnimation;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Normal third-person locomotion authored in the player animation BBModel.
 *
 * <p>The layer deliberately has a lower priority than gun, skill and backpack
 * layers. It only emits the head position channel, so the head follows the
 * authored torso while its rotation remains vanilla.
 */
public final class PlayerLocomotionAnimation {
	private static final int LAYER_PRIORITY = 1;
	private static final int PREVIEW_LAYER_PRIORITY = 12000;
	private static final Identifier LAYER_KEY =
			TkGun.id("locomotion_layer");
	private static final Identifier PREVIEW_LAYER_KEY =
			TkGun.id("locomotion_preview_layer");
	private static final int LAND_RECOVERY_TICKS = 5;
	private static final Identifier IDLE =
			TkGun.id("player_idle");
	private static final Identifier WALK_FRONT =
			TkGun.id("player_walk_front");
	private static final Identifier WALK_BACK =
			TkGun.id("player_walk_back");
	private static final Identifier WALK_LEFT =
			TkGun.id("player_walk_left");
	private static final Identifier WALK_RIGHT =
			TkGun.id("player_walk_right");
	private static final Identifier RUN =
			TkGun.id("player_run");
	private static final Identifier JUMP =
			TkGun.id("player_jump");
	private static final Identifier FALL =
			TkGun.id("player_fall");
	private static final Identifier FALL_BACK_IDLE =
			TkGun.id("player_fall_back_idle");
	private static final Set<String> UPPER_BODY =
			Set.of("head", "torso", "rightArm", "leftArm");
	private static final Set<String> FULL_BODY =
			Set.of("body", "head", "torso", "rightArm", "leftArm",
					"rightLeg", "leftLeg");
	private static final Set<String> UPPER_BODY_VANILLA =
			Set.of("body", "torso", "rightArm", "leftArm");
	private static int fixedPreviewEntityId = -1;

	private static final class LocomotionLayer extends ModifierLayer<IAnimation> {
		final State state = new State();
	}

	private static final class PreviewLayer extends ModifierLayer<IAnimation> {
		boolean fixedIdleActive;
	}

	private static final class State {
		Identifier clip;
		LocomotionAnimation animation;
		boolean initialized;
		boolean wasAirborne;
		long fallBackUntil;
	}

	public static void register() {
		PlayerAnimationAccess.REGISTER_ANIMATION_EVENT.register((player, stack) -> {
			LocomotionLayer layer = new LocomotionLayer();
			stack.addAnimLayer(LAYER_PRIORITY, layer);
			PreviewLayer previewLayer = new PreviewLayer();
			stack.addAnimLayer(PREVIEW_LAYER_PRIORITY, previewLayer);
			var data = PlayerAnimationAccess.getPlayerAssociatedData(player);
			data.set(LAYER_KEY, layer);
			data.set(PREVIEW_LAYER_KEY, previewLayer);
		});
	}

	public static void tick(MinecraftClient client) {
		if (client.world == null) {
			clearAll();
			return;
		}
		for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
			if (isFixedIdlePreview(player.getId())) {
				ensureFixedIdlePreview(player);
				continue;
			}
			apply(player);
		}
	}

	public static void beginFixedIdlePreview(int entityId) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null
				|| !(client.world.getEntityById(entityId)
						instanceof AbstractClientPlayerEntity player)) {
			return;
		}
		fixedPreviewEntityId = entityId;
		ensureFixedIdlePreview(player);
	}

	public static void endFixedIdlePreview(int entityId) {
		if (fixedPreviewEntityId != entityId) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null
				&& client.player.getId() == entityId) {
			PreviewLayer layer = existingPreviewLayer(client.player);
			if (layer != null) {
				layer.setAnimation(null);
				layer.fixedIdleActive = false;
			}
		}
		fixedPreviewEntityId = -1;
	}

	public static boolean isFixedIdlePreview(int entityId) {
		return fixedPreviewEntityId >= 0
				&& fixedPreviewEntityId == entityId;
	}

	private static void ensureFixedIdlePreview(
			AbstractClientPlayerEntity player) {
		PreviewLayer layer = previewLayerFor(player);
		if (layer == null || layer.fixedIdleActive) {
			return;
		}
		IPlayable playable = PlayerAnimationRegistry.getAnimation(IDLE);
		if (playable == null) {
			return;
		}
		IActualAnimation<?> animation;
		if (playable instanceof KeyframeAnimation data) {
			animation = new KeyframeAnimationPlayer(data, 0, true);
		} else {
			animation = playable.playAnimation();
		}
		animation.setFirstPersonMode(FirstPersonMode.NONE);
		animation.setFirstPersonConfiguration(
				new FirstPersonConfiguration(false, false, false, false));
		layer.setAnimation(new FixedFirstFrame(animation));
		layer.fixedIdleActive = true;
	}

	private static void apply(AbstractClientPlayerEntity player) {
		LocomotionLayer layer = layerFor(player);
		if (layer == null) {
			return;
		}
		State state = layer.state;
		if (TkGun.holdingGun(player)
				|| com.tk.gun.client.SoulAnchorSkillClientState
						.active(player.getId())) {
			// The weapon pose bridge now owns the complete visible body.
			// A generic locomotion fallback would still be injected into the
			// arm POSITION channel and leak its walk transitions into the hand.
			disableImmediately(layer, state);
			return;
		}
		if (com.tk.gun.client.rig.PlayerLocomotionRigClient
				.hasActivePose(player)) {
			clearState(layer, state);
			state.initialized = false;
			state.wasAirborne = false;
			state.fallBackUntil = 0L;
			return;
		}
		if (!isSupported(player)) {
			clearState(layer, state);
			state.initialized = false;
			state.wasAirborne = false;
			state.fallBackUntil = 0L;
			return;
		}

		long now = player.getWorld().getTime();
		boolean airborne = GunAirborneRules.isOrdinaryAirborne(player);
		if (state.initialized && state.wasAirborne && !airborne
				&& player.isOnGround()) {
			state.fallBackUntil = now + LAND_RECOVERY_TICKS;
		}
		state.initialized = true;
		state.wasAirborne = airborne;

		Identifier selected;
		if (airborne) {
			selected = player.getVelocity().y > 0.015D ? JUMP : FALL;
		} else if (now < state.fallBackUntil) {
			selected = FALL_BACK_IDLE;
		} else {
			String movement = TkGunClient.walkAnimation(player.getId());
			selected = switch (movement == null ? "" : movement) {
				case "run" -> RUN;
				case "walk_front" -> WALK_FRONT;
				case "walk_back" -> WALK_BACK;
				case "walk_left" -> WALK_LEFT;
				case "walk_right" -> WALK_RIGHT;
				default -> IDLE;
			};
		}
		boolean upperBodyVanilla = player.handSwinging
				|| player.isUsingItem();
		int transitionTicks = isGait(state.clip) && isGait(selected)
				? PlayerAnimationTransitions.QUICK_TICKS
				: PlayerAnimationTransitions.NORMAL_TICKS;
		play(player.getId(), layer, state, selected,
				transitionTicks,
				upperBodyVanilla ? UPPER_BODY_VANILLA : Set.of());
	}

	/**
	 * States not represented by the authored locomotion set intentionally clear
	 * the layer. PlayerAnimator then leaves every limb to vanilla/other layers.
	 */
	private static boolean isSupported(AbstractClientPlayerEntity player) {
		return player.isAlive() && !player.isSpectator()
				&& !player.isSneaking() && !player.hasVehicle()
				&& !player.isFallFlying() && !player.isTouchingWater()
				&& !player.isSwimming() && !player.isInLava()
				&& !player.isClimbing() && !player.isUsingRiptide()
				&& !player.isSleeping() && !player.getAbilities().flying
				&& !player.hasStatusEffect(
						net.minecraft.entity.effect.StatusEffects.LEVITATION);
	}

	private static void play(int entityId, LocomotionLayer layer, State state,
			Identifier clip, int transitionTicks,
			Set<String> suppressedParts) {
		if (clip.equals(state.clip)) {
			if (state.animation != null) {
				state.animation.setSuppressedParts(suppressedParts);
			}
			return;
		}
		if (layer == null) {
			return;
		}
		IPlayable playable = PlayerAnimationRegistry.getAnimation(clip);
		if (playable == null) {
			TkGun.LOGGER.warn(
					"[mechaniciancombat] Missing player locomotion clip {}",
					clip);
			if (state.clip != null) {
				PlayerAnimationTransitions.clear(
						layer, transitionTicks);
				state.clip = null;
				state.animation = null;
			}
			return;
		}
		int startTick = 0;
		IActualAnimation<?> actual;
		if (playable instanceof KeyframeAnimation data) {
			startTick = transitionStartTick(
					entityId, state, clip, data);
			actual = new KeyframeAnimationPlayer(
					data, startTick, true);
		} else {
			actual = playable.playAnimation();
		}
		actual.setFirstPersonMode(FirstPersonMode.NONE);
		actual.setFirstPersonConfiguration(
				new FirstPersonConfiguration(false, false, false, false));
		boolean upperOnly = FALL_BACK_IDLE.equals(clip);
		state.animation = new LocomotionAnimation(actual,
				upperOnly ? UPPER_BODY : FULL_BODY, suppressedParts);
		PlayerAnimationTransitions.play(
				layer, state.animation, transitionTicks);
		state.clip = clip;
	}

	private static int transitionStartTick(int entityId, State state,
			Identifier nextClip, KeyframeAnimation nextData) {
		if (!isGait(nextClip)) {
			return 0;
		}
		int nextLength = Math.max(1, nextData.endTick);
		float phase;
		if (isGait(state.clip) && state.animation != null) {
			int previousTick = state.animation.currentTick();
			int previousLength = Math.max(
					1, state.animation.lengthTicks());
			phase = (float) previousTick / previousLength;
		} else {
			phase = TkGunClient.walkPhase(entityId);
		}
		int startTick = Math.round(
				MathHelper.clamp(phase, 0.0F, 0.999999F) * nextLength);
		return Math.min(startTick, nextLength - 1);
	}

	private static boolean isGait(Identifier clip) {
		return WALK_FRONT.equals(clip)
				|| WALK_BACK.equals(clip)
				|| WALK_LEFT.equals(clip)
				|| WALK_RIGHT.equals(clip)
				|| RUN.equals(clip);
	}

	private static LocomotionLayer existingLayer(AbstractClientPlayerEntity player) {
		if (player == null) {
			return null;
		}
		try {
			IAnimation existing = PlayerAnimationAccess
					.getPlayerAssociatedData(player).get(LAYER_KEY);
			return existing instanceof LocomotionLayer tracked ? tracked : null;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static LocomotionLayer layerFor(AbstractClientPlayerEntity player) {
		LocomotionLayer layer = existingLayer(player);
		if (layer != null) {
			return layer;
		}
		try {
			layer = new LocomotionLayer();
			PlayerAnimationAccess.getPlayerAnimLayer(player)
					.addAnimLayer(LAYER_PRIORITY, layer);
			PlayerAnimationAccess.getPlayerAssociatedData(player)
					.set(LAYER_KEY, layer);
			return layer;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static PreviewLayer existingPreviewLayer(AbstractClientPlayerEntity player) {
		if (player == null) {
			return null;
		}
		try {
			IAnimation existing = PlayerAnimationAccess
					.getPlayerAssociatedData(player).get(PREVIEW_LAYER_KEY);
			return existing instanceof PreviewLayer tracked ? tracked : null;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static PreviewLayer previewLayerFor(
			AbstractClientPlayerEntity player) {
		PreviewLayer layer = existingPreviewLayer(player);
		if (layer != null) {
			return layer;
		}
		try {
			layer = new PreviewLayer();
			PlayerAnimationAccess.getPlayerAnimLayer(player)
					.addAnimLayer(PREVIEW_LAYER_PRIORITY, layer);
			PlayerAnimationAccess.getPlayerAssociatedData(player)
					.set(PREVIEW_LAYER_KEY, layer);
			return layer;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static void clearState(LocomotionLayer layer, State state) {
		if (layer != null && state.clip != null) {
			PlayerAnimationTransitions.clear(
					layer, PlayerAnimationTransitions.QUICK_TICKS);
		}
		state.clip = null;
		state.animation = null;
	}

	private static void disableImmediately(LocomotionLayer layer, State state) {
		if (layer != null) {
			layer.setAnimation(null);
		}
		state.clip = null;
		state.animation = null;
		state.initialized = false;
		state.wasAirborne = false;
		state.fallBackUntil = 0L;
	}

	public static void clear(UUID uuid) {
		if (uuid == null) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.world == null) {
			return;
		}
		for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
			if (!uuid.equals(player.getUuid())) {
				continue;
			}
			LocomotionLayer layer = existingLayer(player);
			if (layer != null) {
				disableImmediately(layer, layer.state);
			}
			PreviewLayer previewLayer = existingPreviewLayer(player);
			if (previewLayer != null) {
				previewLayer.setAnimation(null);
				previewLayer.fixedIdleActive = false;
			}
		}
	}

	public static void clearAll() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client != null && client.world != null) {
			for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
				LocomotionLayer layer = existingLayer(player);
				if (layer != null) {
					disableImmediately(layer, layer.state);
				}
				PreviewLayer previewLayer = existingPreviewLayer(player);
				if (previewLayer != null) {
					previewLayer.setAnimation(null);
					previewLayer.fixedIdleActive = false;
				}
			}
		}
		fixedPreviewEntityId = -1;
	}

	private static final class FixedFirstFrame implements IAnimation {
		private final IActualAnimation<?> animation;

		private FixedFirstFrame(IActualAnimation<?> animation) {
			this.animation = animation;
		}

		@Override
		public void tick() {
			// Keep the authored zero-time pose exactly fixed for the preview.
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public Vec3f get3DTransform(String part, TransformType type,
				float tickDelta, Vec3f fallback) {
			return animation.get3DTransform(part, type, 0.0F, fallback);
		}

		@Override
		public void setupAnim(float tickDelta) {
			animation.setupAnim(0.0F);
		}

		@Override
		public FirstPersonMode getFirstPersonMode(float tickDelta) {
			return FirstPersonMode.NONE;
		}

		@Override
		public FirstPersonConfiguration getFirstPersonConfiguration(
				float tickDelta) {
			return new FirstPersonConfiguration(false, false, false, false);
		}
	}

	private static final class LocomotionAnimation implements IAnimation {
		private final IActualAnimation<?> animation;
		private final Set<String> allowedParts;
		private volatile Set<String> suppressedParts;
		private boolean running = true;

		private LocomotionAnimation(IActualAnimation<?> animation,
				Set<String> allowedParts, Set<String> suppressedParts) {
			this.animation = animation;
			this.allowedParts = allowedParts;
			this.suppressedParts = Set.copyOf(suppressedParts);
		}

		private void setSuppressedParts(Set<String> parts) {
			suppressedParts = Set.copyOf(parts);
		}

		@Override
		public void tick() {
			if (running && animation.isActive()) {
				animation.tick();
			} else {
				running = false;
			}
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public Vec3f get3DTransform(String part, TransformType type,
				float tickDelta, Vec3f fallback) {
			if (!allowedParts.contains(part)) {
				return fallback;
			}
			if ("head".equals(part)) {
				return type == TransformType.POSITION
						? animation.get3DTransform(part, type, tickDelta,
								fallback)
						: fallback;
			}
			if (suppressedParts.contains(part)) {
				return fallback;
			}
			return animation.get3DTransform(part, type, tickDelta, fallback);
		}

		@Override
		public void setupAnim(float tickDelta) {
			animation.setupAnim(tickDelta);
		}

		private int currentTick() {
			return animation instanceof KeyframeAnimationPlayer player
					? player.getCurrentTick() : 0;
		}

		private int lengthTicks() {
			return animation instanceof KeyframeAnimationPlayer player
					? player.getData().endTick : 1;
		}

		@Override
		public FirstPersonMode getFirstPersonMode(float tickDelta) {
			return FirstPersonMode.NONE;
		}

		@Override
		public FirstPersonConfiguration getFirstPersonConfiguration(
				float tickDelta) {
			return new FirstPersonConfiguration(false, false, false, false);
		}
	}

	private PlayerLocomotionAnimation() {
	}
}
