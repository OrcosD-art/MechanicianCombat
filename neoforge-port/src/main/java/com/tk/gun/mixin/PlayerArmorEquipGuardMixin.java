package com.tk.gun.mixin;

import com.tk.gun.ArmorEquipmentTransaction;
import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.MechanicianArmorItem;
import com.tk.gun.item.MechanicianUndersuitItem;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class PlayerArmorEquipGuardMixin {
	@Inject(method = "method_5673", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$guardPlayerArmorEquip(EquipmentSlot slot,
			ItemStack stack, CallbackInfo ci) {
		PlayerEntity player = (PlayerEntity) (Object) this;
		// Client equipment packets must always be accepted. The transaction is
		// server-owned, so evaluating it on the client would reject remote
		// players' synchronized armor.
		if (player.getWorld().isClient()) {
			return;
		}
		if (!isArmorSlot(slot)) {
			return;
		}
		if (ArmorEquipmentTransaction.authorized(player)) {
			// Re-equipping always starts from the authored closed helmet pose.
			if (slot == EquipmentSlot.CHEST
					&& ArmorUpgradeData.isChestplate(stack)) {
				ArmorUpgradeData.setHelmetClosed(stack);
			}
			return;
		}
		if (!isMechanicianEquipment(stack)
				&& !isMechanicianEquipment(
						player.getEquippedStack(slot))) {
			return;
		}
		ci.cancel();
	}

	private static boolean isArmorSlot(EquipmentSlot slot) {
		return slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST
				|| slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
	}

	private static boolean isMechanicianEquipment(ItemStack stack) {
		return stack.getItem() instanceof MechanicianArmorItem
				|| stack.getItem() instanceof MechanicianUndersuitItem;
	}
}
