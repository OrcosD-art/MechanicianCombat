package com.tk.gun.item;

import com.tk.gun.TkGun;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.item.ArmorMaterials;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Netherite-defense armor with a dedicated transparent vanilla armor layer.
 * It cannot take durability damage or receive enchantments.
 */
public final class MechanicianArmorItem extends ArmorItem implements GeoItem {
	private static final RegistryEntry<ArmorMaterial> MECHANICIAN_MATERIAL =
			new RegistryEntry.Direct<>(createMaterial());
	private static final RawAnimation IDLE =
			RawAnimation.begin().thenLoop("idle");
	private final AnimatableInstanceCache cache =
			GeckoLibUtil.createInstanceCache(this);
	private final MechanicianArmorPiece piece;

	public MechanicianArmorItem(MechanicianArmorPiece piece, Type type,
								Settings settings) {
		super(MECHANICIAN_MATERIAL, type, settings.maxCount(1));
		this.piece = piece;
	}

	public MechanicianArmorPiece piece() {
		return piece;
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity user,
											Hand hand) {
		if (!world.isClient()) {
			user.sendMessage(Text.translatable(
					"message.mechaniciancombat.armor_station_only"), true);
		}
		return TypedActionResult.fail(user.getStackInHand(hand));
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context,
							  List<Text> tooltip, TooltipType type) {
		super.appendTooltip(stack, context, tooltip, type);
		TooltipDetails.addSummary(tooltip,
				"tooltip.mechaniciancombat.mechanician_" + piece.modelName());
		RegistryWrapper.WrapperLookup registries =
				context == null ? null : context.getRegistryLookup();
		List<InstalledPart> installed = new ArrayList<>();
		for (ArmorPartItem.Kind kind : ArmorPartItem.Kind.values()) {
			if (!ArmorUpgradeData.isPartContainer(stack, kind)) {
				continue;
			}
			ItemStack partStack = resolveInstalledPart(stack, kind, registries);
			if (!partStack.isEmpty()) {
				installed.add(new InstalledPart(kind, partStack));
			}
		}
		if (installed.isEmpty()) {
			return;
		}
		TooltipDetails.addSlot(tooltip,
				"tooltip.mechaniciancombat.armor_installed_parts");
		boolean expanded = TooltipDetails.isExpanded();
		boolean anyEffect = false;
		for (InstalledPart entry : installed) {
			tooltip.add(Text.literal("• ")
					.formatted(Formatting.DARK_GRAY)
					.append(Text.literal("[" + entry.kind().name() + "] ")
							.formatted(Formatting.GOLD))
					.append(entry.stack().getName().copy()
							.formatted(Formatting.WHITE)));
			if (hasEffectTooltip(entry.kind())) {
				anyEffect = true;
				if (expanded) {
					tooltip.add(Text.literal("  ")
							.append(Text.translatable(
									"tooltip.mechaniciancombat.armor_part."
											+ entry.kind().name().toLowerCase()
											+ ".effect")
									.formatted(Formatting.GRAY)));
				}
			}
		}
		if (anyEffect && !expanded) {
			TooltipDetails.addShiftDetailsHint(tooltip);
		}
	}

	private static ItemStack resolveInstalledPart(
			ItemStack armorStack, ArmorPartItem.Kind kind,
			RegistryWrapper.WrapperLookup registries) {
		if (registries != null) {
			ItemStack stored = ArmorUpgradeData.storedPart(
					armorStack, kind, registries);
			if (!stored.isEmpty()) {
				return stored;
			}
		}
		String id = ArmorUpgradeData.partId(armorStack, kind);
		if (id == null || id.isEmpty()) {
			return ItemStack.EMPTY;
		}
		Identifier parsed = Identifier.tryParse(id);
		if (parsed == null) {
			return ItemStack.EMPTY;
		}
		Item item = Registries.ITEM.get(parsed);
		return item instanceof ArmorPartItem part && part.kind() == kind
				? new ItemStack(item) : ItemStack.EMPTY;
	}

	private static boolean hasEffectTooltip(ArmorPartItem.Kind kind) {
		return kind == ArmorPartItem.Kind.C1
				|| kind == ArmorPartItem.Kind.C2
				|| kind == ArmorPartItem.Kind.C3
				|| kind == ArmorPartItem.Kind.T1
				|| kind == ArmorPartItem.Kind.F1;
	}

	private record InstalledPart(ArmorPartItem.Kind kind, ItemStack stack) {
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "armor", 0,
				state -> state.setAndContinue(IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	public static int baseProtection(Type type) {
		return ArmorMaterials.NETHERITE.value().getProtection(type);
	}

	private static ArmorMaterial createMaterial() {
		Map<ArmorItem.Type, Integer> defense =
				new EnumMap<>(ArmorItem.Type.class);
		for (ArmorItem.Type type : ArmorItem.Type.values()) {
			defense.put(type, baseProtection(type));
		}
		return new ArmorMaterial(
				defense,
				ArmorMaterials.NETHERITE.value().enchantability(),
				SoundEvents.ITEM_ARMOR_EQUIP_NETHERITE,
				() -> Ingredient.ofItems(Items.NETHERITE_INGOT),
				List.of(new ArmorMaterial.Layer(
						TkGun.id("mechanician_empty"))),
				ArmorMaterials.NETHERITE.value().toughness(),
				ArmorMaterials.NETHERITE.value().knockbackResistance());
	}

	@Override
	public boolean isEnchantable(ItemStack stack) {
		return false;
	}

	@Override
	public void inventoryTick(ItemStack stack, World world,
			net.minecraft.entity.Entity entity, int slot, boolean selected) {
		if (!world.isClient()) {
			stripEnchantments(stack);
		}
	}

	public static void stripEnchantments(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		stack.remove(DataComponentTypes.ENCHANTMENTS);
		stack.remove(DataComponentTypes.STORED_ENCHANTMENTS);
		stack.remove(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
	}
}
