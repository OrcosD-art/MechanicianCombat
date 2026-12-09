package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.client.GunClientState;
import com.tk.gun.client.TkGunClient;
import com.tk.gun.net.HeavyGunTogglePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles focus/mortar input locks, offhand heavy-cannon activation via F,
 * hotbar 1-9 stowing, and locking hotbar number keys while any weapon action
 * is in progress.
 */
@Mixin(MinecraftClient.class)
public abstract class FocusInputLockMixin {
	@Inject(method = "method_1508()V", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$lockFocusInput(CallbackInfo ci) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (client.player == null || client.currentScreen != null) {
			return;
		}
		int playerId = client.player.getId();
		if (com.tk.gun.client.ArmorDressingClientState.locksInput(playerId)) {
			drainHotbarKeys(client);
			ci.cancel();
			return;
		}
		if (com.tk.gun.client.ArmorDressingClientState
				.mountedStationPos(playerId) != null) {
			drainHotbarKeys(client);
			while (client.options.inventoryKey.wasPressed()) {
				// Workstation owns inventory key.
			}
			ci.cancel();
			return;
		}

		// Offhand heavy cannon stance handling:
		// - While active: F stays bound to reload (handled by TkGunClient),
		//   number keys 1-9 stow the cannon unless an action is running.
		// - While inactive with a heavy cannon in offhand: F activates stance.
		boolean offhandHeavyCannon =
				TkGun.isHeavyCannon(client.player.getOffHandStack());
		boolean heavyActive = TkGun.isHeavyGunActive(client.player);
		if (heavyActive) {
			while (client.options.swapHandsKey.wasPressed()) {
				// Consume vanilla swap; F performs reload while holding gun.
			}
			while (client.options.dropKey.wasPressed()) {
				// Do not drop the hidden main-hand item while wielding cannon.
			}
			if (GunClientState.locksHotbarSwitch(playerId)) {
				drainHotbarKeys(client);
			} else {
				for (int slot = 0; slot < client.options.hotbarKeys.length; slot++) {
					boolean pressed = false;
					while (client.options.hotbarKeys[slot].wasPressed()) {
						pressed = true;
					}
					if (pressed) {
						client.player.getInventory().selectedSlot = slot;
						GunClientState.setLocalHeavyGunActive(playerId, false);
						ClientPlayNetworking.send(
								new HeavyGunTogglePayload(false, slot));
						break;
					}
				}
			}
		} else if (offhandHeavyCannon) {
			boolean swapPressed = false;
			while (client.options.swapHandsKey.wasPressed()) {
				swapPressed = true;
			}
			if (swapPressed && !GunClientState.locksHotbarSwitch(playerId)
					&& !com.tk.gun.client.SoulAnchorSkillClientState
							.active(playerId)
					&& !com.tk.gun.client.WarBannerSkillClientState
							.usesGunAnimation(playerId)) {
				GunClientState.setLocalHeavyGunActive(playerId, true);
				TkGunClient.markReloadKeyConsumedThisTick();
				ClientPlayNetworking.send(new HeavyGunTogglePayload(true, -1));
			}
		} else if (TkGun.holdingGun(client.player)
				&& GunClientState.locksHotbarSwitch(playerId)) {
			// Melee weapons (Kinetic Sword / Thunder Hammer) also lock 1-9 during actions.
			drainHotbarKeys(client);
		}

		if (TkGun.holdingGun(client.player)
				&& (GunClientState.focusMovementLocked(playerId)
						|| GunClientState.isMortar(playerId))
				&& !TkGunClient.isRollTriggerTick(client)) {
			// Surgically consume only conflicting combat/hotbar keys instead of
			// cancelling all of handleInputEvents(), so chat (T), commands (/),
			// inventory (E), advancements (L), social (P), and perspective (F5)
			// remain responsive during focus and mortar stances.
			drainHotbarKeys(client);
			while (client.options.swapHandsKey.wasPressed()) {
			}
			while (client.options.dropKey.wasPressed()) {
			}
			while (client.options.pickItemKey.wasPressed()) {
			}
			while (client.options.attackKey.wasPressed()) {
			}
			while (client.options.useKey.wasPressed()) {
			}
		}
	}

	private static void drainHotbarKeys(MinecraftClient client) {
		for (var hotbarKey : client.options.hotbarKeys) {
			while (hotbarKey.wasPressed()) {
				// Consume queued hotbar input.
			}
		}
	}
}
