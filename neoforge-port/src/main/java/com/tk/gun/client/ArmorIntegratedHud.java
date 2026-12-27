package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.BackpackAmmoData;
import com.tk.gun.item.BackpackLauncherRules;
import com.tk.gun.item.MechanicianUndersuitItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.GameMode;
import net.minecraft.client.world.ClientWorld;

import java.util.Random;

/**
 * HUD used while the complete Mechanician suit is worn and the helmet has
 * finished closing. One art pixel maps to one logical Minecraft GUI pixel, so
 * the authored 182-pixel hotbar matches the vanilla hotbar at every GUI scale.
 */
public final class ArmorIntegratedHud {
	private static final Identifier TEXTURE = TkGun.id(
			"textures/gui/hud/armor_integrated_hud.png");
	private static final Identifier CREATIVE_TEXTURE = TkGun.id(
			"textures/gui/hud/armor_integrated_hud_creative.png");
	private static final Identifier HOTBAR_SELECTION = Identifier.ofVanilla(
			"hud/hotbar_selection");
	private static final Identifier FOOD_WHITE_FULL = TkGun.id(
			"textures/gui/hud/food_white_food_full.png");
	private static final Identifier FOOD_WHITE_HALF = TkGun.id(
			"textures/gui/hud/food_white_food_half.png");

	private static final int DESIGN_WIDTH = 640;
	private static final int DESIGN_HEIGHT = 360;
	private static final int[] HEART_ROW_X = {253, 248};
	private static final int[] HEART_ROW_Y = {319, 327};
	private static final int[] HEART_ROW_WIDTH = {9, 9};
	private static final int[] HEART_ROW_HEIGHT = {9, 9};
	private static final int[] FOOD_ROW_X = {338, 346};
	private static final int[] FOOD_ROW_Y = {319, 327};
	private static final int[] FOOD_ROW_WIDTH = {9, 9};
	private static final int[] FOOD_ROW_HEIGHT = {9, 9};
	private static final int OFFHAND_SLOT_X = 208;
	private static final int OFFHAND_SLOT_Y = 337;
	private static final int BACKPACK_SLOT_X = 410;
	private static final int BACKPACK_SLOT_Y = 337;
	private static ClientWorld healthAnimationWorld;
	private static int healthAnimationPlayerId = -1;
	private static int lastHealthValue;
	private static int renderedHealthValue;
	private static long lastHealthCheckTime;
	private static long heartJumpEndTick;
	private static ClientWorld foodAnimationWorld;
	private static int foodAnimationPlayerId = -1;
	private static int lastFoodLevel = -1;
	private static int foodEffectTicks;
	private static int foodEffectUnits;
	private static long lastFoodAnimationTick = -1L;
	private static final int FOOD_EFFECT_TICKS = 12;

	private ArmorIntegratedHud() {
	}

	/** Also used by the InGameHud mixin to suppress the overlapping vanilla HUD. */
	public static boolean shouldReplaceVanillaHud() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| client.interactionManager == null
				|| client.options.hudHidden || client.currentScreen != null
				|| !MechanicianUndersuitItem.isWearingOuterSet(client.player)) {
			return false;
		}
		GameMode mode = client.interactionManager.getCurrentGameMode();
		if (mode != GameMode.SURVIVAL && mode != GameMode.CREATIVE) {
			return false;
		}
		ItemStack chest = client.player.getEquippedStack(EquipmentSlot.CHEST);
		return integratedHudActive(chest, client.world.getTime());
	}

	/**
	 * The mixin runs before the Fabric HUD callback, so it deliberately avoids
	 * screen and transition-completion checks that can differ within one frame.
	 */
	public static boolean shouldSuppressVanillaHud() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.interactionManager == null
				|| !MechanicianUndersuitItem.isWearingOuterSet(client.player)) {
			return false;
		}
		GameMode mode = client.interactionManager.getCurrentGameMode();
		if (mode != GameMode.SURVIVAL && mode != GameMode.CREATIVE) {
			return false;
		}
		return client.world != null && integratedHudActive(
				client.player.getEquippedStack(EquipmentSlot.CHEST),
				client.world.getTime());
	}

	private static boolean integratedHudActive(ItemStack chest, long now) {
		if (!ArmorUpgradeData.isChestplate(chest)) {
			return false;
		}
		boolean expanded = ArmorUpgradeData.helmetExpanded(chest);
		long startedAt = ArmorUpgradeData.helmetTransitionStarted(chest);
		int duration = ArmorUpgradeData.helmetTransitionDuration(chest);
		if (duration > 0 && startedAt > 0L) {
			MinecraftClient client = MinecraftClient.getInstance();
			float tickDelta = client != null
					? client.getRenderTickCounter().getTickDelta(false) : 0.0F;
			float elapsed = (now + tickDelta) - startedAt;
			if (elapsed < duration) {
				float progress = Math.max(0.0F, elapsed / duration);
				// Swap HUD strictly at the 100%-opaque frame (frame 11) in both
				// forward (closing) and reverse (opening) playback.
				return expanded
						? progress >= HelmetScreenCoverAnimation.CLOSE_HUD_SWITCH_PROGRESS
						: progress < HelmetScreenCoverAnimation.OPEN_HUD_SWITCH_PROGRESS;
			}
		}
		return expanded;
	}

	public static void render(DrawContext context) {
		if (!shouldReplaceVanillaHud()) {
			resetHudAnimations();
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;
		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();
		boolean survival = client.interactionManager.getCurrentGameMode()
				== GameMode.SURVIVAL;
		int offsetX = width / 2 - DESIGN_WIDTH / 2;
		int offsetY = height - DESIGN_HEIGHT;

		context.getMatrices().push();
		try {
			context.getMatrices().translate(offsetX, offsetY, 0.0F);
			MobilityStatusHud.renderIntegrated(context, player);
			context.drawTexture(survival ? TEXTURE : CREATIVE_TEXTURE,
					0, 0, 0.0F, 0.0F,
					DESIGN_WIDTH, DESIGN_HEIGHT,
					DESIGN_WIDTH, DESIGN_HEIGHT);
			drawSelectedSlot(context, player);
			drawHotbarItems(context, client, player);
			drawOffhandItem(context, client, player);
			drawBackpackSlotItem(context, client, player);
			if (survival) {
				drawHealth(context, player);
				drawFood(context, player);
				ArmorAbilityIconHud.renderIntegrated(context);
			}
		} finally {
			context.getMatrices().pop();
		}
	}

	private static void drawSelectedSlot(DrawContext context,
			ClientPlayerEntity player) {
		if (TkGun.isHeavyGunActive(player)) {
			context.drawGuiTexture(HOTBAR_SELECTION,
					OFFHAND_SLOT_X - 1, 336, 24, 23);
			return;
		}
		int selected = player.getInventory().selectedSlot;
		context.drawGuiTexture(HOTBAR_SELECTION,
				228 + selected * 20, 336, 24, 23);
	}

	private static void drawHotbarItems(DrawContext context,
			MinecraftClient client, ClientPlayerEntity player) {
		for (int slot = 0; slot < 9; slot++) {
			ItemStack stack = player.getInventory().main.get(slot);
			int x = 232 + slot * 20;
			int y = 341;
			context.drawItem(stack, x, y);
			context.drawItemInSlot(client.textRenderer, stack, x, y);
		}
	}

	/** Left gold slot displays the real offhand slot (including heavy cannons). */
	private static void drawOffhandItem(DrawContext context,
			MinecraftClient client, ClientPlayerEntity player) {
		ItemStack stack = player.getOffHandStack();
		if (stack.isEmpty()) {
			return;
		}
		int x = OFFHAND_SLOT_X + 3;
		int y = OFFHAND_SLOT_Y + 3;
		context.drawItem(stack, x, y);
		context.drawItemInSlot(client.textRenderer, stack, x, y);
	}

	/** Right gold slot displays the combat backpack launcher ammo / banner icon. */
	private static void drawBackpackSlotItem(DrawContext context,
			MinecraftClient client, ClientPlayerEntity player) {
		if (!BackpackLauncherRules.hasActiveLauncher(player)) {
			return;
		}
		ItemStack stack = BackpackAmmoData.stored(player);
		if (stack.isEmpty()) {
			return;
		}
		int x = BACKPACK_SLOT_X + 3;
		int y = BACKPACK_SLOT_Y + 3;
		if (BackpackLauncherRules.isBattleBannerInstalled(player)) {
			OffhandStorageHud.drawItemWithoutCooldown(
					context, client, stack, x, y);
		} else {
			context.drawItem(stack, x, y);
			context.drawItemInSlot(client.textRenderer, stack, x, y);
		}
	}

	private static void drawHealth(DrawContext context,
			ClientPlayerEntity player) {
		float health = player.getHealth();
		float absorption = player.getAbsorptionAmount();
		float boostedHealth = Math.max(0.0F, health - 20.0F);
		int displayedHealth = updateHealthAnimation(player);
		boolean heartJump = heartJumpEndTick > player.age
				&& (heartJumpEndTick - player.age) / 3L % 2L == 1L;
		boolean lowHealth = health + absorption <= 4.0F;
		Random random = new Random(player.getWorld().getTime() * 312871L);
		int regenHeart = player.hasStatusEffect(StatusEffects.REGENERATION)
				? player.age % MathHelper.ceil(
						Math.max(player.getMaxHealth(),
								Math.max(health, renderedHealthValue)) + 5.0F)
				: -1;
		int healthHearts = Math.min(10,
				MathHelper.ceil(player.getMaxHealth() / 2.0F));
		String kind = "";
		if (player.hasStatusEffect(StatusEffects.WITHER)) {
			kind = "withered_";
		} else if (player.hasStatusEffect(StatusEffects.POISON)) {
			kind = "poisoned_";
		}
		String suffix = "";
		Identifier container = Identifier.ofVanilla(
				"hud/heart/container" + suffix);
		String pulseKind = "withered_".equals(kind)
				? "withered_" : "absorbing_";
		for (int index = 0; index < 10; index++) {
			int row = index / 5;
			int column = index % 5;
			int x = HEART_ROW_X[row] + column * 10;
			int y = HEART_ROW_Y[row];
			if (lowHealth) {
				y += random.nextInt(2);
			}
			if (index < healthHearts && index == regenHeart) {
				y -= 2;
			}
			int iconWidth = HEART_ROW_WIDTH[row];
			int iconHeight = HEART_ROW_HEIGHT[row];
			int heartStart = index * 2;
			float value = Math.min(health, 20.0F) - index * 2.0F;
			float greenValue = boostedHealth - index * 2.0F;
			float absorptionValue = absorption - index * 2.0F;
			if (value > 0.0F || greenValue > 0.0F
					|| absorptionValue > 0.0F) {
				context.drawGuiTexture(container,
						x, y, iconWidth, iconHeight);
			}
			if (heartJump && heartStart < displayedHealth) {
				boolean half = heartStart + 1 == displayedHealth;
				Identifier flash = Identifier.ofVanilla(
						"hud/heart/" + pulseKind
								+ (half ? "half" : "full")
								+ "_blinking");
				context.drawGuiTexture(flash,
						x, y, iconWidth, iconHeight);
			}
			if (value > 0.0F) {
				String amount = value >= 2.0F ? "full" : "half";
				Identifier heart = Identifier.ofVanilla(
						"hud/heart/" + kind + amount + suffix);
				context.drawGuiTexture(heart,
						x, y, iconWidth, iconHeight);
			}
			if (greenValue > 0.0F) {
				String amount = greenValue >= 2.0F ? "full" : "half";
				Identifier heart = TkGun.id(
						"hud/heart/boosted_" + amount + suffix);
				context.drawGuiTexture(heart,
						x, y, iconWidth, iconHeight);
			}
			if (absorptionValue > 0.0F) {
				String amount = absorptionValue >= 2.0F ? "full" : "half";
				Identifier heart = Identifier.ofVanilla(
						"hud/heart/absorbing_" + amount + suffix);
				context.drawGuiTexture(heart,
						x, y, iconWidth, iconHeight);
			}
		}
	}

	private static int updateHealthAnimation(ClientPlayerEntity player) {
		int currentHealth = MathHelper.ceil(player.getHealth());
		if (healthAnimationWorld != player.getWorld()
				|| healthAnimationPlayerId != player.getId()) {
			healthAnimationWorld = player.getWorld() instanceof ClientWorld world
					? world : null;
			healthAnimationPlayerId = player.getId();
			lastHealthValue = currentHealth;
			renderedHealthValue = currentHealth;
			lastHealthCheckTime = Util.getMeasuringTimeMs();
			heartJumpEndTick = 0L;
			return renderedHealthValue;
		}
		long now = Util.getMeasuringTimeMs();
		if (currentHealth < lastHealthValue && player.timeUntilRegen > 0) {
			lastHealthCheckTime = now;
			heartJumpEndTick = player.age + 20L;
		} else if (currentHealth > lastHealthValue
				&& player.timeUntilRegen > 0) {
			lastHealthCheckTime = now;
			heartJumpEndTick = player.age + 10L;
		}
		if (now - lastHealthCheckTime > 1000L) {
			lastHealthValue = currentHealth;
			renderedHealthValue = currentHealth;
			lastHealthCheckTime = now;
		}
		lastHealthValue = currentHealth;
		return renderedHealthValue;
	}

	private static void resetHudAnimations() {
		healthAnimationWorld = null;
		healthAnimationPlayerId = -1;
		lastHealthValue = 0;
		renderedHealthValue = 0;
		lastHealthCheckTime = 0L;
		heartJumpEndTick = 0L;
		foodAnimationWorld = null;
		foodAnimationPlayerId = -1;
		lastFoodLevel = -1;
		foodEffectTicks = 0;
		foodEffectUnits = 0;
		lastFoodAnimationTick = -1L;
		MobilityStatusHud.reset();
	}

	private static void drawFood(DrawContext context,
			ClientPlayerEntity player) {
		int food = MathHelper.clamp(
				player.getHungerManager().getFoodLevel(), 0, 20);
		boolean hunger = player.hasStatusEffect(StatusEffects.HUNGER);
		boolean jitter = player.getHungerManager().getSaturationLevel() <= 0.0F;
		Random random = new Random(
				player.getWorld().getTime() * 312871L + 31L);
		int effectTicks = updateFoodAnimation(player, food);
		Identifier empty = Identifier.ofVanilla(hunger
				? "hud/food_empty_hunger" : "hud/food_empty");
		for (int index = 0; index < 10; index++) {
			int row = index / 5;
			int column = index % 5;
			int x = FOOD_ROW_X[row] + (4 - column) * 8
					+ foodShakeX(effectTicks, index);
			int y = FOOD_ROW_Y[row] + foodShakeY(effectTicks, index);
			if (jitter && player.age % (food * 3 + 1) == 0) {
				y += random.nextInt(3) - 1;
			}
			int iconWidth = FOOD_ROW_WIDTH[row];
			int iconHeight = FOOD_ROW_HEIGHT[row];
			int value = food - index * 2;
			if (value > 0) {
				context.drawGuiTexture(empty,
						x, y, iconWidth, iconHeight);
				String amount = value >= 2 ? "full" : "half";
				Identifier icon = Identifier.ofVanilla(hunger
						? "hud/food_" + amount + "_hunger"
						: "hud/food_" + amount);
				context.drawGuiTexture(icon,
						x, y, iconWidth, iconHeight);
			}
			int foodStart = index * 2;
			if (foodFlashVisible(effectTicks)
					&& foodStart < foodEffectUnits) {
				Identifier flash = foodStart + 1 == foodEffectUnits
						? FOOD_WHITE_HALF : FOOD_WHITE_FULL;
				context.drawTexture(flash,
						x, y, 0.0F, 0.0F,
						iconWidth, iconHeight, 9, 9);
			}
		}
	}

	private static int updateFoodAnimation(ClientPlayerEntity player,
			int food) {
		long tick = player.getWorld().getTime();
		if (foodAnimationWorld != player.getWorld()
				|| foodAnimationPlayerId != player.getId()) {
			foodAnimationWorld = player.getWorld() instanceof ClientWorld world
					? world : null;
			foodAnimationPlayerId = player.getId();
			lastFoodLevel = food;
			foodEffectTicks = 0;
			foodEffectUnits = 0;
			lastFoodAnimationTick = tick;
			return foodEffectTicks;
		}
		if (lastFoodAnimationTick != tick) {
			lastFoodAnimationTick = tick;
			foodEffectTicks = Math.max(0, foodEffectTicks - 1);
		}
		if (lastFoodLevel >= 0 && food != lastFoodLevel) {
			foodEffectTicks = FOOD_EFFECT_TICKS;
			foodEffectUnits = Math.max(lastFoodLevel, food);
		}
		lastFoodLevel = food;
		return foodEffectTicks;
	}

	private static boolean foodFlashVisible(int ticks) {
		return ticks > 0
				&& ((FOOD_EFFECT_TICKS - ticks) / 2) % 2 == 0;
	}

	private static int foodShakeX(int ticks, int index) {
		if (ticks <= 0) {
			return 0;
		}
		return switch ((FOOD_EFFECT_TICKS - ticks + index) & 3) {
			case 0 -> -1;
			case 2 -> 1;
			default -> 0;
		};
	}

	private static int foodShakeY(int ticks, int index) {
		if (ticks <= 0) {
			return 0;
		}
		return switch ((FOOD_EFFECT_TICKS - ticks + index + 1) & 3) {
			case 0 -> -1;
			case 2 -> 1;
			default -> 0;
		};
	}
}
