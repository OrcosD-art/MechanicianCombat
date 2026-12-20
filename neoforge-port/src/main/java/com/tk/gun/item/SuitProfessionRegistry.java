package com.tk.gun.item;

import com.tk.gun.TkGun;
import com.tk.gun.screen.EquipmentTreeNode;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry and resolver for undersuit professions.
 *
 * <p>Resolution order for an undersuit stack:
 * <ol>
 *   <li>Explicit {@link #PROFESSION_DATA_KEY} stored in {@code CUSTOM_DATA}</li>
 *   <li>The item's {@link MechanicianUndersuitItem#defaultProfessionId()}</li>
 *   <li>Fallback to {@link #WARDEN} for legacy saves without profession metadata</li>
 * </ol></p>
 */
public final class SuitProfessionRegistry {
	public static final String PROFESSION_DATA_KEY =
			"mechaniciancombat_suit_profession";

	public static final Identifier WARDEN_ID = TkGun.id("warden");
	public static final Identifier BINDER_ID = TkGun.id("binder");
	public static final Identifier STRIDER_ID = TkGun.id("strider");
	public static final Identifier GUNNER_ID = TkGun.id("gunner");
	public static final Identifier HERALD_ID = TkGun.id("herald");
	public static final Identifier RESERVED_ID = TkGun.id("reserved");

	private static final Identifier DEFAULT_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/equipment_skill_tree.png");
	private static final Identifier WARDEN_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/watch_skill.png");
	private static final Identifier BINDER_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/soul_skill.png");
	private static final Identifier STRIDER_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/sky_skill.png");
	private static final Identifier GUNNER_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/shouldgun_skill.png");
	private static final Identifier HERALD_TREE_TEXTURE = Identifier.of(
			TkGun.MOD_ID, "textures/gui/container/wireless_skill.png");

	private static final Identifier SHARED_BACKPACK_MODEL =
			TkGun.id("geo/entity/combat_backpack.geo.json");
	private static final Identifier SHARED_BACKPACK_TEXTURE =
			TkGun.id("textures/entity/combat_backpack.png");
	private static final Identifier SHARED_BACKPACK_ANIMATION =
			TkGun.id("animations/entity/combat_backpack.animation.json");
	private static final Identifier JUMP_STATES_ANIMATION =
			TkGun.id("animations/entity/jump_backpack_states.animation.json");
	private static final Identifier BACKPACK_FLAME_TEXTURE =
			TkGun.id("textures/entity/combat_backpack_flame.png");

	/** Independent War Banner backpack model for Warden (only when banner is installed). */
	public static final ProfessionBackpackVisual.AssetSpec WARDEN_BANNER_BACKPACK_ASSET =
			new ProfessionBackpackVisual.AssetSpec(
					TkGun.id("warden_banner_backpack"),
					TkGun.id("geo/entity/war_banner_backpack.geo.json"),
					TkGun.id("textures/entity/war_banner_backpack.png"),
					TkGun.id("animations/entity/war_banner_backpack.animation.json"),
					List.of(),
					null,
					null,
					true,
					false);

	/** Independent Binder backpack model with animated full-bright soul chain overlay. */
	public static final ProfessionBackpackVisual.AssetSpec BINDER_BACKPACK_ASSET =
			new ProfessionBackpackVisual.AssetSpec(
					TkGun.id("binder_backpack"),
					TkGun.id("geo/entity/binder_backpack.geo.json"),
					TkGun.id("textures/entity/binder_backpack.png"),
					TkGun.id("animations/entity/binder_backpack.animation.json"),
					List.of(),
					null,
					TkGun.id("textures/entity/mechanician_soul_chain.png"),
					true,
					false);

	/** Strider thruster + missile-box backpack visual slot (replace paths once split). */
	public static final ProfessionBackpackVisual.AssetSpec STRIDER_BACKPACK_ASSET =
			new ProfessionBackpackVisual.AssetSpec(
					TkGun.id("strider_backpack"),
					SHARED_BACKPACK_MODEL,
					SHARED_BACKPACK_TEXTURE,
					SHARED_BACKPACK_ANIMATION,
					List.of(JUMP_STATES_ANIMATION),
					BACKPACK_FLAME_TEXTURE,
					null,
					false,
					true);

	/** Gunner shoulder auto-turret backpack visual slot (replace paths once split). */
	public static final ProfessionBackpackVisual.AssetSpec GUNNER_BACKPACK_ASSET =
			new ProfessionBackpackVisual.AssetSpec(
					TkGun.id("gunner_backpack"),
					SHARED_BACKPACK_MODEL,
					SHARED_BACKPACK_TEXTURE,
					SHARED_BACKPACK_ANIMATION,
					List.of(),
					null,
					null,
					false,
					true);

	/** Herald summon-antenna backpack visual slot (replace paths once split). */
	public static final ProfessionBackpackVisual.AssetSpec HERALD_BACKPACK_ASSET =
			new ProfessionBackpackVisual.AssetSpec(
					TkGun.id("herald_backpack"),
					SHARED_BACKPACK_MODEL,
					SHARED_BACKPACK_TEXTURE,
					SHARED_BACKPACK_ANIMATION,
					List.of(),
					null,
					null,
					false,
					true);

	private static final Map<Identifier, SuitProfession> REGISTRY =
			new LinkedHashMap<>();

	public static final SuitProfession WARDEN = register(new SuitProfession(
			WARDEN_ID,
			"profession.mechaniciancombat.warden",
			"profession.mechaniciancombat.warden.desc",
			EquipmentTreeNode.Category.WARDEN,
			WARDEN_TREE_TEXTURE,
			true,
			true,
			EnumSet.of(
					ArmorPartItem.Kind.C1,
					ArmorPartItem.Kind.C2),
			EnumSet.of(BackpackUpgradeData.LauncherType.BATTLE_BANNER),
			false,
			false,
			false,
			stack -> BackpackUpgradeData.canUseLauncher(stack)
					&& BackpackUpgradeData.launcherType(stack)
							== BackpackUpgradeData.LauncherType.BATTLE_BANNER
					? WARDEN_BANNER_BACKPACK_ASSET : null));

	public static final SuitProfession BINDER = register(new SuitProfession(
			BINDER_ID,
			"profession.mechaniciancombat.binder",
			"profession.mechaniciancombat.binder.desc",
			EquipmentTreeNode.Category.BINDER,
			BINDER_TREE_TEXTURE,
			true,
			true,
			EnumSet.of(
					ArmorPartItem.Kind.C3,
					ArmorPartItem.Kind.T1),
			EnumSet.noneOf(BackpackUpgradeData.LauncherType.class),
			false,
			false,
			false,
			ProfessionBackpackVisual.fixed(BINDER_BACKPACK_ASSET)));

	public static final SuitProfession STRIDER = register(new SuitProfession(
			STRIDER_ID,
			"profession.mechaniciancombat.strider",
			"profession.mechaniciancombat.strider.desc",
			EquipmentTreeNode.Category.STRIDER,
			STRIDER_TREE_TEXTURE,
			true,
			true,
			EnumSet.of(ArmorPartItem.Kind.F1),
			EnumSet.of(BackpackUpgradeData.LauncherType.JUMP_THRUSTER),
			true,
			false,
			false,
			ProfessionBackpackVisual.fixed(STRIDER_BACKPACK_ASSET)));

	public static final SuitProfession GUNNER = register(new SuitProfession(
			GUNNER_ID,
			"profession.mechaniciancombat.gunner",
			"profession.mechaniciancombat.gunner.desc",
			EquipmentTreeNode.Category.GUNNER,
			GUNNER_TREE_TEXTURE,
			true,
			true,
			EnumSet.noneOf(ArmorPartItem.Kind.class),
			EnumSet.of(BackpackUpgradeData.LauncherType.AUTO),
			false,
			false,
			false,
			ProfessionBackpackVisual.fixed(GUNNER_BACKPACK_ASSET)));

	public static final SuitProfession HERALD = register(new SuitProfession(
			HERALD_ID,
			"profession.mechaniciancombat.herald",
			"profession.mechaniciancombat.herald.desc",
			EquipmentTreeNode.Category.HERALD,
			HERALD_TREE_TEXTURE,
			true,
			true,
			EnumSet.noneOf(ArmorPartItem.Kind.class),
			EnumSet.of(BackpackUpgradeData.LauncherType.SUMMON_ANTENNA),
			false,
			true,
			true,
			ProfessionBackpackVisual.fixed(HERALD_BACKPACK_ASSET)));

	public static final SuitProfession RESERVED = register(new SuitProfession(
			RESERVED_ID,
			"profession.mechaniciancombat.reserved",
			"profession.mechaniciancombat.reserved.desc",
			EquipmentTreeNode.Category.RESERVED,
			DEFAULT_TREE_TEXTURE,
			false,
			false,
			EnumSet.noneOf(ArmorPartItem.Kind.class),
			EnumSet.noneOf(BackpackUpgradeData.LauncherType.class),
			false,
			false,
			false,
			ProfessionBackpackVisual.NONE));

	private SuitProfessionRegistry() {
	}

	public static SuitProfession register(SuitProfession profession) {
		REGISTRY.put(profession.id(), profession);
		return profession;
	}

	public static SuitProfession get(Identifier id) {
		return id == null ? null : REGISTRY.get(id);
	}

	public static SuitProfession getOrDefault(Identifier id) {
		SuitProfession found = get(id);
		return found != null ? found : WARDEN;
	}

	public static Collection<SuitProfession> all() {
		return Collections.unmodifiableCollection(REGISTRY.values());
	}

	/**
	 * Resolves the profession bound to an undersuit item stack. Legacy stacks
	 * without explicit profession metadata fall back to {@link #WARDEN}.
	 */
	public static SuitProfession resolve(ItemStack undersuit) {
		if (undersuit == null || undersuit.isEmpty()) {
			return WARDEN;
		}
		NbtCompound data = undersuit.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt();
		if (data.contains(PROFESSION_DATA_KEY)) {
			Identifier stored = Identifier.tryParse(
					data.getString(PROFESSION_DATA_KEY));
			SuitProfession matched = get(stored);
			if (matched != null) {
				return matched;
			}
		}
		if (undersuit.getItem() instanceof MechanicianUndersuitItem item) {
			return getOrDefault(item.defaultProfessionId());
		}
		return WARDEN;
	}

	public static SuitProfession resolve(LivingEntity entity) {
		if (entity == null) {
			return WARDEN;
		}
		return resolve(entity.getEquippedStack(EquipmentSlot.HEAD));
	}

	public static void setProfession(ItemStack undersuit, Identifier professionId) {
		if (undersuit == null || undersuit.isEmpty()
				|| !(undersuit.getItem() instanceof MechanicianUndersuitItem)) {
			return;
		}
		SuitProfession resolved = get(professionId);
		if (resolved == null) {
			return;
		}
		NbtComponent.set(DataComponentTypes.CUSTOM_DATA, undersuit,
				nbt -> nbt.putString(PROFESSION_DATA_KEY,
						resolved.id().toString()));
	}

	public static boolean isProfession(ItemStack undersuit,
			Identifier professionId) {
		return undersuit != null && !undersuit.isEmpty()
				&& professionId != null
				&& undersuit.getItem() instanceof MechanicianUndersuitItem
				&& resolve(undersuit).id().equals(professionId);
	}

	public static boolean isWarden(ItemStack undersuit) {
		return isProfession(undersuit, WARDEN_ID);
	}

	public static boolean isBinder(ItemStack undersuit) {
		return isProfession(undersuit, BINDER_ID);
	}

	public static boolean isStrider(ItemStack undersuit) {
		return isProfession(undersuit, STRIDER_ID);
	}

	public static boolean isGunner(ItemStack undersuit) {
		return isProfession(undersuit, GUNNER_ID);
	}

	public static boolean isHerald(ItemStack undersuit) {
		return isProfession(undersuit, HERALD_ID);
	}

	public static boolean supportsBackpack(ItemStack undersuit) {
		return undersuit != null && !undersuit.isEmpty()
				&& undersuit.getItem() instanceof MechanicianUndersuitItem
				&& resolve(undersuit).supportsBackpackPlatform();
	}

	public static boolean supportsArmorPart(ItemStack undersuit,
			ArmorPartItem.Kind kind) {
		if (undersuit == null || undersuit.isEmpty()
				|| !(undersuit.getItem() instanceof MechanicianUndersuitItem)) {
			return false;
		}
		return resolve(undersuit).supportsArmorPart(kind);
	}

	public static boolean supportsLauncher(ItemStack carrier,
			BackpackUpgradeData.LauncherType type) {
		if (carrier == null || carrier.isEmpty() || type == null
				|| type == BackpackUpgradeData.LauncherType.NONE) {
			return false;
		}
		if (carrier.getItem() instanceof MechanicianUndersuitItem) {
			return resolve(carrier).supportsLauncher(type);
		}
		return true;
	}

	public static boolean supportsMissileBox(ItemStack carrier) {
		if (carrier == null || carrier.isEmpty()) {
			return false;
		}
		if (carrier.getItem() instanceof MechanicianUndersuitItem) {
			return resolve(carrier).supportsMissileBox();
		}
		return true;
	}

	public static boolean supportsGolemCapsule(ItemStack carrier) {
		if (carrier == null || carrier.isEmpty()) {
			return false;
		}
		if (carrier.getItem() instanceof MechanicianUndersuitItem) {
			return resolve(carrier).supportsGolemCapsule();
		}
		return true;
	}

	public static boolean supportsFortressCapsule(ItemStack carrier) {
		if (carrier == null || carrier.isEmpty()) {
			return false;
		}
		if (carrier.getItem() instanceof MechanicianUndersuitItem) {
			return resolve(carrier).supportsFortressCapsule();
		}
		return true;
	}

	/**
	 * Resolves the independent backpack visual asset bundle for a suit or
	 * synthetic backpack render stack. Returns {@code null} when the profession
	 * has no dedicated backpack model/animation (suppressing fallback reuse).
	 */
	public static ProfessionBackpackVisual.AssetSpec resolveBackpackVisual(
			ItemStack carrier) {
		if (carrier == null || carrier.isEmpty()) {
			return null;
		}
		if (carrier.getItem() instanceof MechanicianUndersuitItem) {
			return resolve(carrier).resolveBackpackVisual(carrier);
		}
		NbtCompound data = carrier.getOrDefault(
				DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt();
		if (data.contains(PROFESSION_DATA_KEY)) {
			Identifier stored = Identifier.tryParse(
					data.getString(PROFESSION_DATA_KEY));
			SuitProfession matched = get(stored);
			if (matched != null) {
				return matched.resolveBackpackVisual(carrier);
			}
		}
		if (BackpackUpgradeData.canUseLauncher(carrier)) {
			return switch (BackpackUpgradeData.launcherType(carrier)) {
				case BATTLE_BANNER -> WARDEN_BANNER_BACKPACK_ASSET;
				case JUMP_THRUSTER -> STRIDER_BACKPACK_ASSET;
				case AUTO -> GUNNER_BACKPACK_ASSET;
				case SUMMON_ANTENNA -> HERALD_BACKPACK_ASSET;
				default -> null;
			};
		}
		return null;
	}
}
