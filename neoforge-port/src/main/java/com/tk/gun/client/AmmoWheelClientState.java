package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.AmmoItems;
import com.tk.gun.item.GunAmmoData;
import com.tk.gun.net.SwitchAmmoPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.collection.DefaultedList;

/**
 * Client-side state for the hold-F radial ammo selection wheel, mirroring
 * {@link HeraldWheelClientState}'s spritesheet expand/retract animation timing.
 */
public final class AmmoWheelClientState {
	public static final int SLOT_COUNT = GunAmmoData.SIZE;
	public static final int HOLD_OPEN_TICKS = 4;

	private static boolean open;
	private static long openedAtMs;
	private static long openStartElapsedMs;
	private static boolean closing;
	private static long closedAtMs;
	private static long closeStartElapsedMs;
	private static int hoveredSlot = -1;

	private AmmoWheelClientState() {
	}

	public static boolean isOpen() {
		return open;
	}

	public static boolean isVisible() {
		return open || closing;
	}

	public static long openElapsedMs() {
		return open
				? openStartElapsedMs
						+ Math.max(0L, System.currentTimeMillis() - openedAtMs)
				: 0L;
	}

	public static boolean isClosing() {
		return closing;
	}

	public static long closeElapsedMs() {
		return closing ? Math.max(0L, System.currentTimeMillis() - closedAtMs) : 0L;
	}

	public static long closeStartElapsedMs() {
		return closeStartElapsedMs;
	}

	public static void finishClosing() {
		closing = false;
		closedAtMs = 0L;
		closeStartElapsedMs = 0L;
	}

	public static int hoveredSlot() {
		return hoveredSlot;
	}

	public static void tick(MinecraftClient client) {
		if (!open) {
			return;
		}
		if (client == null || client.player == null || client.world == null
				|| client.currentScreen != null
				|| !TkGun.holdingGun(client.player)
				|| TkGun.isMeleeWeapon(client.player)) {
			cancelClose(client);
			return;
		}
		updateHover(client);
	}

	public static void open(MinecraftClient client) {
		if (open || client == null || client.player == null
				|| client.currentScreen != null
				|| HeraldWheelClientState.isOpen()) {
			return;
		}
		long resumeElapsedMs = 0L;
		if (closing) {
			long currentRetractFrame = AmmoWheelHud.currentClosingFrame();
			if (currentRetractFrame > 0L) {
				resumeElapsedMs = currentRetractFrame
						* AmmoWheelHud.OPEN_ANIM_FRAME_MS;
			}
		}
		finishClosing();
		open = true;
		openStartElapsedMs = resumeElapsedMs;
		openedAtMs = System.currentTimeMillis();
		hoveredSlot = -1;
		if (client.mouse != null) {
			client.mouse.unlockCursor();
		}
		if (client.getSoundManager() != null) {
			client.getSoundManager().play(PositionedSoundInstance.master(
					SoundEvents.UI_BUTTON_CLICK.value(), 1.15F, 0.45F));
		}
	}

	/**
	 * Closes the wheel on F release, commits whichever non-empty ammo slot
	 * is currently hovered, and plays the reverse spritesheet retract animation.
	 */
	public static void confirmAndClose(MinecraftClient client) {
		if (!open) {
			return;
		}
		if (client != null) {
			updateHover(client);
		}
		int chosen = hoveredSlot;
		long elapsedOnClose = openElapsedMs();
		open = false;
		openStartElapsedMs = 0L;
		hoveredSlot = -1;
		if (client != null && client.currentScreen == null
				&& client.mouse != null) {
			client.mouse.lockCursor();
		}
		if (chosen >= 0 && client != null && client.player != null
				&& isSlotSelectable(client, chosen)) {
			if (client.getNetworkHandler() != null) {
				ClientPlayNetworking.send(SwitchAmmoPayload.selectSlot(chosen));
			}
			if (client.getSoundManager() != null) {
				client.getSoundManager().play(PositionedSoundInstance.master(
						SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 1.2F, 0.6F));
			}
		}
		startClosing(elapsedOnClose);
	}

	public static void cancelClose(MinecraftClient client) {
		boolean wasOpen = open;
		long elapsedOnClose = openElapsedMs();
		open = false;
		openStartElapsedMs = 0L;
		hoveredSlot = -1;
		if (wasOpen && client != null && client.currentScreen == null
				&& client.mouse != null) {
			client.mouse.lockCursor();
		}
		if (wasOpen) {
			startClosing(elapsedOnClose);
		} else {
			finishClosing();
		}
	}

	public static void reset() {
		open = false;
		openStartElapsedMs = 0L;
		hoveredSlot = -1;
		finishClosing();
	}

	private static void startClosing(long elapsedOnClose) {
		closing = true;
		closedAtMs = System.currentTimeMillis();
		closeStartElapsedMs = Math.max(0L, elapsedOnClose);
	}

	public static boolean isSlotSelectable(MinecraftClient client, int slot) {
		if (client == null || client.player == null || client.world == null
				|| slot < 0 || slot >= SLOT_COUNT) {
			return false;
		}
		ItemStack gun = GunAmmoData.heldGun(client.player);
		if (gun.isEmpty()) {
			return false;
		}
		DefaultedList<ItemStack> items = GunAmmoData.read(
				gun, client.world.getRegistryManager());
		ItemStack stack = items.get(slot);
		return !stack.isEmpty() && AmmoItems.isAmmo(stack);
	}

	private static void updateHover(MinecraftClient client) {
		if (client.mouse == null || client.getWindow() == null) {
			hoveredSlot = -1;
			return;
		}
		int fbWidth = Math.max(1, client.getWindow().getWidth());
		int fbHeight = Math.max(1, client.getWindow().getHeight());
		int scaledWidth = client.getWindow().getScaledWidth();
		int scaledHeight = client.getWindow().getScaledHeight();
		double mouseX = client.mouse.getX() * scaledWidth / (double) fbWidth;
		double mouseY = client.mouse.getY() * scaledHeight / (double) fbHeight;
		double centerX = scaledWidth / 2.0D;
		double centerY = scaledHeight / 2.0D;
		double dx = mouseX - centerX;
		double dy = mouseY - centerY;
		double distSq = dx * dx + dy * dy;
		int nextHover = -1;
		// 12px center deadzone prevents accidental switches on quick tap-holds.
		if (distSq >= 12.0D * 12.0D) {
			double angleDeg = Math.toDegrees(Math.atan2(dx, -dy));
			if (angleDeg < 0.0D) {
				angleDeg += 360.0D;
			}
			int sector = (int) Math.floor(((angleDeg + 22.5D) % 360.0D) / 45.0D);
			if (sector >= 0 && sector < SLOT_COUNT
					&& isSlotSelectable(client, sector)) {
				nextHover = sector;
			}
		}
		if (nextHover != hoveredSlot) {
			hoveredSlot = nextHover;
			if (nextHover >= 0 && client.getSoundManager() != null) {
				client.getSoundManager().play(PositionedSoundInstance.master(
						SoundEvents.UI_BUTTON_CLICK.value(), 1.45F, 0.35F));
			}
		}
	}
}
