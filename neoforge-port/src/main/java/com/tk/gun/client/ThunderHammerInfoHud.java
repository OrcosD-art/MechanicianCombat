package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

/**
 * GH-EX charge/cooldown panel. It deliberately shares the firearm panel's
 * position, size, expansion timing and tail-frame behaviour.
 */
public final class ThunderHammerInfoHud {
	private static final Identifier[] EXPAND_FRAMES = {
			TkGun.id("textures/gui/hammer_info/expand_0.png"),
			TkGun.id("textures/gui/hammer_info/expand_1.png"),
			TkGun.id("textures/gui/hammer_info/expand_2.png"),
			TkGun.id("textures/gui/hammer_info/expand_3.png")
	};
	private static final int SIZE = 96;
	private static final int TICKS_PER_FRAME = 2;
	private static final int EXPAND_TICKS =
			EXPAND_FRAMES.length * TICKS_PER_FRAME;
	private static final int TEXT_X = 30;
	private static final int TEXT_TOP = 70;
	private static final int TEXT_WIDTH = 61;

	private static int expandElapsed = EXPAND_TICKS;
	private static Item trackedItem;
	private static int trackedSlot = -1;
	private static boolean wasHolding;

	private ThunderHammerInfoHud() {
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null || client.world == null
				|| (client.currentScreen != null
					&& !HudLayoutEditor.isActive(client.currentScreen))
				|| !TkGun.isThunderHammer(client.player)) {
			reset();
			return;
		}
		ItemStack held = client.player.getMainHandStack();
		int slot = client.player.getInventory().selectedSlot;
		if (!wasHolding || held.getItem() != trackedItem
				|| slot != trackedSlot) {
			trackedItem = held.getItem();
			trackedSlot = slot;
			expandElapsed = 0;
		}
		wasHolding = true;
		expandElapsed = Math.min(EXPAND_TICKS, expandElapsed + 1);
	}

	public static void render(DrawContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!wasHolding || client.player == null || client.world == null
				|| client.options.hudHidden
				|| (client.currentScreen != null
					&& !HudLayoutEditor.isActive(client.currentScreen))
				|| !TkGun.isThunderHammer(client.player)
				|| !HelmetClientState.isVisorOccluded(client.player)) {
			return;
		}
		int frame = Math.min(EXPAND_FRAMES.length - 1,
				expandElapsed / TICKS_PER_FRAME);
		int x = AmmoInfoHud.panelX(context);
		int y = AmmoInfoHud.panelY(context);
		context.drawTexture(EXPAND_FRAMES[frame], x, y,
				0.0F, 0.0F, SIZE, SIZE, SIZE, SIZE);
		if (expandElapsed >= EXPAND_TICKS) {
			drawStatus(context, x, y);
		}
	}

	private static void drawStatus(DrawContext context, int x, int y) {
		MinecraftClient client = MinecraftClient.getInstance();
		int playerId = client.player.getId();
		GunClientState.Entry entry = GunClientState.get(playerId);
		int charge = 0;
		if (entry != null) {
			if (entry.thunderHammerExHolding) {
				charge = TkGun.thunderHammerExStage(entry.elapsed);
			} else if (entry.thunderHammerExAttack
					|| entry.thunderHammerExReturning) {
				charge = entry.thunderHammerExStage
						== TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM
						? 0 : entry.thunderHammerExStage;
			}
		}
		ItemStack held = client.player.getMainHandStack();
		var cooldowns = client.player.getItemCooldownManager();
		boolean cooling = cooldowns.isCoolingDown(held.getItem());
		float progress = cooling
				? cooldowns.getCooldownProgress(held.getItem(), 0.0F)
				: 0.0F;
		int cooldownSeconds = progress <= 0.0F ? 0 : Math.max(1,
				(int) Math.ceil(progress
						* (TkGun.THUNDER_HAMMER_EX_STAGE1_COOLDOWN_TICKS
								/ 20.0D)));
		String chargeLine = "蓄力 " + charge + "/4";
		String cooldownLine = cooling
				? "冷却 " + cooldownSeconds + "秒" : "冷却 就绪";
		int left = x + TEXT_X;
		context.enableScissor(left, y + TEXT_TOP, x + 93, y + 90);
		try {
			context.drawText(client.textRenderer,
					client.textRenderer.trimToWidth(chargeLine, TEXT_WIDTH),
					left, y + TEXT_TOP + 1, 0xFFE9E6E3, false);
			context.drawText(client.textRenderer,
					client.textRenderer.trimToWidth(cooldownLine, TEXT_WIDTH),
					left, y + TEXT_TOP + 10, 0xFFA7ADB3, false);
		} finally {
			context.disableScissor();
		}
	}

	private static void reset() {
		expandElapsed = EXPAND_TICKS;
		trackedItem = null;
		trackedSlot = -1;
		wasHolding = false;
	}
}
