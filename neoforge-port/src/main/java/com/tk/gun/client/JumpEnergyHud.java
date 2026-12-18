package com.tk.gun.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackAmmoData;
import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.net.CombatBackpackStatusPayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/**
 * Authored thruster energy & missile gauge migrated to {@code 推进器gui.ase}
 * ({@code textures/gui/hud/thruster_energy_hud.png}, 105x123 = 3 stacked 105x41 strips).
 *
 * <ul>
 *   <li>Strip 0 (y=0..40): metallic housing, dark upper missile recess, slimmer energy cavity, gold diamond emblem.</li>
 *   <li>Strip 1 (y=41..81): upper row of 9 missile pixel clusters (x=3+i*7, y=14..18, 5x5 each)
 *       and slimmer coral-striped energy fill (x=4..71, y=24..33, 68x10 px, V-notched around diamond).</li>
 *   <li>Strip 2 (y=82..122): pure-white silhouette mask for pixel-exact empty red flashing.</li>
 * </ul>
 */
public final class JumpEnergyHud {
	private static final Identifier TEXTURE =
			Identifier.of("mechaniciancombat", "textures/gui/hud/thruster_energy_hud.png");
	private static final int PANEL_WIDTH = 105;
	private static final int PANEL_HEIGHT = 41;
	private static final int TEXTURE_HEIGHT = PANEL_HEIGHT * 3;
	private static final int FILL_STRIP_V = PANEL_HEIGHT;
	private static final int MASK_STRIP_V = PANEL_HEIGHT * 2;
	private static final int BAR_X = 4;
	private static final int BAR_Y = 24;
	private static final int BAR_WIDTH = 68;
	private static final int BAR_HEIGHT = 10;
	private static final int BAR_CELL_WIDTH = 2;
	private static final int BAR_CELL_COUNT = BAR_WIDTH / BAR_CELL_WIDTH;
	private static final int MISSILE_SLOTS = 9;
	private static final int MISSILE_START_X = 3;
	private static final int MISSILE_Y = 14;
	private static final int MISSILE_ICON_WIDTH = 5;
	private static final int MISSILE_ICON_HEIGHT = 5;
	private static final int MISSILE_STRIDE = 7;

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.options.hudHidden
				|| !HelmetClientState.isVisorOccluded(client.player)) {
			return;
		}
		ItemStack backpack = BackpackPlatform.stack(client.player);
		if (!BackpackUpgradeData.canUseJumpThruster(backpack)) {
			return;
		}
		int x = CombatBackpackHud.panelX(context.getScaledWindowWidth());
		int y = CombatBackpackHud.panelY(context.getScaledWindowHeight());

		// 1. Frame + gold diamond thruster emblem
		context.drawTexture(TEXTURE, x, y, 0.0F, 0.0F,
				PANEL_WIDTH, PANEL_HEIGHT, PANEL_WIDTH, TEXTURE_HEIGHT);

		int playerId = client.player.getId();

		// 2. Upper missile indicator row (4 / 6 / 9 pixel clusters by unlocked Strider tier)
		if (BackpackUpgradeData.canUseMissileBox(backpack)) {
			int maxSlots = Math.max(0, Math.min(MISSILE_SLOTS,
					com.tk.gun.item.ArmorUpgradeData
							.striderMissileCapacity(backpack)));
			int ready = Math.max(0, Math.min(maxSlots,
					CombatBackpackClientState.charges(playerId)));
			boolean hasRockets = BackpackAmmoData.stored(client.player)
					.isOf(Items.FIREWORK_ROCKET);
			int locked = CombatBackpackClientState.missilePhase(playerId)
					== CombatBackpackStatusPayload.MISSILE_AIM
					? Math.min(ready, CombatBackpackClientState.missileLockedCount(playerId))
					: 0;
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			try {
				for (int i = 0; i < maxSlots; i++) {
					int mx = MISSILE_START_X + i * MISSILE_STRIDE;
					if (i < ready) {
						if (!hasRockets) {
							RenderSystem.setShaderColor(0.85F, 0.35F, 0.35F, 0.40F);
						} else if (i >= ready - locked) {
							RenderSystem.setShaderColor(1.0F, 0.72F, 0.42F, 1.0F);
						} else {
							RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
						}
					} else {
						RenderSystem.setShaderColor(0.45F, 0.48F, 0.52F, 0.22F);
					}
					context.drawTexture(TEXTURE, x + mx, y + MISSILE_Y,
							mx, FILL_STRIP_V + MISSILE_Y,
							MISSILE_ICON_WIDTH, MISSILE_ICON_HEIGHT,
							PANEL_WIDTH, TEXTURE_HEIGHT);
				}
			} finally {
				RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			}
		}

		// 3. Empty-tank locked pulsing red flash strictly inside the slimmer V-notched bar mask
		if (CombatBackpackClientState.jumpEnergyLocked(playerId)) {
			float cycle = (Util.getMeasuringTimeMs() % 1000L) / 1000.0F;
			float pulse = 0.5F - 0.5F * (float) Math.cos(cycle * Math.PI * 2.0D);
			float alpha = (32.0F + pulse * 176.0F) / 255.0F;
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.setShaderColor(1.0F, 0.125F, 0.125F, alpha);
			try {
				context.drawTexture(TEXTURE, x + BAR_X, y + BAR_Y,
						BAR_X, MASK_STRIP_V + BAR_Y,
						BAR_WIDTH, BAR_HEIGHT, PANEL_WIDTH, TEXTURE_HEIGHT);
			} finally {
				RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			}
		}

		// 4. Horizontal striped energy fill (left-to-right, 34 cells × 2 px = 68 px, slimmer 10 px height)
		int energyPixels = Math.max(0, Math.min(
				TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS,
				CombatBackpackClientState.jumpEnergyPixels(playerId)));
		int filledCells = Math.round(BAR_CELL_COUNT
				* (energyPixels / (float) TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS));
		if (energyPixels > 0 && filledCells == 0) {
			filledCells = 1;
		}
		int fillWidth = Math.min(BAR_WIDTH, filledCells * BAR_CELL_WIDTH);
		if (fillWidth <= 0) {
			return;
		}
		context.drawTexture(TEXTURE, x + BAR_X, y + BAR_Y,
				BAR_X, FILL_STRIP_V + BAR_Y,
				fillWidth, BAR_HEIGHT, PANEL_WIDTH, TEXTURE_HEIGHT);
	}

	private JumpEnergyHud() {
	}
}
