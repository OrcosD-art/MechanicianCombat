package com.tk.gun.client;

import com.tk.gun.item.ArmorUpgradeData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Shield charges and guardian totem indicators for both fallback and banner HUDs. */
public final class ArmorAbilityIconHud {
	private static final Identifier TEXTURE =
			Identifier.of("mechaniciancombat", "textures/gui/gui_chest.png");
	private static final Identifier SHIELD_FLASH = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/shield_white.png");
	private static final Identifier TOTEM_FLASH = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/totem_white.png");
	private static final Identifier WAR_BANNER_SHIELD_TEXTURE = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/war_banner_shield.png");
	private static final Identifier WAR_BANNER_TOTEM_TEXTURE = Identifier.of(
			"mechaniciancombat", "textures/gui/hud/war_banner_totem.png");
	private static final Sprite LEGACY_SHIELD =
			new Sprite(TEXTURE, 1, 1, 9, 9, 32, 32);
	private static final Sprite LEGACY_TOTEM =
			new Sprite(TEXTURE, 16, 1, 7, 7, 32, 32);
	private static final Sprite SHIELD_FLASH_SPRITE =
			new Sprite(SHIELD_FLASH, 0, 0, 9, 9, 9, 9);
	private static final Sprite TOTEM_FLASH_SPRITE =
			new Sprite(TOTEM_FLASH, 0, 0, 7, 7, 7, 7);
	private static final Sprite WAR_BANNER_SHIELD =
			new Sprite(WAR_BANNER_SHIELD_TEXTURE, 0, 0, 9, 9, 9, 9);
	private static final Sprite WAR_BANNER_TOTEM =
			new Sprite(WAR_BANNER_TOTEM_TEXTURE, 0, 0, 7, 7, 7, 7);
	private static final int SHIELD_SIZE = 9;
	private static final int INTEGRATED_SHIELD_X = 188;
	private static final int INTEGRATED_SHIELD_Y = 327;
	private static final int INTEGRATED_SHIELD_STEP = 10;
	private static final int INTEGRATED_TOTEM_X = 239;
	private static final int INTEGRATED_TOTEM_Y = 320;
	private static final int BATTLE_BANNER_SHIELD_X = 3;
	private static final int BATTLE_BANNER_SHIELD_Y = 15;
	private static final int BATTLE_BANNER_SHIELD_STEP = 10;
	private static final int BATTLE_BANNER_TOTEM_X = 4;
	private static final int BATTLE_BANNER_TOTEM_Y = 26;
	private static final int EFFECT_TICKS = 12;

	private record Sprite(Identifier texture, int u, int v, int width,
			int height, int sheetWidth, int sheetHeight) {
	}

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

	/** Drawn after the integrated armor HUD's heart layers when no banner panel owns it. */
	public static void renderIntegrated(DrawContext context) {
		if (CombatBackpackHud.isBattleBannerPanelVisible(
				MinecraftClient.getInstance().player)) {
			return;
		}
		drawIcons(context, INTEGRATED_SHIELD_X, INTEGRATED_SHIELD_Y,
				INTEGRATED_SHIELD_STEP, INTEGRATED_TOTEM_X,
				INTEGRATED_TOTEM_Y);
	}

	/** Draws the relocated shoulder shields and guardian totem inside the banner panel. */
	public static void renderBattleBannerIcons(DrawContext context, int panelX,
			int panelY) {
		drawShieldIcons(context, WAR_BANNER_SHIELD,
				panelX + BATTLE_BANNER_SHIELD_X,
				panelY + BATTLE_BANNER_SHIELD_Y,
				BATTLE_BANNER_SHIELD_STEP);
		drawTotem(context, WAR_BANNER_TOTEM,
				TOTEM_FLASH_SPRITE,
				panelX + BATTLE_BANNER_TOTEM_X,
				panelY + BATTLE_BANNER_TOTEM_Y);
	}

	private static void drawIcons(DrawContext context, int shieldX,
			int shieldY, int shieldStep, int totemX, int totemY) {
		drawShieldIcons(context, LEGACY_SHIELD, shieldX, shieldY, shieldStep);
		drawTotem(context, LEGACY_TOTEM, TOTEM_FLASH_SPRITE, totemX, totemY);
	}

	private static void drawShieldIcons(DrawContext context, Sprite shield,
			int shieldX, int shieldY, int shieldStep) {
		if (!ArmorAbilityClientState.shieldInstalled()) {
			return;
		}
		int charges = Math.max(0, Math.min(
				ArmorUpgradeData.MAX_SHIELD_CHARGES,
				ArmorAbilityClientState.shieldCharges()));
		int effectTicks = ArmorAbilityClientState.shieldEffectTicks();
		int effectCharges = Math.min(ArmorUpgradeData.MAX_SHIELD_CHARGES,
				ArmorAbilityClientState.shieldEffectCharges());
		for (int index = 0; index < Math.max(charges, effectCharges); index++) {
			int x = shieldX + index * shieldStep + shakeX(effectTicks, index);
			int y = shieldY + shakeY(effectTicks, index);
			if (index < charges) {
				drawSprite(context, shield, x, y);
			}
			if (index < effectCharges && flashVisible(effectTicks)) {
				drawSprite(context, SHIELD_FLASH_SPRITE, x, y);
			}
		}
	}

	private static void drawTotem(DrawContext context, Sprite totem,
			Sprite flash, int totemX, int totemY) {
		boolean totemInstalled = ArmorAbilityClientState.totemInstalled();
		boolean totemReady = totemInstalled
				&& ArmorAbilityClientState.totemCooldownTicks() <= 0;
		int totemEffectTicks = ArmorAbilityClientState.totemEffectTicks();
		int x = totemX + shakeX(totemEffectTicks, 0);
		int y = totemY + shakeY(totemEffectTicks, 0);
		if (totemReady) {
			drawSprite(context, totem, x, y);
		}
		if (totemInstalled && flashVisible(totemEffectTicks)) {
			drawSprite(context, flash, x, y);
		}
	}

	private static void drawSprite(DrawContext context, Sprite sprite,
			int x, int y) {
		context.drawTexture(sprite.texture(), x, y, sprite.u(), sprite.v(),
				sprite.width(), sprite.height(), sprite.sheetWidth(),
				sprite.sheetHeight());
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
