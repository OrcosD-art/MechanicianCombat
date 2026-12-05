package com.tk.gun.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Full-screen visor transition authored by the supplied GUI animation. */
public final class HelmetScreenCoverAnimation {
	private static final Identifier FORWARD_TEXTURE = TkGun.id(
			"textures/gui/helmet_screen/helmet_screen_cover.png");
	private static final Identifier REVERSE_TEXTURE = TkGun.id(
			"textures/gui/helmet_screen/helmet_screen_reverse.png");
	private static final Identifier METADATA = TkGun.id(
			"helmet_screen_cover.json");
	private static final int DESIGN_WIDTH = 640;
	private static final int DESIGN_HEIGHT = 360;
	private static final int FAST_FRAMES = 7;
	private static final float FAST_FRAME_MILLIS = 50.0F;
	private static final float REVERSE_SECONDS = 0.5F;
	private static final float GUI_SWITCH_FADE_TICKS = 4.0F;

	private enum Mode {
		NONE,
		FORWARD,
		HOLD,
		REVERSE
	}

	private record Frame(int x, int y, int width, int height,
			int atlasX, int atlasY) {
	}

	private record Atlas(Identifier texture, List<Frame> frames,
			int textureWidth, int textureHeight) {
	}

	private static Atlas forwardAtlas;
	private static Atlas reverseAtlas;
	private static boolean loadAttempted;
	private static Mode mode = Mode.NONE;
	private static long trackedStartedAt = Long.MIN_VALUE;
	private static boolean trackedExpanded;
	private static int displayedFrame = -1;
	private static int reverseStartFrame;

	public static void render(DrawContext context, float tickDelta) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| client.options.hudHidden) {
			reset();
			return;
		}
		HelmetClientState.Transition transition =
				HelmetClientState.transition(client.player);
		if (transition == null) {
			reset();
			return;
		}
		ensureLoaded(client);
		if (forwardAtlas == null || forwardAtlas.frames.isEmpty()) {
			return;
		}
		renderGuiSwitchFade(context, transition,
				client.world.getTime() + tickDelta);

		if (transition.startedAt() != trackedStartedAt
				|| transition.expanded() != trackedExpanded) {
			trackedStartedAt = transition.startedAt();
			trackedExpanded = transition.expanded();
			if (transition.expanded() && transition.durationTicks() > 0) {
				mode = Mode.FORWARD;
				displayedFrame = 0;
			} else if (!transition.expanded()
					&& transition.durationTicks() > 0) {
				reverseStartFrame = lastVisibleFrame(reverseAtlas);
				mode = reverseStartFrame >= 0
						? Mode.REVERSE : Mode.NONE;
				displayedFrame = reverseStartFrame;
			} else {
				mode = Mode.NONE;
				displayedFrame = -1;
			}
		}

		if (mode == Mode.FORWARD) {
			float elapsedTicks = Math.max(0.0F, client.world.getTime()
					+ tickDelta - transition.startedAt());
			float durationMillis = transition.durationTicks() * 50.0F;
			displayedFrame = forwardFrame(elapsedTicks * 50.0F,
					durationMillis, forwardAtlas.frames.size());
			if (elapsedTicks >= transition.durationTicks()) {
				mode = Mode.HOLD;
			}
		} else if (mode == Mode.HOLD) {
			displayedFrame = forwardAtlas.frames.size() - 1;
		} else if (mode == Mode.REVERSE) {
			float elapsedTicks = Math.max(0.0F, client.world.getTime()
					+ tickDelta - transition.startedAt());
			float durationMillis = REVERSE_SECONDS * 1000.0F;
			displayedFrame = reverseFrame(elapsedTicks * 50.0F,
					durationMillis, reverseStartFrame);
			float progress = Math.min(1.0F, elapsedTicks
					/ (REVERSE_SECONDS * 20.0F));
			if (progress >= 1.0F) {
				mode = Mode.NONE;
			}
		}
		if (mode == Mode.NONE) {
			return;
		}
		Atlas atlas = mode == Mode.REVERSE
				&& reverseAtlas != null ? reverseAtlas : forwardAtlas;
		if (displayedFrame < 0
				|| displayedFrame >= atlas.frames.size()) {
			return;
		}
		Frame frame = atlas.frames.get(displayedFrame);
		if (frame.width <= 0 || frame.height <= 0) {
			return;
		}
		float scaleX = context.getScaledWindowWidth()
				/ (float) DESIGN_WIDTH;
		float scaleY = context.getScaledWindowHeight()
				/ (float) DESIGN_HEIGHT;
		context.getMatrices().push();
		try {
			context.getMatrices().scale(scaleX, scaleY, 1.0F);
			context.drawTexture(atlas.texture, frame.x, frame.y,
					frame.atlasX, frame.atlasY, frame.width, frame.height,
					atlas.textureWidth, atlas.textureHeight);
		} finally {
			context.getMatrices().pop();
		}
	}

	public static void reset() {
		mode = Mode.NONE;
		trackedStartedAt = Long.MIN_VALUE;
		trackedExpanded = false;
		displayedFrame = -1;
		reverseStartFrame = 0;
	}

	private static int lastVisibleFrame(Atlas atlas) {
		if (atlas == null) {
			return -1;
		}
		for (int index = atlas.frames().size() - 1;
			 index >= 0; index--) {
			Frame frame = atlas.frames().get(index);
			if (frame.width() > 0 && frame.height() > 0) {
				return index;
			}
		}
		return -1;
	}

	private static int forwardFrame(float elapsedMillis,
			float durationMillis, int frameCount) {
		if (frameCount <= 0) {
			return -1;
		}
		int lastFrame = frameCount - 1;
		float fastWindow = Math.min(durationMillis,
				FAST_FRAMES * FAST_FRAME_MILLIS);
		if (elapsedMillis < fastWindow) {
			int frame = (int) Math.floor(
					elapsedMillis / FAST_FRAME_MILLIS);
			return Math.max(0, Math.min(
					Math.min(FAST_FRAMES, frameCount) - 1, frame));
		}
		if (frameCount <= FAST_FRAMES) {
			return lastFrame;
		}
		float remainingMillis = Math.max(1.0F,
				durationMillis - fastWindow);
		float progress = Math.max(0.0F, Math.min(1.0F,
				(elapsedMillis - fastWindow) / remainingMillis));
		float accelerated = progress * progress;
		return Math.min(lastFrame, FAST_FRAMES
				+ (int) Math.floor(accelerated
						* (frameCount - FAST_FRAMES)));
	}

	private static int reverseFrame(float elapsedMillis,
			float durationMillis, int startFrame) {
		if (startFrame < 0) {
			return -1;
		}
		int fastFrames = Math.min(FAST_FRAMES, startFrame + 1);
		float tailWindow = Math.min(durationMillis,
				fastFrames * FAST_FRAME_MILLIS);
		float acceleratedWindow = Math.max(1.0F,
				durationMillis - tailWindow);
		if (elapsedMillis < acceleratedWindow) {
			int acceleratedStart = fastFrames;
			int acceleratedFrameCount =
					Math.max(1, startFrame - acceleratedStart + 1);
			float progress = Math.max(0.0F, Math.min(1.0F,
					elapsedMillis / acceleratedWindow));
			float accelerated = progress * progress;
			return Math.max(acceleratedStart, startFrame
					- (int) Math.floor(accelerated
							* acceleratedFrameCount));
		}
		float tailElapsed = Math.max(0.0F,
				elapsedMillis - acceleratedWindow);
		int tailIndex = Math.min(fastFrames - 1, (int) Math.floor(
				tailElapsed / FAST_FRAME_MILLIS));
		return fastFrames - 1 - tailIndex;
	}

	private static void renderGuiSwitchFade(DrawContext context,
			HelmetClientState.Transition transition, float tick) {
		if (transition.durationTicks() <= 0) {
			return;
		}
		float elapsed = tick - transition.startedAt();
		float alpha = 0.0F;
		float fadeTicks = Math.min(GUI_SWITCH_FADE_TICKS,
				transition.durationTicks() * 0.5F);
		if (!transition.expanded()) {
			// Opening switches back to the vanilla HUD immediately. Start
			// fading the black cover as the authored opening animation begins.
			if (elapsed >= 0.0F && elapsed < fadeTicks) {
				alpha = 1.0F - elapsed / fadeTicks;
			}
		} else {
			float untilSwitch = transition.durationTicks() - elapsed;
			if (elapsed >= 0.0F && untilSwitch >= 0.0F
					&& untilSwitch < fadeTicks) {
				alpha = 1.0F - untilSwitch / fadeTicks;
			} else if (elapsed >= transition.durationTicks()) {
				float sinceSwitch = elapsed - transition.durationTicks();
				if (sinceSwitch < fadeTicks) {
					alpha = 1.0F - sinceSwitch / fadeTicks;
				}
			}
		}
		if (alpha > 0.0F) {
			int value = (int) (Math.min(1.0F, alpha) * 255.0F);
			context.fill(0, 0, context.getScaledWindowWidth(),
					context.getScaledWindowHeight(), value << 24);
		}
	}

	private static void ensureLoaded(MinecraftClient client) {
		if (loadAttempted) {
			return;
		}
		loadAttempted = true;
		try (var resource = client.getResourceManager()
				.getResource(METADATA).orElseThrow().getInputStream();
			 var reader = new InputStreamReader(resource,
						StandardCharsets.UTF_8)) {
			JsonObject root = JsonParser.parseReader(reader)
					.getAsJsonObject();
			forwardAtlas = new Atlas(FORWARD_TEXTURE,
					parseFrames(root.getAsJsonArray("frames")),
					root.get("textureWidth").getAsInt(),
					root.get("textureHeight").getAsInt());
			reverseAtlas = new Atlas(REVERSE_TEXTURE,
					parseFrames(root.getAsJsonArray("reverseFrames")),
					root.get("reverseTextureWidth").getAsInt(),
					root.get("reverseTextureHeight").getAsInt());
		} catch (Exception exception) {
			TkGun.LOGGER.error(
					"[mechaniciancombat] Unable to load helmet screen animation",
					exception);
			forwardAtlas = null;
			reverseAtlas = null;
		}
	}

	private static List<Frame> parseFrames(JsonArray array) {
		List<Frame> frames = new ArrayList<>(array.size());
		for (JsonElement element : array) {
			JsonObject frame = element.getAsJsonObject();
			frames.add(new Frame(frame.get("x").getAsInt(),
					frame.get("y").getAsInt(),
					frame.get("width").getAsInt(),
					frame.get("height").getAsInt(),
					frame.get("atlasX").getAsInt(),
					frame.get("atlasY").getAsInt()));
		}
		return List.copyOf(frames);
	}

	private HelmetScreenCoverAnimation() {
	}
}
