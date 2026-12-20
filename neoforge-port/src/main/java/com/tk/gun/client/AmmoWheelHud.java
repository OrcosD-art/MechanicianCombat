package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.AmmoItems;
import com.tk.gun.item.GunAmmoData;
import com.tk.gun.screen.AmmoStorageScreenHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;

import java.io.InputStream;

/**
 * Renders the center-screen 8-slot radial ammo selection wheel while holding F.
 * Plays the radial expansion/retraction animation from
 * {@code ammo_wheel_anim.png} and settles onto {@code ammo_wheel.png},
 * mirroring {@link HeraldWheelHud}.
 */
public final class AmmoWheelHud {
	private static final Identifier WHEEL_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/hud/ammo_wheel.png");
	private static final Identifier WHEEL_ANIM_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/hud/ammo_wheel_anim.png");
	static final long OPEN_ANIM_FRAME_MS = 50L;
	private static final long CLOSE_ANIM_FRAME_MS = 20L;
	private static final int FALLBACK_WIDTH = 176;
	private static final int FALLBACK_HEIGHT = 112;
	private static final int HUB_CENTER_X = 88;
	private static final int HUB_CENTER_Y = 56;

	private static boolean metricsProbed;
	private static int wheelWidth = FALLBACK_WIDTH;
	private static int wheelHeight = FALLBACK_HEIGHT;
	private static boolean hasAnimTexture;
	private static int animWidth = FALLBACK_WIDTH;
	private static int animHeight = FALLBACK_HEIGHT;
	private static int animFrames = 1;

	private AmmoWheelHud() {
	}

	public static void clearMetricsCache() {
		metricsProbed = false;
	}

	static int currentClosingFrame() {
		if (!hasAnimTexture || !AmmoWheelClientState.isClosing()) {
			return -1;
		}
		int startFrame = (int) Math.min(animFrames - 1L,
				AmmoWheelClientState.closeStartElapsedMs() / OPEN_ANIM_FRAME_MS);
		int step = (int) (AmmoWheelClientState.closeElapsedMs() / CLOSE_ANIM_FRAME_MS);
		return startFrame - step;
	}

	public static void render(DrawContext context) {
		boolean open = AmmoWheelClientState.isOpen();
		boolean closing = !open && AmmoWheelClientState.isClosing();
		if (!open && !closing) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.world == null
				|| client.options.hudHidden || client.currentScreen != null) {
			AmmoWheelClientState.reset();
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
				AmmoWheelClientState.finishClosing();
				return;
			}
			int frameIndex = currentClosingFrame();
			if (frameIndex < 0) {
				AmmoWheelClientState.finishClosing();
				return;
			}
			context.drawTexture(WHEEL_ANIM_TEXTURE,
					drawX, drawY,
					0.0F, (float) (frameIndex * wheelHeight),
					wheelWidth, wheelHeight,
					animWidth, animHeight);
			return;
		}

		if (!TkGun.holdingGun(client.player)
				|| TkGun.isMeleeWeapon(client.player)) {
			AmmoWheelClientState.reset();
			return;
		}

		long elapsedMs = AmmoWheelClientState.openElapsedMs();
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

		ItemStack gun = GunAmmoData.heldGun(client.player);
		if (gun.isEmpty()) {
			AmmoWheelClientState.reset();
			return;
		}
		DefaultedList<ItemStack> items = GunAmmoData.read(
				gun, client.world.getRegistryManager());
		int selectedSlot = GunAmmoData.selected(gun);
		int hoveredSlot = AmmoWheelClientState.hoveredSlot();

		context.drawTexture(WHEEL_TEXTURE,
				drawX, drawY,
				0.0F, 0.0F,
				wheelWidth, wheelHeight,
				wheelWidth, wheelHeight);

		for (int slot = 0; slot < GunAmmoData.SIZE; slot++) {
			int left = drawX + AmmoStorageScreenHandler.slotX(slot);
			int top = drawY + AmmoStorageScreenHandler.slotY(slot);
			ItemStack stack = items.get(slot);
			boolean hasAmmo = !stack.isEmpty() && AmmoItems.isAmmo(stack);
			if (slot == hoveredSlot && hasAmmo) {
				context.fill(left - 1, top - 1, left + 17, top + 17, 0x7040FFF0);
			} else if (slot == selectedSlot) {
				context.fill(left - 1, top - 1, left + 17, top + 17, 0x66FFD24A);
			} else if (!hasAmmo) {
				context.fill(left, top, left + 16, top + 16, 0x55000000);
			}
			if (hasAmmo) {
				context.drawItem(stack, left, top);
				String count = String.valueOf(stack.getCount());
				int textW = client.textRenderer.getWidth(count);
				context.drawTextWithShadow(client.textRenderer, count,
						left + 16 - textW, top + 9, 0xFFFFFFFF);
			}
		}

		int labelSlot = hoveredSlot >= 0 ? hoveredSlot : selectedSlot;
		ItemStack labelStack = labelSlot >= 0 && labelSlot < items.size()
				? items.get(labelSlot) : ItemStack.EMPTY;
		Text caption = !labelStack.isEmpty() && AmmoItems.isAmmo(labelStack)
				? labelStack.getName()
				: Text.translatable("text.mechaniciancombat.empty");
		int textColor = hoveredSlot >= 0 ? 0xFF7CF5C8 : 0xFFE9E6E3;
		int captionW = client.textRenderer.getWidth(caption);
		int captionY = drawY + wheelHeight + 2;
		context.fill(hubScreenX - captionW / 2 - 4, captionY - 2,
				hubScreenX + captionW / 2 + 4, captionY + 10, 0x99101418);
		context.drawTextWithShadow(client.textRenderer, caption,
				hubScreenX - captionW / 2, captionY, textColor);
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
