package com.tk.gun.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * Full-screen visor close/open GUI transition authored in {@code 头盔闭合GUI动画.ase}
 * (160x90, 19 frames packed vertically as 160x1710).
 *
 * <ul>
 *   <li>Closing plays frames {@code 0 -> 18} scaled linearly to the helmet's
 *       authored close duration; opening plays the exact reverse {@code 18 -> 0}
 *       scaled linearly to the helmet's open duration.</li>
 *   <li>Flushes prior GUI batches, disables depth test, and renders at
 *       {@code Z = +1000} edge-to-edge so 3D hotbar items ({@code Z = 150}) and
 *       stack text ({@code Z = 200}) in both vanilla and integrated HUDs can
 *       never poke through the visor plates.</li>
 * </ul>
 */
public final class HelmetScreenCoverAnimation {
	private static final Identifier TEXTURE = TkGun.id(
			"textures/gui/helmet_screen/helmet_screen_cover.png");
	private static final int FRAME_WIDTH = 160;
	private static final int FRAME_HEIGHT = 90;
	public static final int FRAME_COUNT = 19;
	private static final int TEXTURE_HEIGHT = FRAME_HEIGHT * FRAME_COUNT;
	/** Frame 11 is 100% opaque across both viewport and hotbar. */
	public static final float CLOSE_HUD_SWITCH_PROGRESS = 11.5F / FRAME_COUNT;
	public static final float OPEN_HUD_SWITCH_PROGRESS =
			1.0F - CLOSE_HUD_SWITCH_PROGRESS;

	private HelmetScreenCoverAnimation() {
	}

	public static void render(DrawContext context, float tickDelta) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| client.options.hudHidden) {
			return;
		}
		HelmetClientState.Transition transition =
				HelmetClientState.transition(client.player);
		if (transition == null || transition.durationTicks() <= 0
				|| transition.startedAt() <= 0L) {
			return;
		}
		float elapsed = (client.world.getTime() + tickDelta)
				- transition.startedAt();
		if (elapsed < 0.0F || elapsed >= transition.durationTicks()) {
			return;
		}
		float progress = Math.max(0.0F,
				Math.min(0.9999F, elapsed / transition.durationTicks()));
		int index = Math.min(FRAME_COUNT - 1,
				(int) Math.floor(progress * FRAME_COUNT));
		int frame = transition.expanded()
				? index
				: (FRAME_COUNT - 1 - index);
		if (frame < 0 || frame >= FRAME_COUNT) {
			return;
		}

		int screenW = context.getScaledWindowWidth();
		int screenH = context.getScaledWindowHeight();
		float scaleX = screenW / (float) FRAME_WIDTH;
		float scaleY = screenH / (float) FRAME_HEIGHT;

		// Flush prior HUD draws (hotbar items at Z=150, counts at Z=200), then
		// render above every HUD layer with depth testing disabled.
		context.draw();
		context.getMatrices().push();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		try {
			context.getMatrices().translate(0.0F, 0.0F, 1000.0F);
			context.getMatrices().scale(scaleX, scaleY, 1.0F);
			context.drawTexture(TEXTURE, 0, 0,
					0.0F, frame * (float) FRAME_HEIGHT,
					FRAME_WIDTH, FRAME_HEIGHT,
					FRAME_WIDTH, TEXTURE_HEIGHT);
			context.draw();
		} finally {
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			context.getMatrices().pop();
		}
	}

	public static void reset() {
		// Stateless: frame is derived directly from HelmetClientState.transition().
	}
}
