package com.tk.gun.mixin;

import com.tk.gun.item.BackpackLauncherRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Uses the authored full player-inventory background for backpack storage. */
@Mixin(InventoryScreen.class)
public abstract class InventoryBackpackGuiMixin {
	private static final Identifier MECHANICIAN_INVENTORY_BACKGROUND =
			Identifier.of("mechaniciancombat",
					"textures/gui/container/player_inventory_backpack.png");

	@Inject(method = "method_2389(Lnet/minecraft/class_332;FII)V",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$drawBackpackInventoryBackground(
			DrawContext context,
			float delta, int mouseX, int mouseY, CallbackInfo ci) {
		if (MinecraftClient.getInstance().player == null
				|| !BackpackLauncherRules.usesAmmoStorage(
						MinecraftClient.getInstance().player)) {
			return;
		}
		HandledScreenCoordinateAccessor screen =
				(HandledScreenCoordinateAccessor) (Object) this;
		int x = screen.mechaniciancombat$getGuiX();
		int y = screen.mechaniciancombat$getGuiY();
		context.drawTexture(MECHANICIAN_INVENTORY_BACKGROUND,
				x, y, 0.0F, 0.0F, 176, 166, 256, 256);
		InventoryScreen.drawEntity(context, x + 26, y + 8,
				x + 75, y + 78, 30, 0.0625F, mouseX, mouseY,
				MinecraftClient.getInstance().player);
		ci.cancel();
	}

	@Inject(method = "method_25394(Lnet/minecraft/class_332;IIF)V",
			at = @At("TAIL"))
	private void mechaniciancombat$coverStoredOffhand(
			DrawContext context, float delta, int mouseX, int mouseY,
			CallbackInfo ci) {
		if (MinecraftClient.getInstance().player == null
				|| !BackpackLauncherRules.usesAmmoStorage(
						MinecraftClient.getInstance().player)) {
			return;
		}
		HandledScreenCoordinateAccessor screen =
				(HandledScreenCoordinateAccessor) (Object) this;
		context.drawTexture(MECHANICIAN_INVENTORY_BACKGROUND,
				screen.mechaniciancombat$getGuiX() + 77,
				screen.mechaniciancombat$getGuiY() + 62,
				77.0F, 62.0F, 16, 16, 256, 256);
	}
}
