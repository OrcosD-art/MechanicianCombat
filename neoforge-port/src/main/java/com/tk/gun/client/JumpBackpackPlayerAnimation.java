package com.tk.gun.client;

import com.tk.gun.TkGun;
import dev.kosmx.playerAnim.api.IPlayable;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.IActualAnimation;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Native PlayerAnimator playback for the player jump backpack poses. */
public final class JumpBackpackPlayerAnimation {
	private static final int LAYER_PRIORITY = 25;
	private static final Identifier LAYER_KEY =
			TkGun.id("jump_backpack_layer");
	private static final Identifier JUMP_ANIMATION =
			TkGun.id("backpack_air_jump");
	private static final Identifier FALLING_ANIMATION =
			TkGun.id("backpack_air_falling");

	private static final class TrackedLayer extends ModifierLayer<IAnimation> {
		Identifier activeClip;
	}

	public static void register() {
		PlayerAnimationAccess.REGISTER_ANIMATION_EVENT.register((player, stack) -> {
			TrackedLayer layer = new TrackedLayer();
			stack.addAnimLayer(LAYER_PRIORITY, layer);
			PlayerAnimationAccess.getPlayerAssociatedData(player)
					.set(LAYER_KEY, layer);
		});
	}

	public static void apply(AbstractClientPlayerEntity player,
			JumpBackpackClientState.Phase phase) {
		if (player == null) {
			return;
		}
		if (!player.isAlive()) {
			clear(player);
			return;
		}
		Identifier clip = switch (phase) {
			case READY_TO_FLY, FLYING ->
					JumpBackpackClientState.isFlyingBackward(player.getId())
							? FALLING_ANIMATION : JUMP_ANIMATION;
			case FALLING, HOVERING -> FALLING_ANIMATION;
			default -> null;
		};
		if (clip == null) {
			clear(player);
			return;
		}
		TrackedLayer layer = layerFor(player);
		if (layer == null) {
			TkGun.LOGGER.warn("[mechaniciancombat] PlayerAnimator layer unavailable for {}", player.getUuid());
			return;
		}
		if (clip.equals(layer.activeClip)) {
			return;
		}
		IPlayable playable = PlayerAnimationRegistry.getAnimation(clip);
		if (playable == null) {
			TkGun.LOGGER.warn("[mechaniciancombat] Missing PlayerAnimator animation {}", clip);
			return;
		}
		PlayerAnimationTransitions.play(layer,
				new HoldAnimation(player.getId(), clip, playable.playAnimation()),
				PlayerAnimationTransitions.QUICK_TICKS);
		layer.activeClip = clip;
		TkGun.LOGGER.info("[mechaniciancombat] PlayerAnimator play {} for {}", clip, player.getUuid());
	}

	private static TrackedLayer existingLayer(AbstractClientPlayerEntity player) {
		if (player == null) {
			return null;
		}
		try {
			IAnimation existing = PlayerAnimationAccess
					.getPlayerAssociatedData(player).get(LAYER_KEY);
			return existing instanceof TrackedLayer tracked ? tracked : null;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static TrackedLayer layerFor(AbstractClientPlayerEntity player) {
		TrackedLayer layer = existingLayer(player);
		if (layer != null) {
			return layer;
		}
		try {
			layer = new TrackedLayer();
			PlayerAnimationAccess.getPlayerAnimLayer(player)
					.addAnimLayer(LAYER_PRIORITY, layer);
			PlayerAnimationAccess.getPlayerAssociatedData(player)
					.set(LAYER_KEY, layer);
			return layer;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	public static void clear(AbstractClientPlayerEntity player) {
		TrackedLayer layer = existingLayer(player);
		if (layer != null && layer.activeClip != null) {
			layer.activeClip = null;
			PlayerAnimationTransitions.clear(
					layer, PlayerAnimationTransitions.QUICK_TICKS);
		}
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
			if (uuid.equals(player.getUuid())) {
				clear(player);
			}
		}
	}

	public static void clearAll() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.world == null) {
			return;
		}
		for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
			TrackedLayer layer = existingLayer(player);
			if (layer != null) {
				layer.activeClip = null;
				layer.setAnimation(null);
			}
		}
	}

	/**
	 * Keeps the final authored frame active after a one-shot clip reaches its
	 * end. PlayerAnimator's normal one-shot player deactivates at that point.
	 */
	private static final class HoldAnimation implements IAnimation {
		private final int playerId;
		private final Identifier clip;
		private final IActualAnimation<?> animation;
		private final Set<String> loggedParts = new HashSet<>();
		private boolean running = true;
		private int ageTicks;

		private HoldAnimation(int playerId, Identifier clip,
				IActualAnimation<?> animation) {
			this.playerId = playerId;
			this.clip = clip;
			this.animation = animation;
		}

		@Override
		public void tick() {
			if (running && animation.isActive()) {
				animation.tick();
				ageTicks++;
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
			Vec3f value = animation.get3DTransform(part, type, tickDelta, fallback);
			if ("body".equals(part) && type == TransformType.ROTATION) {
				float pitchOffset = JumpBackpackClientState.bodyPitchTiltRad(playerId);
				float rollOffset = JumpBackpackClientState.bodyRollTiltRad(playerId);
				if (Math.abs(pitchOffset) > 1.0E-4F || Math.abs(rollOffset) > 1.0E-4F) {
					value = new Vec3f(
							value.getX() + pitchOffset,
							value.getY(),
							value.getZ() + rollOffset);
				}
			}
			String diagnosticPart = part + ":" + type + ":" + ageTicks;
			if (Set.of("body", "torso", "leftArm", "rightArm",
					"head", "leftLeg", "rightLeg").contains(part)
					&& (ageTicks == 0 || ageTicks == 3 || ageTicks == 5)
					&& loggedParts.add(diagnosticPart)) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] jump pose transform clip={} tick={} part={} type={} "
								+ "fallback=({},{},{}) result=({},{},{})",
						clip, ageTicks, part, type,
						fallback.getX(), fallback.getY(), fallback.getZ(),
						value.getX(), value.getY(), value.getZ());
			}
			return value;
		}

		@Override
		public void setupAnim(float tickDelta) {
			animation.setupAnim(tickDelta);
		}

		@Override
		public FirstPersonMode getFirstPersonMode(float tickDelta) {
			return animation.getFirstPersonMode(tickDelta);
		}

		@Override
		public FirstPersonConfiguration getFirstPersonConfiguration(float tickDelta) {
			return animation.getFirstPersonConfiguration(tickDelta);
		}
	}

	private JumpBackpackPlayerAnimation() {
	}
}
