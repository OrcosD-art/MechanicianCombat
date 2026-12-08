package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackLauncherRules;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Hides offhand heavy cannons and virtual battle banner icons in first-person hand rendering. */
@Mixin(HeldItemRenderer.class)
public abstract class OffhandStorageFirstPersonMixin {
	@Shadow
	private ItemStack field_4048;

	@Redirect(method = "method_22976",
			at = @At(value = "FIELD",
					target = "Lnet/minecraft/class_759;field_4048:Lnet/minecraft/class_1799;"))
	private ItemStack mechaniciancombat$hideStoredOffhandField(HeldItemRenderer renderer) {
		ItemStack offhand = ((OffhandStorageFirstPersonMixin) (Object) renderer).field_4048;
		if (TkGun.isHeavyCannon(offhand)
				|| BackpackLauncherRules.isVirtualBattleBanner(offhand)) {
			return ItemStack.EMPTY;
		}
		return offhand;
	}
}
