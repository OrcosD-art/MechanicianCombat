package com.tk.gun.item;

import com.tk.gun.TkGunServer;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.StackReference;
import net.minecraft.item.Item;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.ClickType;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/** Installable component for a combat backpack. */
public final class BackpackPartItem extends Item implements GeoItem {
	public enum Kind {
		CORE,
		LAUNCHER,
		AUTO_LAUNCHER,
		SUMMON_ANTENNA,
		JUMP_THRUSTER,
		MISSILE_BOX,
		BATTLE_BANNER,
		GOLEM_CAPSULE,
		FORTRESS_CAPSULE
	}

	private final Kind kind;
	private final AnimatableInstanceCache animationCache =
			GeckoLibUtil.createInstanceCache(this);

	public BackpackPartItem(Kind kind, Settings settings) {
		super(settings);
		this.kind = kind;
	}

	public Kind kind() {
		return kind;
	}

	public boolean isLauncherKind() {
		return kind == Kind.LAUNCHER || kind == Kind.AUTO_LAUNCHER
				|| kind == Kind.SUMMON_ANTENNA || kind == Kind.JUMP_THRUSTER
				|| kind == Kind.BATTLE_BANNER;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// The War Banner's held skill prop is manually driven by its renderer.
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return animationCache;
	}

	@Override
	public boolean hasGlint(ItemStack stack) {
		return super.hasGlint(stack)
				|| (kind == Kind.FORTRESS_CAPSULE
						&& FortressCapsuleBindingData.hasCapsuleBinding(stack));
	}

	@Override
	public boolean onStackClicked(ItemStack stack, Slot slot,
								  ClickType clickType, PlayerEntity player) {
		if (kind == Kind.FORTRESS_CAPSULE && clickType == ClickType.RIGHT
				&& slot != null && slot.hasStack()
				&& FortressCapsuleBindingData.isFortressGun(slot.getStack())) {
			if (FortressCapsuleBindingData.bindInContainer(
					player, stack, slot.getStack())) {
				slot.markDirty();
				return true;
			}
		}
		return super.onStackClicked(stack, slot, clickType, player);
	}

	@Override
	public boolean onClicked(ItemStack stack, ItemStack otherStack, Slot slot,
							 ClickType clickType, PlayerEntity player,
							 StackReference cursorStackReference) {
		if (kind == Kind.FORTRESS_CAPSULE && clickType == ClickType.RIGHT
				&& FortressCapsuleBindingData.isFortressGun(otherStack)) {
			if (FortressCapsuleBindingData.bindInContainer(
					player, stack, otherStack)) {
				if (slot != null) {
					slot.markDirty();
				}
				return true;
			}
		}
		return super.onClicked(stack, otherStack, slot, clickType, player,
				cursorStackReference);
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip,
							  TooltipType type) {
		super.appendTooltip(stack, context, tooltip, type);
		boolean expanded = TooltipDetails.isExpanded();
		if (kind == Kind.LAUNCHER) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.portable_launcher.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.portable_launcher.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.portable_launcher.storage");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.portable_launcher.ammo");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.portable_launcher.trajectory");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.AUTO_LAUNCHER) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.auto_portable_launcher.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.auto_portable_launcher.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.auto_portable_launcher.attack");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.auto_portable_launcher.charge");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.SUMMON_ANTENNA) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.summon_antenna.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.summon_antenna.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.summon_antenna.deploy");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.summon_antenna.cast");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.summon_antenna.capsule");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.JUMP_THRUSTER) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.jump_backpack_thruster.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.jump_backpack_thruster.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.jump_backpack_thruster.activate");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.jump_backpack_thruster.steer");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.jump_backpack_thruster.restriction");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.MISSILE_BOX) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.missile_box.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.missile_box.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.missile_box.install");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.missile_box.mark");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.missile_box.fire");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.BATTLE_BANNER) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.war_banner.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.war_banner.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.war_banner.skill");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.war_banner.aura");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.war_banner.totem");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.GOLEM_CAPSULE) {
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.golem_capsule.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.golem_capsule.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.golem_capsule.summon");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.golem_capsule.creative");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		} else if (kind == Kind.FORTRESS_CAPSULE) {
			if (FortressCapsuleBindingData.hasCapsuleBinding(stack)) {
				tooltip.add(Text.translatable(
						"tooltip.mechaniciancombat.fortress_capsule.bound",
						FortressCapsuleBindingData.capsuleCode(stack))
						.formatted(Formatting.AQUA));
			} else {
				tooltip.add(Text.translatable(
						"tooltip.mechaniciancombat.fortress_capsule.unbound")
						.formatted(Formatting.GRAY));
			}
			TooltipDetails.addSlot(tooltip,
					"tooltip.mechaniciancombat.fortress_capsule.slot");
			TooltipDetails.addSummary(tooltip,
					"tooltip.mechaniciancombat.fortress_capsule.summary");
			if (expanded) {
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.fortress_capsule.summon");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.fortress_capsule.pickup");
				TooltipDetails.addBullet(tooltip,
						"tooltip.mechaniciancombat.fortress_capsule.unbind");
			} else {
				TooltipDetails.addShiftDetailsHint(tooltip);
			}
		}
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context) {
		if (kind != Kind.GOLEM_CAPSULE) {
			return ActionResult.PASS;
		}
		PlayerEntity player = context.getPlayer();
		if (player == null || !player.isCreative()
				|| TkGunServer.MOLTEN_GOLEM == null) {
			return ActionResult.PASS;
		}
		World world = context.getWorld();
		if (world.isClient()) {
			return ActionResult.SUCCESS;
		}
		com.tk.gun.entity.MoltenGolemEntity golem =
				TkGunServer.MOLTEN_GOLEM.create(world);
		if (golem == null) {
			return ActionResult.FAIL;
		}
		BlockPos pos = context.getBlockPos().offset(context.getSide());
		golem.refreshPositionAndAngles(
				pos.getX() + 0.5D, pos.getY(),
				pos.getZ() + 0.5D, player.getYaw(), 0.0F);
		golem.setSummoner(player.getUuid());
		if (!world.spawnEntity(golem)) {
			return ActionResult.FAIL;
		}
		return ActionResult.SUCCESS;
	}
}
