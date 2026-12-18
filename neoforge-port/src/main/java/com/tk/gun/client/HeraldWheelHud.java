package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.screen.EquipmentTreeNode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.InputStream;

/**
 * Renders Herald's center-screen 8-slot summon selection wheel while holding X.
 * Plays the radial expansion animation from {@code wireless_wheel_anim.png}
 * (exported from {@code wireless_wheel.gif}) and settles onto
 * {@code wireless_wheel.png}.
 */
public final class HeraldWheelHud {
	private static final Identifier WHEEL_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/hud/wireless_wheel.png");
	private static final Identifier WHEEL_ANIM_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/hud/wireless_wheel_anim.png");
	private static final Identifier SKILL_ICON_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/wireless_skill.png");
	private static final int SKILL_TEXTURE_SIZE = 256;
	private static final int ICON_SIZE = 16;
	private static final long OPEN_ANIM_FRAME_MS = 50L;
	private static final long CLOSE_ANIM_FRAME_MS = 20L;
	private static final int FALLBACK_WIDTH = 176;
	private static final int FALLBACK_HEIGHT = 212;
	/**
	 * Pixel center of the hub inside {@code wireless_wheel.png}, and clockwise
	 * 8-slot icon center offsets relative to the hub center (top = slot 0).
	 * Codex can calibrate these exact pixel offsets after importing the assets.
	 */
	private static final int HUB_CENTER_X = 88;
	private static final int HUB_CENTER_Y = 56;
	private static final int[][] SLOT_OFFSETS = {
			{0, -37},   // 0: Top (Golem)
			{26, -26},  // 1: Top-Right (Fortress)
			{37, 0},    // 2: Right (Reserved)
			{26, 26},   // 3: Bottom-Right (Reserved)
			{0, 37},    // 4: Bottom (Reserved)
			{-26, 26},  // 5: Bottom-Left (Reserved)
			{-37, 0},   // 6: Left (Reserved)
			{-26, -26}  // 7: Top-Left (Reserved)
	};

	private static boolean metricsProbed;
	private static int wheelWidth = FALLBACK_WIDTH;
	private static int wheelHeight = FALLBACK_HEIGHT;
	private static boolean hasAnimTexture;
	private static int animWidth = FALLBACK_WIDTH;
	private static int animHeight = FALLBACK_HEIGHT;
	private static int animFrames = 1;

	private HeraldWheelHud() {
	}

	public static void clearMetricsCache() {
		metricsProbed = false;
	}

	public static void render(DrawContext context) {
		boolean open = HeraldWheelClientState.isOpen();
		boolean closing = !open && HeraldWheelClientState.isClosing();
		if (!open && !closing) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.world == null
				|| client.options.hudHidden || client.currentScreen != null) {
			if (closing) {
				HeraldWheelClientState.finishClosing();
			}
			return;
		}
		ensureMetrics(client);

		int screenW = context.getScaledWindowWidth();
		int screenH = context.getScaledWindowHeight();
		int hubScreenX = screenW / 2;
		int hubScreenY = screenH / 2;
		int drawX = hubScreenX - HUB_CENTER_X;
		int drawY = hubScreenY - HUB_CENTER_Y;

		if (closing) {
			if (!hasAnimTexture) {
				HeraldWheelClientState.finishClosing();
				return;
			}
			int startFrame = (int) Math.min(animFrames - 1L,
					HeraldWheelClientState.closeStartElapsedMs() / OPEN_ANIM_FRAME_MS);
			int step = (int) (HeraldWheelClientState.closeElapsedMs() / CLOSE_ANIM_FRAME_MS);
			int frameIndex = startFrame - step;
			if (frameIndex < 0) {
				HeraldWheelClientState.finishClosing();
				return;
			}
			context.drawTexture(WHEEL_ANIM_TEXTURE,
					drawX, drawY,
					0.0F, (float) (frameIndex * wheelHeight),
					wheelWidth, wheelHeight,
					animWidth, animHeight);
			return;
		}

		long elapsedMs = HeraldWheelClientState.openElapsedMs();
		int frameIndex = hasAnimTexture
				? (int) Math.min(animFrames - 1L, elapsedMs / OPEN_ANIM_FRAME_MS)
				: animFrames;
		boolean animating = hasAnimTexture && frameIndex < animFrames - 1;

		if (animating) {
			context.drawTexture(WHEEL_ANIM_TEXTURE,
					drawX, drawY,
					0.0F, (float) (frameIndex * wheelHeight),
					wheelWidth, wheelHeight,
					animWidth, animHeight);
			return;
		}

		context.drawTexture(WHEEL_TEXTURE,
				drawX, drawY,
				0.0F, 0.0F,
				wheelWidth, wheelHeight,
				wheelWidth, wheelHeight);

		String activeId = HeraldWheelClientState.selectedSummonId(client);
		int hoveredSlot = HeraldWheelClientState.hoveredSlot();
		for (int slot = 0; slot < HeraldWheelClientState.SLOT_COUNT; slot++) {
			int cx = hubScreenX + SLOT_OFFSETS[slot][0];
			int cy = hubScreenY + SLOT_OFFSETS[slot][1];
			int left = cx - 8;
			int top = cy - 8;
			boolean unlocked = HeraldWheelClientState.isSlotUnlocked(client, slot);
			if (!unlocked) {
				context.fill(left, top, left + 16, top + 16, 0x88000000);
				continue;
			}
			String summonId = HeraldWheelClientState.slotSummonId(slot);
			boolean selected = summonId.equals(activeId);
			boolean hovered = slot == hoveredSlot;
			if (hovered) {
				context.fill(left - 1, top - 1, left + 17, top + 17, 0x6640FFF0);
			} else if (selected) {
				context.fill(left - 1, top - 1, left + 17, top + 17, 0x4480FF40);
			}
			EquipmentTreeNode skillNode = slotSkillNode(slot);
			if (skillNode != null) {
				context.drawTexture(SKILL_ICON_TEXTURE,
						left, top,
						(float) skillNode.cellX(), (float) skillNode.cellY(),
						ICON_SIZE, ICON_SIZE,
						SKILL_TEXTURE_SIZE, SKILL_TEXTURE_SIZE);
			}
			int cdTicks = HeraldWheelClientState.cooldownTicksFor(summonId);
			if (cdTicks > 0) {
				context.fill(left, top, left + 16, top + 16, 0x99000000);
				String sec = String.valueOf(Math.max(1, (cdTicks + 19) / 20));
				int textW = client.textRenderer.getWidth(sec);
				context.drawTextWithShadow(client.textRenderer, sec,
						cx - textW / 2, cy - 4, 0xFFFFAA44);
			}
		}

		// Status caption underneath the wheel.
		int labelSlot = hoveredSlot >= 0 ? hoveredSlot : slotForId(activeId);
		Text caption;
		int color;
		if (labelSlot >= 0 && HeraldWheelClientState.isSlotUnlocked(client, labelSlot)) {
			String id = HeraldWheelClientState.slotSummonId(labelSlot);
			int cd = HeraldWheelClientState.cooldownTicksFor(id);
			Text name = summonDisplayName(id);
			if (cd > 0) {
				caption = Text.translatable(
						"hud.mechaniciancombat.herald_wheel.cooldown",
						name, Math.max(1, (cd + 19) / 20));
				color = 0xFFFFB84D;
			} else {
				caption = Text.translatable(
						"hud.mechaniciancombat.herald_wheel.ready", name);
				color = 0xFF7CF5C8;
			}
		} else {
			caption = Text.translatable(
					"hud.mechaniciancombat.herald_wheel.no_summon");
			color = 0xFFA7ADB3;
		}
		int captionW = client.textRenderer.getWidth(caption);
		int captionY = hubScreenY + 42;
		context.fill(hubScreenX - captionW / 2 - 4, captionY - 2,
				hubScreenX + captionW / 2 + 4, captionY + 10, 0x99101418);
		context.drawTextWithShadow(client.textRenderer, caption,
				hubScreenX - captionW / 2, captionY, color);
	}

	public static Text summonDisplayName(String summonId) {
		if (HeraldWheelClientState.SUMMON_GOLEM.equals(summonId)) {
			return Text.translatable("equipment_tree.mechaniciancombat.herald_golem");
		}
		if (HeraldWheelClientState.SUMMON_FORTRESS.equals(summonId)) {
			return Text.translatable("equipment_tree.mechaniciancombat.herald_fortress");
		}
		return Text.translatable("equipment_tree.mechaniciancombat.herald_antenna");
	}

	private static int slotForId(String summonId) {
		if (HeraldWheelClientState.SUMMON_GOLEM.equals(summonId)) {
			return 0;
		}
		if (HeraldWheelClientState.SUMMON_FORTRESS.equals(summonId)) {
			return 1;
		}
		return -1;
	}

	private static EquipmentTreeNode slotSkillNode(int slot) {
		return switch (slot) {
			case 0 -> EquipmentTreeNode.HERALD_GOLEM;
			case 1 -> EquipmentTreeNode.HERALD_FORTRESS;
			default -> null;
		};
	}

	private static void ensureMetrics(MinecraftClient client) {
		if (metricsProbed) {
			return;
		}
		metricsProbed = true;
		wheelWidth = FALLBACK_WIDTH;
		wheelHeight = FALLBACK_HEIGHT;
		hasAnimTexture = false;
		animWidth = FALLBACK_WIDTH;
		animHeight = FALLBACK_HEIGHT;
		animFrames = 1;
		var rm = client.getResourceManager();
		if (rm == null) {
			return;
		}
		rm.getResource(WHEEL_TEXTURE).ifPresent(res -> {
			try (InputStream in = res.getInputStream();
					NativeImage img = NativeImage.read(in)) {
				wheelWidth = Math.max(16, img.getWidth());
				wheelHeight = Math.max(16, img.getHeight());
			} catch (Exception ignored) {
			}
		});
		rm.getResource(WHEEL_ANIM_TEXTURE).ifPresent(res -> {
			try (InputStream in = res.getInputStream();
					NativeImage img = NativeImage.read(in)) {
				animWidth = Math.max(16, img.getWidth());
				animHeight = Math.max(16, img.getHeight());
				if (wheelHeight > 0 && animHeight >= wheelHeight) {
					animFrames = Math.max(1, animHeight / wheelHeight);
					hasAnimTexture = animFrames > 1;
				}
			} catch (Exception ignored) {
			}
		});
	}
}
