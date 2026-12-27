package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;

/**
 * Limits yaw speed during every melee attack action. The camera remains
 * decoupled while the body and authored hit volumes follow at 6 degrees/tick.
 */
public final class ThunderHammerExAimController {
	private enum Phase {
		NONE,
		TURNING,
		FROZEN
	}

	private static boolean tracked;
	private static float previousYaw;
	private static float currentYaw;
	private static int inputTick = Integer.MIN_VALUE;
	private static float inputAnchorYaw;

	public static void tick(MinecraftClient client) {
		if (client.player == null) {
			reset();
			return;
		}
		GunClientState.Entry entry =
				GunClientState.get(client.player.getId());
		Phase phase = phase(client.player, entry);
		if (phase == Phase.NONE) {
			reset();
			return;
		}
		boolean justStarted = !tracked;
		if (justStarted) {
			currentYaw = phase == Phase.FROZEN
					? client.player.prevYaw : client.player.getYaw();
			previousYaw = currentYaw;
			tracked = true;
		} else {
			previousYaw = currentYaw;
		}
		if (phase == Phase.TURNING && !justStarted) {
			float desiredYaw = cameraYaw(client);
			currentYaw = TkGun.turnTowardsYaw(currentYaw, desiredYaw,
					turnSpeed(entry));
		}
		client.player.prevYaw = previousYaw;
		client.player.prevBodyYaw = previousYaw;
		client.player.prevHeadYaw = previousYaw;
		client.player.setYaw(currentYaw);
		client.player.setBodyYaw(currentYaw);
		client.player.setHeadYaw(currentYaw);
	}

	/**
	 * Mouse look on the local player can change yaw immediately, while the
	 * melee controller only ran once at the end of a tick. Clamp the result of
	 * every look change so a single tick can never consume more than the shared
	 * 6-degree budget.
	 */
	public static void clampAfterLookChange(ClientPlayerEntity player) {
		GunClientState.Entry entry = GunClientState.get(player.getId());
		Phase phase = phase(player, entry);
		if (phase == Phase.NONE) {
			return;
		}
		if (phase == Phase.FROZEN) {
			if (!tracked) {
				currentYaw = player.prevYaw;
				previousYaw = currentYaw;
				tracked = true;
			}
			player.setYaw(currentYaw);
			player.setBodyYaw(currentYaw);
			player.setHeadYaw(currentYaw);
			return;
		}
		if (inputTick != player.age) {
			inputTick = player.age;
			inputAnchorYaw = tracked ? currentYaw : player.prevYaw;
		}
		float limited = TkGun.turnTowardsYaw(inputAnchorYaw,
				player.getYaw(), turnSpeed(entry));
		player.setYaw(limited);
		player.setBodyYaw(limited);
		player.setHeadYaw(limited);
	}

	/** Interpolated heading for F3+B debug volumes. */
	public static float renderYaw(PlayerEntity player, float tickDelta) {
		if (!tracked) {
			return player.getYaw(tickDelta);
		}
		float delta = MathHelper.wrapDegrees(currentYaw - previousYaw);
		return MathHelper.wrapDegrees(previousYaw + delta * tickDelta);
	}

	public static void reset() {
		tracked = false;
		previousYaw = 0.0F;
		currentYaw = 0.0F;
		inputTick = Integer.MIN_VALUE;
		inputAnchorYaw = 0.0F;
	}

	private static Phase phase(PlayerEntity player, GunClientState.Entry entry) {
		if (entry == null) {
			return Phase.NONE;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client != null
				&& client.options.getPerspective() == Perspective.FIRST_PERSON
				&& player != null
				&& TkGun.isBasicCombatWeapon(player)) {
			// First-person Thunder Hammer and Kinetic Sword attacks do not constrain turning angle.
			return Phase.NONE;
		}
		if (entry.thunderHammerExHolding
				&& !entry.thunderHammerExAttack
				&& !entry.thunderHammerExReturning) {
			return Phase.TURNING;
		}
		if ((entry.thunderHammerExAttack
				&& !entry.thunderHammerExReturning)
				|| (entry.state == TkGun.State.MELEE
						&& entry.meleeHoldOver
						&& !entry.meleeReturning)) {
			return Phase.FROZEN;
		}
		if (entry.state.isMortar() && entry.state != TkGun.State.MORTAR_OVER) {
			return Phase.TURNING;
		}
		if (entry.state == TkGun.State.MELEE
				&& !entry.meleeReturning
				&& !entry.thunderHammerExReturning) {
			return Phase.TURNING;
		}
		if (entry.state == TkGun.State.FALL_ATTACK
				&& player != null
				&& TkGun.isBasicCombatWeapon(player)) {
			return Phase.TURNING;
		}
		return Phase.NONE;
	}

	private static float turnSpeed(GunClientState.Entry entry) {
		if (entry != null && entry.state.isMortar()) {
			return TkGun.MORTAR_TURN_DEG_PER_TICK;
		}
		if (entry != null && entry.state == TkGun.State.FALL_ATTACK) {
			return TkGun.FALL_ATTACK_UNBOOSTED_TURN_DEG_PER_TICK;
		}
		return TkGun.MELEE_ATTACK_TURN_DEG_PER_TICK;
	}

	private static float cameraYaw(MinecraftClient client) {
		Float shoulder = ShoulderSurfBridge.shoulderCameraYaw();
		return shoulder != null ? shoulder
				: client.gameRenderer.getCamera().getYaw();
	}

	private ThunderHammerExAimController() {
	}
}
