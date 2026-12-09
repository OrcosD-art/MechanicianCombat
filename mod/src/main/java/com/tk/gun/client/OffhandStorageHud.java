package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackAmmoData;
import com.tk.gun.item.BackpackLauncherRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;

/**
 * Draws the vanilla-style right-side backpack ammunition slot (when outside the
 * integrated armor HUD) and highlights the vanilla offhand slot when an offhand
 * heavy cannon is actively wielded.
 */
public final class OffhandStorageHud {
	private static final Identifier VANILLA_OFFHAND_RIGHT =
			Identifier.ofVanilla("hud/hotbar_offhand_right");
	private static final Identifier VANILLA_HOTBAR_SELECTION =
			Identifier.ofVanilla("hud/hotbar_selection");

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.options.hudHidden
				|| ArmorIntegratedHud.shouldReplaceVanillaHud()) {
			return;
		}
		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();

		// Vanilla HUD: right side of hotbar shows the backpack launcher slot
		// using the vanilla right-offhand frame so the left offhand slot stays
		// dedicated to the player's actual offhand (including heavy cannons).
		if (BackpackLauncherRules.hasActiveLauncher(client.player)) {
			ItemStack stored = BackpackAmmoData.stored(client.player);
			boolean battleBanner =
					BackpackLauncherRules.isBattleBannerInstalled(client.player);
			int x = width / 2 + 91;
			int y = height - 23;
			context.drawGuiTexture(VANILLA_OFFHAND_RIGHT, x, y, 29, 24);
			int itemX = x + 10;
			int itemY = y + 3;
			if (!stored.isEmpty() && battleBanner) {
				drawItemWithoutCooldown(context, client, stored, itemX, itemY);
			} else if (!stored.isEmpty()) {
				context.drawItem(stored, itemX, itemY);
				context.drawItemInSlot(client.textRenderer, stored, itemX, itemY);
			}
		}

		// Highlight vanilla's offhand slot when the offhand heavy cannon is active.
		if (TkGun.isHeavyGunActive(client.player)) {
			Arm offhandArm = client.player.getMainArm().getOpposite();
			int slotX = offhandArm == Arm.LEFT
					? width / 2 - 91 - 29 - 1
					: width / 2 + 91 + 6;
			context.drawGuiTexture(VANILLA_HOTBAR_SELECTION,
					slotX, height - 23, 24, 23);
		}
	}

	static void drawItemWithoutCooldown(DrawContext context,
			MinecraftClient client, ItemStack stack, int x, int y) {
		context.drawItem(stack, x, y);
		if (stack.getCount() > 1) {
			String count = String.valueOf(stack.getCount());
			context.drawText(client.textRenderer, count,
					x + 19 - client.textRenderer.getWidth(count) - 2,
					y + 9, 0xFFFFFFFF, true);
		}
	}

	private OffhandStorageHud() {
	}
}
