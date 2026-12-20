package com.tk.gun.client;

import com.tk.gun.TkGun;
import dev.kosmx.playerAnim.api.IPlayable;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IActualAnimation;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.UUID;

/** One-shot upper-body animation for deploying the War Banner. */
public final class WarBannerPlayerAnimation {
	/** Above Better Combat (2000) and the gun/sword pose bridge (2100). */
	private static final int LAYER_PRIORITY = 2101;
	private static final Identifier LAYER_KEY =
			TkGun.id("war_banner_layer");
	private static final Identifier CLIP = TkGun.id("flag_skill");

	private static final class TrackedLayer extends ModifierLayer<IAnimation> {
		boolean active;
	}

	public static void register() {
		PlayerAnimationAccess.REGISTER_ANIMATION_EVENT.register((player, stack) -> {
			TrackedLayer layer = new TrackedLayer();
			stack.addAnimLayer(LAYER_PRIORITY, layer);
			PlayerAnimationAccess.getPlayerAssociatedData(player)
					.set(LAYER_KEY, layer);
		});
	}

	public static void play(AbstractClientPlayerEntity player, boolean gunHeld) {
		if (player == null) {
			return;
		}
		if (gunHeld) {
			// The gun rig consumes skill_flag_gun through GeckoLib and bridges
			// its body pose back to PlayerAnimator. A second upper-body clip
			// would overwrite the authored arms, head and legs.
			clear(player.getUuid());
			return;
		}
		TrackedLayer layer = layerFor(player);
		if (layer == null) {
			return;
		}
		if (layer.active) {
			return;
		}
		IPlayable playable = PlayerAnimationRegistry.getAnimation(CLIP);
		if (playable == null) {
			TkGun.LOGGER.warn("[mechaniciancombat] Missing War Banner PlayerAnimator clip {}", CLIP);
			return;
		}
		PlayerAnimationTransitions.play(layer,
				new HoldAnimation(playable.playAnimation()),
				PlayerAnimationTransitions.NORMAL_TICKS);
		layer.active = true;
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
				TrackedLayer layer = existingLayer(player);
				if (layer != null && layer.active) {
					layer.active = false;
					PlayerAnimationTransitions.clear(
							layer, PlayerAnimationTransitions.NORMAL_TICKS);
				}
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
				layer.active = false;
				layer.setAnimation(null);
			}
		}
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

	private static final class HoldAnimation implements IAnimation {
		private final IActualAnimation<?> animation;
		private boolean running = true;

		private HoldAnimation(IActualAnimation<?> animation) {
			this.animation = animation;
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
			if ("head".equals(part)) {
				// Keep horizontal/pitch rotation fully vanilla. A future clip may
				// author head position to keep it attached to the animated chest;
				// otherwise the lower normal-pose layer supplies that position.
				return type == TransformType.POSITION
						? animation.get3DTransform(
								part, type, tickDelta, fallback)
						: fallback;
			}
			// skill_flag only authors the upper body. Keep every other player
			// channel on the lower animation layer's pose.
			if (!"torso".equals(part) && !"rightArm".equals(part)
					&& !"leftArm".equals(part)) {
				return fallback;
			}
			return animation.get3DTransform(part, type, tickDelta, fallback);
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

	private WarBannerPlayerAnimation() {
	}
}
