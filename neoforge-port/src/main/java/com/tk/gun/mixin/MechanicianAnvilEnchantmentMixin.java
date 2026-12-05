package com.tk.gun.mixin;

import com.tk.gun.item.MechanicianArmorItem;
import com.tk.gun.item.MechanicianUndersuitItem;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.AnvilScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Removes enchantment components when a Mechanician armor output is taken. */
@Mixin(AnvilScreenHandler.class)
public abstract class MechanicianAnvilEnchantmentMixin {
	@ModifyVariable(method = "method_24923", at = @At("HEAD"),
			argsOnly = true, index = 2)
	private ItemStack mechaniciancombat$stripArmorEnchantments(
			ItemStack output) {
		if (output.getItem() instanceof MechanicianArmorItem) {
			MechanicianArmorItem.stripEnchantments(output);
		} else if (output.getItem() instanceof MechanicianUndersuitItem) {
			MechanicianUndersuitItem.stripEnchantments(output);
		}
		return output;
	}
}
