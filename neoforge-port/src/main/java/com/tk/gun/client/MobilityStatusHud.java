package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

/**
 * Integrated-HUD mobility status bar sourced from {@code 机动状态栏.ase}
 * ({@code textures/gui/hud/mobility_status_hud.png}, 64x832 = 13 stacked 64x64 strips).
 *
 * <p>Shown only while the closed-visor integrated armor HUD is active, docked flush
 * against the left edge of the integrated offhand gold slot ({@code x=208, y=337..358}
 * in the 640x360 design canvas):
 * <ul>
 *   <li>Strips 0..6: authored expand sequence ({@code 展开}, 7 frames @ 60 ms = 420 ms).</li>
 *   <li>Strips 7..10: authored vanish sequence ({@code 消失}, 4 frames @ 60 ms = 240 ms).</li>
 *   <li>Strips 11..12: separated {@code F06} housing ({@code 图层 1}) and dual propellant
 *       tubes ({@code 图层 2}) for 1-px smooth continuous drain across all 29 pixel positions
 *       ({@code shift = 0..28 px}, matching authored {@code F06..F13} at every 4-px stop).</li>
 * </ul>
 */
public final class MobilityStatusHud {
	private static final Identifier TEXTURE = TkGun.id(
			"textures/gui/hud/mobility_status_hud.png");
	private static final int FRAME_SIZE = 64;
	private static final int STRIP_COUNT = 13;
	private static final int TEXTURE_HEIGHT = FRAME_SIZE * STRIP_COUNT;
	private static final int EXPAND_FRAMES = 7;
	private static final int VANISH_START_STRIP = 7;
	private static final int VANISH_FRAMES = 4;
	private static final int DRAIN_HOUSING_V = 11 * FRAME_SIZE;
	private static final int DRAIN_TUBES_V = 12 * FRAME_SIZE;

	private static final float FRAME_MS = 60.0F;
	private static final float EXPAND_TOTAL_MS = EXPAND_FRAMES * FRAME_MS;
	private static final float EXPAND_TICKS = EXPAND_TOTAL_MS / 50.0F;
	private static final float VANISH_TOTAL_MS = VANISH_FRAMES * FRAME_MS;
	/** Max rightward carriage slide from full (F06, shift=0) to empty (F13, shift=28). */
	private static final int MAX_SHIFT = 28;
	/** Smooth refill speed (px/ms) when a chained dodge refreshes an already-expanded bar. */
	private static final float REFILL_PX_PER_MS = MAX_SHIFT / 120.0F;
	/** Max quick-retract time (ms) when a sprint is cancelled mid-bar before playing vanish. */
	private static final float FULL_RETRACT_MS = 110.0F;

	/**
	 * Design-space draw origin in {@link ArmorIntegratedHud}'s 640x360 canvas:
	 * right edge x=144+63=207 sits flush against the gold offhand slot (x=208),
	 * bottom edge y=295+63=358 sits flush with the hotbar bottom (y=358).
	 */
	private static final int DRAW_X = 144;
	private static final int DRAW_Y = 295;

	private enum Phase {
		HIDDEN,
		EXPANDING,
		ACTIVE,
		RETRACTING_TO_VANISH,
		VANISHING
	}

	private static Phase phase = Phase.HIDDEN;
	private static long phaseStartMs;
	private static long lastFrameMs;
	private static float displayShift;
	private static float retractStartShift;
	private static float retractDurationMs;
	private static float frozenRatio = 1.0F;
	private static int trackedPlayerId = -1;

	private MobilityStatusHud() {
	}

	public static void reset() {
		phase = Phase.HIDDEN;
		phaseStartMs = 0L;
		lastFrameMs = 0L;
		displayShift = 0.0F;
		retractStartShift = 0.0F;
		retractDurationMs = 0.0F;
		frozenRatio = 1.0F;
		trackedPlayerId = -1;
	}

	/**
	 * Renders inside {@link ArmorIntegratedHud}'s translated 640x360 matrix stack
	 * (visor-closed integrated HUD only).
	 */
	public static void renderIntegrated(DrawContext context,
			ClientPlayerEntity player) {
		if (player == null) {
			reset();
			return;
		}
		int playerId = player.getId();
		if (trackedPlayerId != playerId) {
			reset();
			trackedPlayerId = playerId;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		float tickDelta = client != null
				? client.getRenderTickCounter().getTickDelta(false) : 0.0F;
		long nowMs = Util.getMeasuringTimeMs();
		float dtMs = lastFrameMs == 0L ? 0.0F
				: MathHelper.clamp(nowMs - lastFrameMs, 0.0F, 100.0F);
		lastFrameMs = nowMs;

		boolean active = GunClientState.dashing(playerId);
		boolean conditionDriven = GunClientState.isConditionDrivenDash(playerId);
		boolean anchorPaused = SoulAnchorSkillClientState.active(playerId);

		switch (phase) {
			case HIDDEN -> {
				if (active) {
					phase = Phase.EXPANDING;
					phaseStartMs = nowMs;
					displayShift = 0.0F;
					frozenRatio = 1.0F;
				}
			}
			case EXPANDING -> {
				float elapsed = nowMs - phaseStartMs;
				if (!active) {
					if (elapsed < FRAME_MS * 2.0F) {
						enterVanishing(nowMs);
					} else {
						float progress = MathHelper.clamp(
								elapsed / EXPAND_TOTAL_MS, 0.0F, 1.0F);
						enterRetracting(nowMs, (1.0F - progress) * MAX_SHIFT);
					}
				} else if (elapsed >= EXPAND_TOTAL_MS) {
					phase = Phase.ACTIVE;
					phaseStartMs = nowMs;
					displayShift = 0.0F;
				}
			}
			case ACTIVE -> {
				if (!active) {
					if (displayShift >= MAX_SHIFT - 0.5F) {
						enterVanishing(nowMs);
					} else {
						enterRetracting(nowMs, displayShift);
					}
				} else {
					float targetShift = computeTargetShift(
							playerId, tickDelta, conditionDriven, anchorPaused);
					if (targetShift >= displayShift) {
						displayShift = targetShift;
					} else {
						// Smooth refill on chained dodge refresh (or return to condition hold).
						displayShift = Math.max(targetShift,
								displayShift - REFILL_PX_PER_MS * dtMs);
					}
				}
			}
			case RETRACTING_TO_VANISH -> {
				if (active) {
					phase = Phase.ACTIVE;
					phaseStartMs = nowMs;
				} else {
					float elapsed = nowMs - phaseStartMs;
					float progress = retractDurationMs <= 0.0F ? 1.0F
							: MathHelper.clamp(elapsed / retractDurationMs,
									0.0F, 1.0F);
					displayShift = MathHelper.lerp(progress,
							retractStartShift, (float) MAX_SHIFT);
					if (progress >= 1.0F) {
						enterVanishing(nowMs);
					}
				}
			}
			case VANISHING -> {
				if (active) {
					phase = Phase.EXPANDING;
					phaseStartMs = nowMs;
					displayShift = 0.0F;
					frozenRatio = 1.0F;
				} else if (nowMs - phaseStartMs >= VANISH_TOTAL_MS) {
					phase = Phase.HIDDEN;
				}
			}
		}

		switch (phase) {
			case HIDDEN -> {
				// Nothing to draw.
			}
			case EXPANDING -> {
				int frame = MathHelper.clamp(
						(int) ((nowMs - phaseStartMs) / FRAME_MS),
						0, EXPAND_FRAMES - 1);
				drawStrip(context, frame);
			}
			case ACTIVE, RETRACTING_TO_VANISH -> {
				int shift = MathHelper.clamp(
						Math.round(displayShift), 0, MAX_SHIFT);
				drawSmoothDrain(context, shift);
			}
			case VANISHING -> {
				int frame = MathHelper.clamp(
						(int) ((nowMs - phaseStartMs) / FRAME_MS),
						0, VANISH_FRAMES - 1);
				drawStrip(context, VANISH_START_STRIP + frame);
			}
		}
	}

	private static float computeTargetShift(int playerId, float tickDelta,
			boolean conditionDriven, boolean anchorPaused) {
		if (conditionDriven) {
			frozenRatio = 1.0F;
			return 0.0F;
		}
		if (anchorPaused) {
			return (1.0F - frozenRatio) * MAX_SHIFT;
		}
		float remaining = GunClientState.timedDashRemainingTicks(
				playerId, tickDelta);
		int maxTicks = Math.max(1, GunClientState.timedDashMaxTicks(playerId));
		float effectiveWindow = Math.max(1.0F, maxTicks - EXPAND_TICKS);
		float ratio = MathHelper.clamp(remaining / effectiveWindow, 0.0F, 1.0F);
		frozenRatio = ratio;
		return (1.0F - ratio) * MAX_SHIFT;
	}

	private static void enterRetracting(long nowMs, float fromShift) {
		phase = Phase.RETRACTING_TO_VANISH;
		phaseStartMs = nowMs;
		retractStartShift = MathHelper.clamp(fromShift, 0.0F, (float) MAX_SHIFT);
		float fraction = (MAX_SHIFT - retractStartShift) / (float) MAX_SHIFT;
		retractDurationMs = Math.max(40.0F, fraction * FULL_RETRACT_MS);
	}

	private static void enterVanishing(long nowMs) {
		phase = Phase.VANISHING;
		phaseStartMs = nowMs;
		displayShift = MAX_SHIFT;
	}

	private static void drawStrip(DrawContext context, int stripIndex) {
		context.drawTexture(TEXTURE, DRAW_X, DRAW_Y,
				0.0F, stripIndex * FRAME_SIZE,
				FRAME_SIZE, FRAME_SIZE, FRAME_SIZE, TEXTURE_HEIGHT);
	}

	/**
	 * Plan 1A dual-layer pixel-exact 1-px drain across {@code shift = 0..28}:
	 * reproduces authored {@code F06..F13} at every 4-px stop while sliding smoothly
	 * one pixel at a time in between.
	 */
	private static void drawSmoothDrain(DrawContext context, int shift) {
		// Layer 0 (housing): static right rail + flange, then sliding left wheel + clamp + 2-px shadow.
		int railStart = 33 + shift;
		int railWidth = FRAME_SIZE - railStart;
		if (railWidth > 0) {
			context.drawTexture(TEXTURE, DRAW_X + railStart, DRAW_Y + 41,
					railStart, DRAIN_HOUSING_V + 41,
					railWidth, 23, FRAME_SIZE, TEXTURE_HEIGHT);
		}
		int leftCapWidth = Math.min(19, 61 - (14 + shift));
		if (leftCapWidth > 0) {
			context.drawTexture(TEXTURE, DRAW_X + 14 + shift, DRAW_Y + 41,
					14, DRAIN_HOUSING_V + 41,
					leftCapWidth, 23, FRAME_SIZE, TEXTURE_HEIGHT);
		}

		// Layer 1 (propellant tubes): right-anchored pink tube body, sliding left nozzle, fixed right cap.
		int tubeStart = 35 + shift;
		if (tubeStart < 61) {
			context.drawTexture(TEXTURE, DRAW_X + tubeStart, DRAW_Y + 44,
					tubeStart, DRAIN_TUBES_V + 44,
					61 - tubeStart, 16, FRAME_SIZE, TEXTURE_HEIGHT);
		}
		int nozzleWidth = Math.min(5, 61 - (30 + shift));
		if (nozzleWidth > 0) {
			context.drawTexture(TEXTURE, DRAW_X + 30 + shift, DRAW_Y + 44,
					30, DRAIN_TUBES_V + 44,
					nozzleWidth, 16, FRAME_SIZE, TEXTURE_HEIGHT);
		}
		context.drawTexture(TEXTURE, DRAW_X + 61, DRAW_Y + 44,
				61, DRAIN_TUBES_V + 44,
				2, 16, FRAME_SIZE, TEXTURE_HEIGHT);
	}
}
