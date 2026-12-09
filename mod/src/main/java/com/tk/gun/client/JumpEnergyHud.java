package com.tk.gun.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.CombatBackpackItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/**
 * Authored thruster energy gauge migrated to {@code 推进器gui.ase}
 * ({@code textures/gui/hud/thruster_energy_hud.png}, 105x123 = 3 stacked 105x41 strips).
 *
 * <ul>
 *   <li>Strip 0 (y=0..40): metallic housing + gold diamond thruster emblem.</li>
 *   <li>Strip 1 (y=41..81): coral-striped energy fill (x=4..71, 68x18 px, V-notched around diamond).</li>
 *   <li>Strip 2 (y=82..122): pure-white bar silhouette for pixel-exact empty red flashing.</li>
 * </ul>
 *
 * <p>Displays only the energy gauge with zero text labels, positioned at the
 * backpack HUD panel slot and preserving the empty-tank red flash.</p>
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
	private static final int BAR_Y = 16;
	private static final int BAR_WIDTH = 68;
	private static final int BAR_HEIGHT = 18;

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.options.hudHidden
				|| !HelmetClientState.isVisorOccluded(client.player)
				|| !BackpackUpgradeData.canUseJumpThruster(
						CombatBackpackItem.equippedStack(client.player))) {
			return;
		}
		int x = CombatBackpackHud.panelX(context.getScaledWindowWidth());
		int y = CombatBackpackHud.panelY(context.getScaledWindowHeight());

		// 1. Frame + gold diamond thruster emblem
		context.drawTexture(TEXTURE, x, y, 0.0F, 0.0F,
				PANEL_WIDTH, PANEL_HEIGHT, PANEL_WIDTH, TEXTURE_HEIGHT);

		int playerId = client.player.getId();
		// 2. Empty-tank locked pulsing red flash strictly inside the V-notched bar mask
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

		// 3. Horizontal striped energy fill (left-to-right, 0..68 px)
		int energyPixels = Math.max(0, Math.min(
				TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS,
				CombatBackpackClientState.jumpEnergyPixels(playerId)));
		int fillWidth = Math.round(BAR_WIDTH
				* (energyPixels / (float) TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS));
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
