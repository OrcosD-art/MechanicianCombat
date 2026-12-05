package com.tk.gun.mixin;

import com.tk.gun.client.ArmorIntegratedHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces only the bottom survival HUD while the closed armor HUD is active. */
@Mixin(InGameHud.class)
public abstract class ArmorIntegratedHudMixin {
	@Inject(method = "method_55805", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$replaceMainBottomHud(DrawContext context,
			net.minecraft.client.render.RenderTickCounter tickCounter,
			CallbackInfo callback) {
		if (ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			callback.cancel();
		}
	}

	@Inject(method = "method_1759", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$replaceHotbar(DrawContext context,
			net.minecraft.client.render.RenderTickCounter tickCounter,
			CallbackInfo callback) {
		if (ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			callback.cancel();
		}
	}

	@Inject(method = "method_1760", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$replaceStatusBars(DrawContext context,
			CallbackInfo callback) {
		if (ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			callback.cancel();
		}
	}

	@Inject(method = "method_1754", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$replaceExperienceBar(DrawContext context,
			int y, CallbackInfo callback) {
		if (ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			callback.cancel();
		}
	}

	@Inject(method = "method_56136", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$replaceExperienceLevel(DrawContext context,
			net.minecraft.client.render.RenderTickCounter tickCounter,
			CallbackInfo callback) {
		if (ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			callback.cancel();
		}
	}
}
