package com.tk.gun.item;

import com.tk.gun.TkGun;
import io.wispforest.accessories.api.AccessoryItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import io.wispforest.accessories.api.slot.SlotEntryReference;
import io.wispforest.accessories.api.slot.SlotReference;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;

public final class CombatBackpackItem extends AccessoryItem implements GeoItem {
	private static final String VIRTUAL_WARDEN_BACKPACK =
			"mechaniciancombat_virtual_warden_backpack";
	private static final RawAnimation AIM =
			RawAnimation.begin().thenPlayAndHold("aim");
	private static final RawAnimation CD =
			RawAnimation.begin().thenPlayAndHold("CD");
	private static final RawAnimation READY =
			RawAnimation.begin().thenPlayAndHold("ready");
	private static final RawAnimation MAINTENANCE =
			RawAnimation.begin().thenPlayAndHold("Maintenance");
	private static final RawAnimation READY_TO_FLY =
			RawAnimation.begin().thenPlayAndHold("ready_to_fly");
	private static final RawAnimation FLYING =
			RawAnimation.begin().thenPlayAndHold("flying");
	private static final RawAnimation CLOSE =
			RawAnimation.begin().thenPlayAndHold("close");
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final String textureName;

	public CombatBackpackItem(Settings settings) {
		this(settings, "combat_backpack");
	}

	public CombatBackpackItem(Settings settings, String textureName) {
		super(settings);
		this.textureName = textureName;
	}

	public static ItemStack equippedStack(LivingEntity entity) {
		return AccessoriesCapability.getOptionally(entity)
				.map(CombatBackpackItem::liveEquippedStack)
				.orElse(ItemStack.EMPTY);
	}

	public static ItemStack createVirtualWardenStack() {
		ItemStack stack = new ItemStack(com.tk.gun.TkGunServer.COMBAT_BACKPACK);
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, stack,
				nbt -> nbt.putBoolean(VIRTUAL_WARDEN_BACKPACK, true));
		return stack;
	}

	public static boolean isVirtualWardenStack(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.getOrDefault(DataComponentTypes.CUSTOM_DATA,
						NbtComponent.DEFAULT).copyNbt()
						.getBoolean(VIRTUAL_WARDEN_BACKPACK);
	}

	/**
	 * Adapter-only mutation hook used by {@link BackpackPlatform}. It updates the
	 * live container entry and marks it dirty so component data is persisted and
	 * synchronized while Accessories remains the temporary storage backend.
	 */
	public static boolean mutateEquippedStack(LivingEntity entity,
			Consumer<ItemStack> mutation) {
		if (entity == null || mutation == null) {
			return false;
		}
		var capability = AccessoriesCapability.getOptionally(entity)
				.orElse(null);
		if (capability == null) {
			return false;
		}
		for (AccessoriesContainer container :
				capability.getContainers().values()) {
			var inventory = container.getAccessories();
			for (int slot = 0; slot < container.getSize(); slot++) {
				ItemStack stack = com.tk.gun.neoforge.PlatformCompat.getAccessoryStack(inventory, slot);
				if (!stack.isEmpty()
						&& stack.getItem() instanceof CombatBackpackItem) {
					mutation.accept(stack);
					container.markChanged();
					return true;
				}
			}
		}
		SlotEntryReference entry = capability.getFirstEquipped(
				stack -> stack.getItem() instanceof CombatBackpackItem);
		if (entry == null) {
			return false;
		}
		mutation.accept(entry.stack());
		entry.reference().slotContainer().markChanged(true);
		return true;
	}

	/** Removes the obsolete virtual platform after moving its data to the suit. */
	public static ItemStack removeVirtualWardenStack(LivingEntity entity) {
		if (entity == null) {
			return ItemStack.EMPTY;
		}
		var capability = AccessoriesCapability.getOptionally(entity)
				.orElse(null);
		if (capability == null) {
			return ItemStack.EMPTY;
		}
		for (AccessoriesContainer container :
				capability.getContainers().values()) {
			var inventory = container.getAccessories();
			for (int slot = 0; slot < container.getSize(); slot++) {
				ItemStack stack = com.tk.gun.neoforge.PlatformCompat.getAccessoryStack(inventory, slot);
				if (isVirtualWardenStack(stack)) {
					ItemStack removed = stack.copy();
					com.tk.gun.neoforge.PlatformCompat.setAccessoryStack(inventory, slot, ItemStack.EMPTY);
					container.markChanged();
					return removed;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/**
	 * Read the live accessory container rather than the Accessories lookup
	 * cache. The modification table replaces component data on the equipped
	 * stack in place; a cached SlotEntryReference can otherwise retain the
	 * pre-modification stack and hide launcher-specific UI until relog.
	 */
	private static ItemStack liveEquippedStack(AccessoriesCapability capability) {
		for (AccessoriesContainer container :
				capability.getContainers().values()) {
			var inventory = container.getAccessories();
			for (int slot = 0; slot < container.getSize(); slot++) {
				ItemStack stack = com.tk.gun.neoforge.PlatformCompat.getAccessoryStack(inventory, slot);
				if (!stack.isEmpty()
						&& stack.getItem() instanceof CombatBackpackItem) {
					// Callers also persist component changes (stored ammunition,
					// installed modules and cooldown data) back through this
					// stack. Returning a copy makes those writes disappear when
					// the menu performs its next content synchronization.
					return stack;
				}
			}
		}
		return java.util.Optional.ofNullable(capability.getFirstEquipped(
						stack -> stack.getItem() instanceof CombatBackpackItem))
				.map(SlotEntryReference::stack)
				.orElse(ItemStack.EMPTY);
	}

	public Identifier textureLocation() {
		return TkGun.id("textures/entity/" + textureName + ".png");
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "equipped", 0,
				state -> {
					if (CombatBackpackAnimation.manualJumpRendering()) {
						return PlayState.STOP;
					}
					ItemStack stack = state.getData(
							software.bernie.geckolib.constant.DataTickets.ITEMSTACK);
					if (stack != null
							&& BackpackUpgradeData.canUseLauncher(stack)
							&& BackpackUpgradeData.launcherType(stack)
									== BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
						return PlayState.STOP;
					}
					CombatBackpackAnimation.Phase phase =
							CombatBackpackAnimation.renderingPhase();
					if (phase == CombatBackpackAnimation.Phase.BANNER_READY
							|| phase == CombatBackpackAnimation.Phase.BANNER_AIM
							|| phase == CombatBackpackAnimation.Phase.BANNER_CD) {
						return PlayState.STOP;
					}
					return state.setAndContinue(switch (phase) {
					case CD -> CD;
					case READY -> READY;
					case MAINTENANCE -> MAINTENANCE;
					case READY_TO_FLY -> READY_TO_FLY;
					case FLYING -> FLYING;
					case CLOSE -> CLOSE;
					case BANNER_READY, BANNER_AIM, BANNER_CD -> null;
					default -> AIM;
					});
				}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public void onUnequip(ItemStack stack, SlotReference reference) {
		if (reference.entity().getWorld().isClient()) {
			return;
		}
		BackpackAmmoData.returnStoredOnUnequip(
				stack, reference.entity());
	}

	@Override
	public void onEquip(ItemStack stack, SlotReference reference) {
		if (reference.entity().getWorld().isClient()) {
			return;
		}
		BackpackAmmoData.ensureBackpackId(stack);
	}

	@Override
	public boolean canEquip(ItemStack stack, SlotReference reference) {
		return isVirtualWardenStack(stack);
	}

	@Override
	public boolean canUnequip(ItemStack stack, SlotReference reference) {
		return !isVirtualWardenStack(stack);
	}

	@Override
	public boolean canEquipFromUse(ItemStack stack) {
		return false;
	}
}
