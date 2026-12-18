package com.tk.gun.client;

import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.BackpackLauncherRules;
import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.net.CombatBackpackStatusPayload;
import com.tk.gun.TkGunServer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

/** Backpack charge and phase readout opposite the gun information panel. */
public final class CombatBackpackHud {
	private static final Identifier SLOT_TEXTURE =
			Identifier.of("mechaniciancombat",
					"textures/gui/hud/backpack_info_slot.png");
	private static final Identifier BATTLE_BANNER_TEXTURE =
			Identifier.of("mechaniciancombat",
					"textures/gui/hud/war_banner_info.png");
	private static final int SLOT_WIDTH = 105;
	private static final int SLOT_HEIGHT = 41;
	private static final int BATTLE_BANNER_TEXTURE_SIZE = 112;
	/** The authored panel starts 71 px below the top of the 112 px texture. */
	private static final int BATTLE_BANNER_TEXTURE_Y = -71;
	private static final int BATTLE_BANNER_ICON_X = 72;
	private static final int BATTLE_BANNER_ICON_Y = 88;
	/** Gold diamond authored in the lower-right of the 112 px panel. */
	private static final int BATTLE_BANNER_DIAMOND_X = 80;
	private static final int BATTLE_BANNER_DIAMOND_Y = 96;
	private static final int BATTLE_BANNER_DIAMOND_HALF_WIDTH = 15;
	private static final int BATTLE_BANNER_DIAMOND_HALF_HEIGHT = 15;
	private static final int RIGHT_MARGIN = 39;
	private static final int BOTTOM_MARGIN = 8;
	private static final int TEXT_X = 2;
	private static final int TEXT_Y = 14;
	private static final int TEXT_WIDTH = 72;
	private static final int PRIMARY_COLOUR = 0xFFE9E6E3;
	private static final int SECONDARY_COLOUR = 0xFFA7ADB3;

	private record TextLines(String primary, String secondary) {
	}

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| client.options.hudHidden
				|| !HelmetClientState.isVisorOccluded(client.player)) {
			return;
		}

		int id = client.player.getId();
		BackpackUpgradeData.LauncherType launcherType =
				BackpackUpgradeData.launcherType(
						BackpackPlatform.stack(client.player));
		boolean backpackVisible = BackpackUpgradeData.canUseLauncher(
				BackpackPlatform.stack(client.player));
		if (backpackVisible) {
			renderBackpack(context, client, id, launcherType);
		}
	}

	/**
	 * True when this HUD is rendering the battle-banner panel and therefore owns
	 * the shoulder-shield and guardian-totem indicators.
	 */
	public static boolean isBattleBannerPanelVisible(ClientPlayerEntity player) {
		if (player == null) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.options.hudHidden
				|| !HelmetClientState.isVisorOccluded(player)) {
			return false;
		}
		ItemStack backpack = BackpackPlatform.stack(player);
		return BackpackUpgradeData.canUseLauncher(backpack)
				&& BackpackUpgradeData.launcherType(backpack)
						== BackpackUpgradeData.LauncherType.BATTLE_BANNER;
	}

	private static void renderBackpack(DrawContext context, MinecraftClient client,
			int id, BackpackUpgradeData.LauncherType launcherType) {
		int phase = CombatBackpackClientState.statusPhase(id);
		int missilePhase = CombatBackpackClientState.missilePhase(id);
		int charges = CombatBackpackClientState.charges(id);
		int remaining = CombatBackpackClientState.remainingTicks(id);
		if (launcherType == BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
			// Thruster HUD is rendered exclusively by JumpEnergyHud (推进器gui.ase)
			// as a pure energy gauge with no text readout.
			return;
		}
		if (launcherType == BackpackUpgradeData.LauncherType.SUMMON_ANTENNA) {
			renderSummonAntenna(context, client, phase, remaining);
			return;
		}
		if (launcherType == BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
			renderBattleBanner(context, client);
			return;
		}
		ItemStack backpack = BackpackPlatform.stack(client.player);
		if (launcherType == BackpackUpgradeData.LauncherType.AUTO
				&& !com.tk.gun.item.ArmorUpgradeData.hasGunnerLauncher(backpack)) {
			boolean locked = CombatBackpackClientState.targetEntityId(id) >= 0;
			String radarState = phase == CombatBackpackStatusPayload.PHASE_AUTO_ACTIVE
					? (locked ? "雷达：已锁定" : "雷达：扫描中")
					: (locked ? "雷达：标记中" : "雷达：待命");
			int range = (int) com.tk.gun.item.ArmorUpgradeData
					.gunnerRadarRange(client.player);
			renderSlot(context, new TextLines(radarState, "探测 " + range + "格"));
			return;
		}
		int maxCharges = launcherType == BackpackUpgradeData.LauncherType.AUTO
				? com.tk.gun.item.ArmorUpgradeData.gunnerMaxCharges(backpack) : 3;
		String stateText = switch (phase) {
			case CombatBackpackStatusPayload.PHASE_COOLDOWN ->
					"炮台：冷却" + Math.max(1, (remaining + 19) / 20) + "秒";
			case CombatBackpackStatusPayload.PHASE_MARKED ->
					"炮台：探针锁定";
			case CombatBackpackStatusPayload.PHASE_AUTO_ACTIVE ->
					"炮台：自动射击";
			case CombatBackpackStatusPayload.PHASE_AUTO_PAUSED ->
					"炮台：待命";
			default -> "炮台：预备";
		};
		renderSlot(context, new TextLines(stateText,
				"充能 " + charges + "/" + maxCharges));
	}

	private static void renderBattleBanner(DrawContext context,
			MinecraftClient client) {
		int x = panelX(context.getScaledWindowWidth());
		int y = panelY(context.getScaledWindowHeight());
		int textureY = y + BATTLE_BANNER_TEXTURE_Y;
		context.drawTexture(BATTLE_BANNER_TEXTURE, x, textureY,
				0.0F, 0.0F, BATTLE_BANNER_TEXTURE_SIZE,
				BATTLE_BANNER_TEXTURE_SIZE,
				BATTLE_BANNER_TEXTURE_SIZE,
				BATTLE_BANNER_TEXTURE_SIZE);
		ArmorAbilityIconHud.renderBattleBannerIcons(context, x, y);
		ItemStack icon = BackpackLauncherRules.createBattleBannerIcon();
		int iconX = x + BATTLE_BANNER_ICON_X;
		int iconY = textureY + BATTLE_BANNER_ICON_Y;
		context.drawItem(icon, iconX, iconY);
		renderBattleBannerCooldown(context, client, x, textureY);
	}

	private static void renderBattleBannerCooldown(DrawContext context,
			MinecraftClient client, int panelX, int textureY) {
		float progress = client.player.getItemCooldownManager()
				.getCooldownProgress(TkGunServer.WAR_BANNER, 0.0F);
		if (progress <= 0.0F) {
			return;
		}
		int rowCount = BATTLE_BANNER_DIAMOND_HALF_HEIGHT * 2 + 1;
		int filledRows = Math.max(1,
				Math.min(rowCount, (int) Math.ceil(rowCount * progress)));
		int firstRow = rowCount - filledRows;
		for (int row = firstRow; row < rowCount; row++) {
			int offset = row - BATTLE_BANNER_DIAMOND_HALF_HEIGHT;
			double taper = Math.abs(offset)
					/ (double) BATTLE_BANNER_DIAMOND_HALF_HEIGHT;
			int halfWidth = Math.max(1,
					(int) Math.round(
							BATTLE_BANNER_DIAMOND_HALF_WIDTH
									* (1.0D - taper)));
			int left = panelX + BATTLE_BANNER_DIAMOND_X - halfWidth;
			int right = panelX + BATTLE_BANNER_DIAMOND_X
					+ halfWidth + 1;
			int y = textureY + BATTLE_BANNER_DIAMOND_Y
					- BATTLE_BANNER_DIAMOND_HALF_HEIGHT + row;
			context.fill(left, y, right, y + 1, 0x7FFFFFFF);
		}
	}

	private static void renderSummonAntenna(DrawContext context,
			MinecraftClient client, int phase, int remaining) {
		String selected = HeraldWheelClientState.selectedSummonId(client);
		if (selected == null || selected.isEmpty()) {
			String primary = net.minecraft.text.Text.translatable(
					"hud.mechaniciancombat.summon_antenna.dormant").getString();
			String secondary = net.minecraft.text.Text.translatable(
					"hud.mechaniciancombat.herald_wheel.no_summon").getString();
			renderSlot(context, new TextLines(primary, secondary));
			return;
		}
		String name = HeraldWheelHud.summonDisplayName(selected).getString();
		int summonCd = HeraldWheelClientState.cooldownTicksFor(selected);
		String stateText;
		if (phase == CombatBackpackStatusPayload.PHASE_SUMMON_CAST) {
			stateText = name + "：" + net.minecraft.text.Text.translatable(
					"hud.mechaniciancombat.summon_antenna.cast").getString();
		} else if (summonCd > 0) {
			stateText = name + "：" + Math.max(1, (summonCd + 19) / 20) + "秒";
		} else if (phase == CombatBackpackStatusPayload.PHASE_COOLDOWN) {
			stateText = name + "：" + Math.max(1, (remaining + 19) / 20) + "秒";
		} else if (phase == CombatBackpackStatusPayload.PHASE_SUMMON_MARKED) {
			stateText = name + "：已锁定";
		} else if (phase == CombatBackpackStatusPayload.PHASE_SUMMON_READY
				|| phase == CombatBackpackStatusPayload.PHASE_SUMMON_ARMED) {
			stateText = name + "：待命";
		} else {
			stateText = name + "：就绪";
		}
		String hintText = net.minecraft.text.Text.translatable(
				"hud.mechaniciancombat.herald.controls_hint").getString();
		renderSlot(context, new TextLines(stateText, hintText));
	}

	private static void renderSlot(DrawContext context, TextLines lines) {
		MinecraftClient client = MinecraftClient.getInstance();
		int x = panelX(context.getScaledWindowWidth());
		int y = panelY(context.getScaledWindowHeight());
		context.drawTexture(SLOT_TEXTURE, x, y, 0.0F, 0.0F,
				SLOT_WIDTH, SLOT_HEIGHT, SLOT_WIDTH, SLOT_HEIGHT);
		drawText(context, x, y, lines);
	}

	private static void drawText(DrawContext context, int x, int y,
			TextLines lines) {
		MinecraftClient client = MinecraftClient.getInstance();
		int textX = x + TEXT_X;
		int textY = y + TEXT_Y;
		context.drawText(client.textRenderer,
				client.textRenderer.trimToWidth(lines.primary(), TEXT_WIDTH),
				textX, textY, PRIMARY_COLOUR, false);
		context.drawText(client.textRenderer,
				client.textRenderer.trimToWidth(lines.secondary(), TEXT_WIDTH),
				textX, textY + 10, SECONDARY_COLOUR, false);
	}

	static int panelX(int windowWidth) {
		int base = defaultPanelX(windowWidth);
		return clamp(base + HudLayoutEditor.backpackOffsetX(),
				0, Math.max(0, windowWidth - SLOT_WIDTH));
	}

	static int defaultPanelX(int windowWidth) {
		return Math.max(0, windowWidth - RIGHT_MARGIN - SLOT_WIDTH);
	}

	static int panelY(int windowHeight) {
		int base = defaultPanelY(windowHeight);
		return clamp(base + HudLayoutEditor.backpackOffsetY(),
				0, Math.max(0, windowHeight - SLOT_HEIGHT));
	}

	static int defaultPanelY(int windowHeight) {
		return Math.max(0, windowHeight - BOTTOM_MARGIN - SLOT_HEIGHT);
	}

	static int panelWidth() {
		return SLOT_WIDTH;
	}

	static int panelHeight() {
		return SLOT_HEIGHT;
	}

	private static int clamp(int value, int minimum, int maximum) {
		return Math.max(minimum, Math.min(maximum, value));
	}

	private CombatBackpackHud() {
	}
}
