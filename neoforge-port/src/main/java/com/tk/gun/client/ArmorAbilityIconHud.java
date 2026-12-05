package com.tk.gun.client;

import com.tk.gun.item.ArmorUpgradeData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Shield charges over armor and the ready totem over the first heart. */
public final class ArmorAbilityIconHud {
	private static final Identifier TEXTURE =
			Identifier.of("mechaniciancombat", "textures/gui/gui_chest.png");
	private static final Identifier SHIELD_FLASH = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/shield_white.png");
	private static final Identifier TOTEM_FLASH = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/totem_white.png");
	private static final int SHIELD_U = 1;
	private static final int SHIELD_V = 1;
	private static final int SHIELD_SIZE = 9;
	private static final int TOTEM_U = 16;
	private static final int TOTEM_V = 1;
	private static final int TOTEM_SIZE = 7;
	private static final int INTEGRATED_SHIELD_X = 218;
	private static final int INTEGRATED_SHIELD_Y = 327;
	private static final int INTEGRATED_SHIELD_STEP = 10;
	private static final int INTEGRATED_TOTEM_X = 239;
	private static final int INTEGRATED_TOTEM_Y = 320;
	private static final int EFFECT_TICKS = 12;

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.options.hudHidden
				|| ArmorIntegratedHud.shouldReplaceVanillaHud()) {
			return;
		}
		int left = context.getScaledWindowWidth() / 2 - 91;
		int healthY = context.getScaledWindowHeight() - 39;
		int armorY = healthY - 10;
		drawIcons(context, left, armorY, SHIELD_SIZE, left + 1, healthY + 1);
	}

	/** Drawn after the integrated armor HUD's heart layers. */
	public static void renderIntegrated(DrawContext context) {
		drawIcons(context, INTEGRATED_SHIELD_X, INTEGRATED_SHIELD_Y,
				INTEGRATED_SHIELD_STEP, INTEGRATED_TOTEM_X,
				INTEGRATED_TOTEM_Y);
	}

	private static void drawIcons(DrawContext context, int shieldX,
			int shieldY, int shieldStep, int totemX, int totemY) {
		if (ArmorAbilityClientState.shieldInstalled()) {
			int charges = Math.max(0, Math.min(
					ArmorUpgradeData.MAX_SHIELD_CHARGES,
					ArmorAbilityClientState.shieldCharges()));
			int effectTicks = ArmorAbilityClientState.shieldEffectTicks();
			int effectCharges = Math.min(ArmorUpgradeData.MAX_SHIELD_CHARGES,
					ArmorAbilityClientState.shieldEffectCharges());
			for (int index = 0; index < Math.max(charges, effectCharges);
					index++) {
				int x = shieldX + index * shieldStep
						+ shakeX(effectTicks, index);
				int y = shieldY + shakeY(effectTicks, index);
				if (index < charges) {
					context.drawTexture(TEXTURE,
							x, y, SHIELD_U, SHIELD_V,
							SHIELD_SIZE, SHIELD_SIZE, 32, 32);
				}
				if (index < effectCharges && flashVisible(effectTicks)) {
					context.drawTexture(SHIELD_FLASH,
							x, y, 0.0F, 0.0F,
							SHIELD_SIZE, SHIELD_SIZE, SHIELD_SIZE,
							SHIELD_SIZE);
				}
			}
		}

		boolean totemInstalled = ArmorAbilityClientState.totemInstalled();
		boolean totemReady = totemInstalled
				&& ArmorAbilityClientState.totemCooldownTicks() <= 0;
		int totemEffectTicks = ArmorAbilityClientState.totemEffectTicks();
		if (totemReady) {
			context.drawTexture(TEXTURE,
					totemX + shakeX(totemEffectTicks, 0),
					totemY + shakeY(totemEffectTicks, 0),
					TOTEM_U, TOTEM_V,
					TOTEM_SIZE, TOTEM_SIZE, 32, 32);
		}
		if (totemInstalled && flashVisible(totemEffectTicks)) {
			context.drawTexture(TOTEM_FLASH,
					totemX + shakeX(totemEffectTicks, 0),
					totemY + shakeY(totemEffectTicks, 0),
					0.0F, 0.0F,
					TOTEM_SIZE, TOTEM_SIZE, TOTEM_SIZE, TOTEM_SIZE);
		}
	}

	private static boolean flashVisible(int ticks) {
		return ticks > 0 && ((EFFECT_TICKS - ticks) / 2) % 2 == 0;
	}

	private static int shakeX(int ticks, int index) {
		if (ticks <= 0) {
			return 0;
		}
		return switch ((EFFECT_TICKS - ticks + index) & 3) {
			case 0 -> -1;
			case 2 -> 1;
			default -> 0;
		};
	}

	private static int shakeY(int ticks, int index) {
		if (ticks <= 0) {
			return 0;
		}
		return switch ((EFFECT_TICKS - ticks + index + 1) & 3) {
			case 0 -> -1;
			case 2 -> 1;
			default -> 0;
		};
	}

	private ArmorAbilityIconHud() {
	}
}
