package com.tk.gun.screen;

import com.tk.gun.TkGun;
import com.tk.gun.item.ArmorPartItem;
import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.item.MechanicianArmorItem;
import com.tk.gun.item.MechanicianArmorPiece;
import com.tk.gun.item.MechanicianUndersuitItem;
import com.tk.gun.item.SuitProfession;
import com.tk.gun.item.SuitProfessionRegistry;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shared client/server definition and state query for the unified armor-backpack tree. */
public enum EquipmentTreeNode {
	WARDEN_CORE("warden_core", "",
			16, 16, null, Category.WARDEN),
	WARDEN_TOTEM("warden_totem", "",
			48, 16, "warden_core", Category.WARDEN),
	WARDEN_SHOULDER("warden_shoulder", "",
			80, 16, "warden_totem", Category.WARDEN),
	WARDEN_CHARGED_SHIELD("warden_charged_shield", "",
			112, 16, "warden_shoulder", Category.WARDEN),
	WARDEN_RESERVED("warden_reserved", "",
			144, 16, "warden_charged_shield", Category.WARDEN),
	WARDEN_PASSIVE_RESERVED_2("warden_passive_reserved_2", "",
			176, 16, "warden_reserved", Category.WARDEN),
	WARDEN_PASSIVE_RESERVED_3("warden_passive_reserved_3", "",
			208, 16, "warden_passive_reserved_2", Category.WARDEN),
	WARDEN_PASSIVE_RESERVED_4("warden_passive_reserved_4", "",
			240, 16, "warden_passive_reserved_3", Category.WARDEN),
	WARDEN_BANNER("warden_banner", "",
			48, 48, "warden_totem", Category.WARDEN),
	WARDEN_IMMORTAL_LEGION("warden_immortal_legion", "",
			80, 48, "warden_banner", Category.WARDEN),
	WARDEN_CHARGED_BANNER("warden_charged_banner", "",
			112, 48, "warden_immortal_legion", Category.WARDEN),
	WARDEN_ACTIVE_RESERVED_1("warden_active_reserved_1", "",
			144, 48, "warden_charged_banner", Category.WARDEN),
	WARDEN_ACTIVE_RESERVED_2("warden_active_reserved_2", "",
			176, 48, "warden_active_reserved_1", Category.WARDEN),
	WARDEN_ACTIVE_RESERVED_3("warden_active_reserved_3", "",
			208, 48, "warden_active_reserved_2", Category.WARDEN),
	WARDEN_ACTIVE_RESERVED_4("warden_active_reserved_4", "",
			240, 48, "warden_active_reserved_3", Category.WARDEN),
	BINDER_CORE("binder_core", "",
			16, 16, null, Category.BINDER),
	BINDER_CHAIN("binder_chain", "",
			48, 16, "binder_core", Category.BINDER),
	BINDER_PAIN_LINK("binder_pain_link", "",
			80, 16, "binder_chain", Category.BINDER),
	BINDER_SOUL_BIND("binder_soul_bind", "",
			112, 16, "binder_pain_link", Category.BINDER),
	BINDER_RESERVED("binder_reserved", "",
			144, 16, "binder_soul_bind", Category.BINDER),
	BINDER_PASSIVE_RESERVED_2("binder_passive_reserved_2", "",
			176, 16, "binder_reserved", Category.BINDER),
	BINDER_PASSIVE_RESERVED_3("binder_passive_reserved_3", "",
			208, 16, "binder_passive_reserved_2", Category.BINDER),
	BINDER_PASSIVE_RESERVED_4("binder_passive_reserved_4", "",
			240, 16, "binder_passive_reserved_3", Category.BINDER),
	BINDER_ANCHOR("binder_anchor", "",
			48, 48, "binder_chain", Category.BINDER),
	BINDER_SOUL_HOOK("binder_soul_hook", "",
			80, 48, "binder_anchor", Category.BINDER),
	BINDER_SOUL_VORTEX("binder_soul_vortex", "",
			112, 48, "binder_soul_hook", Category.BINDER),
	BINDER_ACTIVE_RESERVED_1("binder_active_reserved_1", "",
			144, 48, "binder_soul_vortex", Category.BINDER),
	BINDER_ACTIVE_RESERVED_2("binder_active_reserved_2", "",
			176, 48, "binder_active_reserved_1", Category.BINDER),
	BINDER_ACTIVE_RESERVED_3("binder_active_reserved_3", "",
			208, 48, "binder_active_reserved_2", Category.BINDER),
	BINDER_ACTIVE_RESERVED_4("binder_active_reserved_4", "",
			240, 48, "binder_active_reserved_3", Category.BINDER),
	STRIDER_CORE("strider_core", "",
			16, 16, null, Category.STRIDER),
	STRIDER_LEG_BUFFER("strider_leg_buffer", "",
			48, 16, "strider_core", Category.STRIDER),
	STRIDER_JUMP_THRUST("strider_jump_thrust", "",
			80, 16, "strider_leg_buffer", Category.STRIDER),
	STRIDER_HIGH_ENERGY_ENGINE("strider_high_energy_engine", "",
			112, 16, "strider_jump_thrust", Category.STRIDER),
	STRIDER_RESERVED("strider_reserved", "",
			144, 16, "strider_high_energy_engine", Category.STRIDER),
	STRIDER_PASSIVE_RESERVED_2("strider_passive_reserved_2", "",
			176, 16, "strider_reserved", Category.STRIDER),
	STRIDER_PASSIVE_RESERVED_3("strider_passive_reserved_3", "",
			208, 16, "strider_passive_reserved_2", Category.STRIDER),
	STRIDER_PASSIVE_RESERVED_4("strider_passive_reserved_4", "",
			240, 16, "strider_passive_reserved_3", Category.STRIDER),
	STRIDER_LOCK_STRIKE("strider_lock_strike", "",
			48, 48, "strider_leg_buffer", Category.STRIDER),
	STRIDER_BARRAGE_COVERAGE("strider_barrage_coverage", "",
			80, 48, "strider_lock_strike", Category.STRIDER),
	STRIDER_FIRE_CONTROL_BARRAGE("strider_fire_control_barrage", "",
			112, 48, "strider_barrage_coverage", Category.STRIDER),
	STRIDER_ACTIVE_RESERVED_1("strider_active_reserved_1", "",
			144, 48, "strider_fire_control_barrage", Category.STRIDER),
	STRIDER_ACTIVE_RESERVED_2("strider_active_reserved_2", "",
			176, 48, "strider_active_reserved_1", Category.STRIDER),
	STRIDER_ACTIVE_RESERVED_3("strider_active_reserved_3", "",
			208, 48, "strider_active_reserved_2", Category.STRIDER),
	STRIDER_ACTIVE_RESERVED_4("strider_active_reserved_4", "",
			240, 48, "strider_active_reserved_3", Category.STRIDER),
	GUNNER_CORE("gunner_core", "",
			16, 16, null, Category.GUNNER),
	GUNNER_RADAR_PROBE("gunner_radar_probe", "",
			48, 16, "gunner_core", Category.GUNNER),
	GUNNER_SIGNAL_BOOST("gunner_signal_boost", "",
			80, 16, "gunner_radar_probe", Category.GUNNER),
	GUNNER_COMPUTE_OPT("gunner_compute_opt", "",
			112, 16, "gunner_signal_boost", Category.GUNNER),
	GUNNER_RESERVED("gunner_reserved", "",
			144, 16, "gunner_compute_opt", Category.GUNNER),
	GUNNER_PASSIVE_RESERVED_2("gunner_passive_reserved_2", "",
			176, 16, "gunner_reserved", Category.GUNNER),
	GUNNER_PASSIVE_RESERVED_3("gunner_passive_reserved_3", "",
			208, 16, "gunner_passive_reserved_2", Category.GUNNER),
	GUNNER_PASSIVE_RESERVED_4("gunner_passive_reserved_4", "",
			240, 16, "gunner_passive_reserved_3", Category.GUNNER),
	GUNNER_LAUNCHER("gunner_launcher", "",
			48, 48, "gunner_radar_probe", Category.GUNNER),
	GUNNER_ROTARY_MAG("gunner_rotary_mag", "",
			80, 48, "gunner_launcher", Category.GUNNER),
	GUNNER_EFFICIENT_RELOAD("gunner_efficient_reload", "",
			112, 48, "gunner_rotary_mag", Category.GUNNER),
	GUNNER_ACTIVE_RESERVED_1("gunner_active_reserved_1", "",
			144, 48, "gunner_efficient_reload", Category.GUNNER),
	GUNNER_ACTIVE_RESERVED_2("gunner_active_reserved_2", "",
			176, 48, "gunner_active_reserved_1", Category.GUNNER),
	GUNNER_ACTIVE_RESERVED_3("gunner_active_reserved_3", "",
			208, 48, "gunner_active_reserved_2", Category.GUNNER),
	GUNNER_ACTIVE_RESERVED_4("gunner_active_reserved_4", "",
			240, 48, "gunner_active_reserved_3", Category.GUNNER),
	HERALD_CORE("herald_core", "",
			16, 16, null, Category.HERALD),
	HERALD_ANTENNA("herald_antenna", "",
			48, 16, "herald_core", Category.HERALD),
	HERALD_ENTITY_LOCK("herald_entity_lock", "",
			80, 16, "herald_antenna", Category.HERALD),
	HERALD_RESERVED("herald_reserved", "",
			112, 16, "herald_entity_lock", Category.HERALD),
	HERALD_PASSIVE_RESERVED_2("herald_passive_reserved_2", "",
			144, 16, "herald_reserved", Category.HERALD),
	HERALD_PASSIVE_RESERVED_3("herald_passive_reserved_3", "",
			176, 16, "herald_passive_reserved_2", Category.HERALD),
	HERALD_PASSIVE_RESERVED_4("herald_passive_reserved_4", "",
			208, 16, "herald_passive_reserved_3", Category.HERALD),
	HERALD_PASSIVE_RESERVED_5("herald_passive_reserved_5", "",
			240, 16, "herald_passive_reserved_4", Category.HERALD),
	HERALD_GOLEM("herald_golem", "",
			48, 48, "herald_antenna", Category.HERALD),
	HERALD_FORTRESS("herald_fortress", "",
			80, 48, "herald_antenna", Category.HERALD),
	HERALD_ACTIVE_RESERVED_1("herald_active_reserved_1", "",
			112, 48, "herald_antenna", Category.HERALD),
	HERALD_ACTIVE_RESERVED_2("herald_active_reserved_2", "",
			144, 48, "herald_antenna", Category.HERALD),
	HERALD_ACTIVE_RESERVED_3("herald_active_reserved_3", "",
			176, 48, "herald_antenna", Category.HERALD),
	HERALD_ACTIVE_RESERVED_4("herald_active_reserved_4", "",
			208, 48, "herald_antenna", Category.HERALD),
	HERALD_ACTIVE_RESERVED_5("herald_active_reserved_5", "",
			240, 48, "herald_active_reserved_4", Category.HERALD),
	RESERVED_PROTOCOL("reserved_protocol", "",
			16, 16, null, Category.RESERVED),
	BACKPACK_PORTABLE("backpack_portable", "portable_launcher",
			40, 12, "backpack_root", Category.BACKPACK),
	BACKPACK_AUTO("backpack_auto", "auto_portable_launcher",
			58, 12, "backpack_root", Category.BACKPACK),
	BACKPACK_ANTENNA("backpack_antenna", "summon_antenna",
			22, 31, "backpack_root", Category.BACKPACK),
	BACKPACK_GOLEM("backpack_golem", "golem_dispatch_capsule",
			40, 31, "backpack_antenna", Category.BACKPACK),
	BACKPACK_FORTRESS("backpack_fortress", "fortress_dispatch_capsule",
			58, 31, "backpack_antenna", Category.BACKPACK);

	public enum Category {
		ARMOR,
		BACKPACK,
		WARDEN,
		BINDER,
		STRIDER,
		GUNNER,
		HERALD,
		RESERVED
	}

	public enum SkillRole {
		CORE,
		PREREQUISITE,
		PASSIVE,
		ACTIVE,
		RESERVED,
		MODULE
	}

	public enum InstallationState {
		ACTIVE,
		READY,
		MISSING_PARENT,
		MISSING_RECEIVER,
		MISSING_ITEM
	}

	public record ArmorDisplay(
			ItemStack undersuit,
			ItemStack chest,
			ItemStack legs,
			ItemStack feet,
			ItemStack backpack) {
		public static ArmorDisplay from(PlayerEntity player) {
			return new ArmorDisplay(
					player.getEquippedStack(EquipmentSlot.HEAD),
					ArmorUpgradeData.equippedChestplate(player),
					player.getEquippedStack(EquipmentSlot.LEGS),
					player.getEquippedStack(EquipmentSlot.FEET),
					BackpackPlatform.stack(player));
		}

		public SuitProfession profession() {
			return SuitProfessionRegistry.resolve(undersuit);
		}

		public boolean isFullSet() {
			return undersuit.getItem() instanceof MechanicianUndersuitItem
					&& chest.getItem() instanceof MechanicianArmorItem chestArmor
					&& chestArmor.piece() == MechanicianArmorPiece.CHESTPLATE
					&& legs.getItem() instanceof MechanicianArmorItem legsArmor
					&& legsArmor.piece() == MechanicianArmorPiece.LEGGINGS
					&& feet.getItem() instanceof MechanicianArmorItem feetArmor
					&& feetArmor.piece() == MechanicianArmorPiece.BOOTS;
		}
	}

	private static final Map<String, EquipmentTreeNode> BY_ID = new HashMap<>();

	static {
		for (EquipmentTreeNode node : values()) {
			BY_ID.put(node.id, node);
		}
	}

	private final String id;
	private final String itemPath;
	private final int cellX;
	private final int cellY;
	private final String parentId;
	private final Category category;
	private Item cachedItem;

	EquipmentTreeNode(String id, String itemPath, int cellX, int cellY,
			String parentId, Category category) {
		this.id = id;
		this.itemPath = itemPath;
		this.cellX = cellX;
		this.cellY = cellY;
		this.parentId = parentId;
		this.category = category;
	}

	public String id() {
		return id;
	}

	public String itemPath() {
		return itemPath;
	}

	public int cellX() {
		return cellX;
	}

	public int cellY() {
		return cellY;
	}

	public Category category() {
		return category;
	}

	public SkillRole skillRole() {
		return switch (this) {
			case WARDEN_CORE, BINDER_CORE, STRIDER_CORE, GUNNER_CORE,
					HERALD_CORE -> SkillRole.CORE;
			case WARDEN_TOTEM -> SkillRole.PREREQUISITE;
			case WARDEN_SHOULDER, WARDEN_CHARGED_SHIELD,
					STRIDER_LEG_BUFFER, STRIDER_JUMP_THRUST,
					STRIDER_HIGH_ENERGY_ENGINE,
					BINDER_CHAIN, BINDER_PAIN_LINK, BINDER_SOUL_BIND,
					GUNNER_RADAR_PROBE, GUNNER_SIGNAL_BOOST,
					GUNNER_COMPUTE_OPT,
					HERALD_ANTENNA, HERALD_ENTITY_LOCK ->
					SkillRole.PASSIVE;
			case WARDEN_BANNER, WARDEN_IMMORTAL_LEGION, WARDEN_CHARGED_BANNER,
					STRIDER_LOCK_STRIKE, STRIDER_BARRAGE_COVERAGE,
					STRIDER_FIRE_CONTROL_BARRAGE,
					BINDER_ANCHOR, BINDER_SOUL_HOOK, BINDER_SOUL_VORTEX,
					GUNNER_LAUNCHER, GUNNER_ROTARY_MAG,
					GUNNER_EFFICIENT_RELOAD,
					HERALD_GOLEM, HERALD_FORTRESS ->
					SkillRole.ACTIVE;
			case WARDEN_RESERVED, WARDEN_PASSIVE_RESERVED_2,
					WARDEN_PASSIVE_RESERVED_3, WARDEN_PASSIVE_RESERVED_4,
					WARDEN_ACTIVE_RESERVED_1, WARDEN_ACTIVE_RESERVED_2,
					WARDEN_ACTIVE_RESERVED_3, WARDEN_ACTIVE_RESERVED_4,
					STRIDER_RESERVED, STRIDER_PASSIVE_RESERVED_2,
					STRIDER_PASSIVE_RESERVED_3, STRIDER_PASSIVE_RESERVED_4,
					STRIDER_ACTIVE_RESERVED_1, STRIDER_ACTIVE_RESERVED_2,
					STRIDER_ACTIVE_RESERVED_3, STRIDER_ACTIVE_RESERVED_4,
					BINDER_RESERVED, BINDER_PASSIVE_RESERVED_2,
					BINDER_PASSIVE_RESERVED_3, BINDER_PASSIVE_RESERVED_4,
					BINDER_ACTIVE_RESERVED_1, BINDER_ACTIVE_RESERVED_2,
					BINDER_ACTIVE_RESERVED_3, BINDER_ACTIVE_RESERVED_4,
					GUNNER_RESERVED, GUNNER_PASSIVE_RESERVED_2,
					GUNNER_PASSIVE_RESERVED_3, GUNNER_PASSIVE_RESERVED_4,
					GUNNER_ACTIVE_RESERVED_1, GUNNER_ACTIVE_RESERVED_2,
					GUNNER_ACTIVE_RESERVED_3, GUNNER_ACTIVE_RESERVED_4,
					HERALD_RESERVED, HERALD_PASSIVE_RESERVED_2,
					HERALD_PASSIVE_RESERVED_3, HERALD_PASSIVE_RESERVED_4,
					HERALD_PASSIVE_RESERVED_5,
					HERALD_ACTIVE_RESERVED_1, HERALD_ACTIVE_RESERVED_2,
					HERALD_ACTIVE_RESERVED_3, HERALD_ACTIVE_RESERVED_4,
					HERALD_ACTIVE_RESERVED_5,
					RESERVED_PROTOCOL ->
					SkillRole.RESERVED;
			default -> SkillRole.MODULE;
		};
	}

	public boolean isCoreNode() {
		return skillRole() == SkillRole.CORE;
	}

	public boolean isReservedNode() {
		return skillRole() == SkillRole.RESERVED;
	}

	public boolean usesWardenSkillTree() {
		return category == Category.WARDEN
				&& !isCoreNode()
				&& !isReservedNode();
	}

	public boolean usesStriderSkillTree() {
		return category == Category.STRIDER
				&& !isCoreNode()
				&& !isReservedNode();
	}

	public boolean usesBinderSkillTree() {
		return category == Category.BINDER
				&& !isCoreNode()
				&& !isReservedNode();
	}

	public boolean usesGunnerSkillTree() {
		return category == Category.GUNNER
				&& !isCoreNode()
				&& !isReservedNode();
	}

	public boolean usesHeraldSkillTree() {
		return category == Category.HERALD
				&& !isCoreNode()
				&& !isReservedNode();
	}

	/**
	 * True for reworked skill trees (all 5 professions) that unlock/clear nodes
	 * via {@link SkillUnlockRequirement} instead of consuming module items.
	 */
	public boolean usesSkillUnlockPolicy() {
		return usesWardenSkillTree()
				|| usesStriderSkillTree()
				|| usesBinderSkillTree()
				|| usesGunnerSkillTree()
				|| usesHeraldSkillTree();
	}

	/**
	 * True when the skill tree background texture already contains this node's
	 * icon art instead of drawing an item stack.
	 */
	public boolean usesBakedTreeIcon() {
		return category == Category.WARDEN
				|| category == Category.STRIDER
				|| category == Category.BINDER
				|| category == Category.GUNNER
				|| category == Category.HERALD
				|| isCoreNode();
	}

	public ArmorUpgradeData.WardenSkill wardenSkill() {
		return switch (this) {
			case WARDEN_TOTEM -> ArmorUpgradeData.WardenSkill.TOTEM;
			case WARDEN_SHOULDER -> ArmorUpgradeData.WardenSkill.SHOULDER;
			case WARDEN_CHARGED_SHIELD ->
					ArmorUpgradeData.WardenSkill.CHARGED_SHIELD;
			case WARDEN_BANNER -> ArmorUpgradeData.WardenSkill.BANNER;
			case WARDEN_IMMORTAL_LEGION ->
					ArmorUpgradeData.WardenSkill.IMMORTAL_LEGION;
			case WARDEN_CHARGED_BANNER ->
					ArmorUpgradeData.WardenSkill.CHARGED_BANNER;
			default -> null;
		};
	}

	public ArmorUpgradeData.StriderSkill striderSkill() {
		return switch (this) {
			case STRIDER_LEG_BUFFER -> ArmorUpgradeData.StriderSkill.LEG_BUFFER;
			case STRIDER_JUMP_THRUST ->
					ArmorUpgradeData.StriderSkill.JUMP_THRUST;
			case STRIDER_HIGH_ENERGY_ENGINE ->
					ArmorUpgradeData.StriderSkill.HIGH_ENERGY_ENGINE;
			case STRIDER_LOCK_STRIKE ->
					ArmorUpgradeData.StriderSkill.LOCK_STRIKE;
			case STRIDER_BARRAGE_COVERAGE ->
					ArmorUpgradeData.StriderSkill.BARRAGE_COVERAGE;
			case STRIDER_FIRE_CONTROL_BARRAGE ->
					ArmorUpgradeData.StriderSkill.FIRE_CONTROL_BARRAGE;
			default -> null;
		};
	}

	public ArmorUpgradeData.BinderSkill binderSkill() {
		return switch (this) {
			case BINDER_CHAIN -> ArmorUpgradeData.BinderSkill.SOUL_CHAIN;
			case BINDER_PAIN_LINK -> ArmorUpgradeData.BinderSkill.PAIN_LINK;
			case BINDER_SOUL_BIND -> ArmorUpgradeData.BinderSkill.SOUL_BIND;
			case BINDER_ANCHOR -> ArmorUpgradeData.BinderSkill.SOUL_ANCHOR;
			case BINDER_SOUL_HOOK -> ArmorUpgradeData.BinderSkill.SOUL_HOOK;
			case BINDER_SOUL_VORTEX -> ArmorUpgradeData.BinderSkill.SOUL_VORTEX;
			default -> null;
		};
	}

	public ArmorUpgradeData.GunnerSkill gunnerSkill() {
		return switch (this) {
			case GUNNER_RADAR_PROBE ->
					ArmorUpgradeData.GunnerSkill.RADAR_PROBE;
			case GUNNER_SIGNAL_BOOST ->
					ArmorUpgradeData.GunnerSkill.SIGNAL_BOOST;
			case GUNNER_COMPUTE_OPT ->
					ArmorUpgradeData.GunnerSkill.COMPUTE_OPTIMIZATION;
			case GUNNER_LAUNCHER ->
					ArmorUpgradeData.GunnerSkill.LAUNCHER;
			case GUNNER_ROTARY_MAG ->
					ArmorUpgradeData.GunnerSkill.ROTARY_MAGAZINE;
			case GUNNER_EFFICIENT_RELOAD ->
					ArmorUpgradeData.GunnerSkill.EFFICIENT_RELOAD;
			default -> null;
		};
	}

	public ArmorUpgradeData.HeraldSkill heraldSkill() {
		return switch (this) {
			case HERALD_ANTENNA ->
					ArmorUpgradeData.HeraldSkill.SUMMON_ANTENNA;
			case HERALD_ENTITY_LOCK ->
					ArmorUpgradeData.HeraldSkill.ENTITY_LOCK;
			case HERALD_GOLEM ->
					ArmorUpgradeData.HeraldSkill.DISPATCH_GOLEM;
			case HERALD_FORTRESS ->
					ArmorUpgradeData.HeraldSkill.DISPATCH_FORTRESS;
			default -> null;
		};
	}

	public SkillUnlockRequirement unlockRequirement() {
		return SkillUnlockRequirement.forNode(this);
	}

	public EquipmentTreeNode parent() {
		return parentId == null ? null : BY_ID.get(parentId);
	}

	public boolean isDisplayedInProfession(SuitProfession profession) {
		return profession != null && category == profession.treeCategory();
	}

	public static List<EquipmentTreeNode> nodesFor(SuitProfession profession) {
		List<EquipmentTreeNode> result = new ArrayList<>();
		if (profession == null) {
			return result;
		}
		for (EquipmentTreeNode node : values()) {
			if (node.isDisplayedInProfession(profession)) {
				result.add(node);
			}
		}
		return result;
	}

	public boolean isDisplayedInActiveTree() {
		return isDisplayedInProfession(SuitProfessionRegistry.WARDEN);
	}

	public boolean usesInventoryItem() {
		return unlockRequirement().usesInventoryItem()
				&& itemPath != null
				&& !itemPath.isEmpty();
	}

	public ItemStack iconStack() {
		if (itemPath == null || itemPath.isEmpty()) {
			return ItemStack.EMPTY;
		}
		Item item = cachedItem;
		if (item == null) {
			item = Registries.ITEM.get(TkGun.id(itemPath));
			if (item != Items.AIR) {
				cachedItem = item;
			}
		}
		return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
	}

	public Text displayName() {
		if (isReservedNode()) {
			return Text.translatable(
					"equipment_tree.mechaniciancombat.reserved_title");
		}
		if (isCoreNode()) {
			return Text.translatable(
					"equipment_tree.mechaniciancombat.role.core");
		}
		ItemStack stack = iconStack();
		return stack.isEmpty()
				? Text.translatable(translationKey())
				: stack.getName();
	}

	public String translationKey() {
		return "equipment_tree.mechaniciancombat."
				+ id.toLowerCase(Locale.ROOT);
	}

	public String descriptionKey() {
		if (isReservedNode() && category == Category.WARDEN) {
			return "equipment_tree.mechaniciancombat.desc.warden_reserved";
		}
		if (isReservedNode() && category == Category.STRIDER) {
			return "equipment_tree.mechaniciancombat.desc.strider_reserved";
		}
		if (isReservedNode() && category == Category.BINDER) {
			return "equipment_tree.mechaniciancombat.desc.binder_reserved";
		}
		if (isReservedNode() && category == Category.GUNNER) {
			return "equipment_tree.mechaniciancombat.desc.gunner_reserved";
		}
		if (isReservedNode() && category == Category.HERALD) {
			return "equipment_tree.mechaniciancombat.desc.herald_reserved";
		}
		return "equipment_tree.mechaniciancombat.desc."
				+ id.toLowerCase(Locale.ROOT);
	}

	public List<EquipmentTreeNode> activeChildren(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		List<EquipmentTreeNode> result = new ArrayList<>();
		for (EquipmentTreeNode candidate : values()) {
			if (candidate.category == this.category
					&& candidate.parent() == this
					&& candidate.isActive(player, armorDisplay)) {
				result.add(candidate);
			}
		}
		return result;
	}

	public List<EquipmentTreeNode> activeDescendants(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		List<EquipmentTreeNode> result = new ArrayList<>();
		collectActiveDescendants(player, armorDisplay, result);
		return result;
	}

	private void collectActiveDescendants(PlayerEntity player,
			ArmorDisplay armorDisplay, List<EquipmentTreeNode> out) {
		for (EquipmentTreeNode candidate : values()) {
			if (candidate.category == this.category
					&& candidate.parent() == this
					&& candidate.isActive(player, armorDisplay)
					&& !out.contains(candidate)) {
				out.add(candidate);
				candidate.collectActiveDescendants(player, armorDisplay, out);
			}
		}
	}

	public boolean parentActive(PlayerEntity player) {
		return parentActive(player, ArmorDisplay.from(player));
	}

	public boolean parentActive(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		EquipmentTreeNode parent = parent();
		return parent == null || parent.isActive(player, armorDisplay);
	}

	public boolean isInstallable(PlayerEntity player) {
		return installationState(player) == InstallationState.READY;
	}

	public InstallationState installationState(PlayerEntity player) {
		return installationState(player, ArmorDisplay.from(player));
	}

	public InstallationState installationState(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		if (isActive(player, armorDisplay)) {
			return InstallationState.ACTIVE;
		}
		if (!parentActive(player, armorDisplay)) {
			return InstallationState.MISSING_PARENT;
		}
		if (!hasReceiver(player, armorDisplay)) {
			return InstallationState.MISSING_RECEIVER;
		}
		return unlockRequirement().canUnlock(player, this, armorDisplay).allowed()
				? InstallationState.READY
				: InstallationState.MISSING_ITEM;
	}

	public int inventoryCount(PlayerEntity player) {
		if (!usesInventoryItem()) {
			return 0;
		}
		ItemStack required = iconStack();
		if (required.isEmpty()) {
			return 0;
		}
		int count = 0;
		for (int slot = 0; slot < player.getInventory().size(); slot++) {
			ItemStack stack = player.getInventory().getStack(slot);
			if (!stack.isEmpty()
					&& ItemStack.areItemsEqual(stack, required)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	public String receiverRequirementKey() {
		return switch (this) {
			case WARDEN_CORE, WARDEN_BANNER, WARDEN_IMMORTAL_LEGION,
					WARDEN_CHARGED_BANNER, BINDER_CORE,
					STRIDER_CORE, STRIDER_JUMP_THRUST,
					STRIDER_HIGH_ENERGY_ENGINE, STRIDER_LOCK_STRIKE,
					STRIDER_BARRAGE_COVERAGE, STRIDER_FIRE_CONTROL_BARRAGE,
					GUNNER_CORE, GUNNER_RADAR_PROBE, GUNNER_SIGNAL_BOOST,
					GUNNER_COMPUTE_OPT, GUNNER_LAUNCHER, GUNNER_ROTARY_MAG,
					GUNNER_EFFICIENT_RELOAD,
					HERALD_CORE, HERALD_ANTENNA, HERALD_ENTITY_LOCK,
					HERALD_GOLEM, HERALD_FORTRESS ->
					"message.mechaniciancombat.equipment_tree.warden_core_missing";
			case WARDEN_TOTEM, WARDEN_SHOULDER, WARDEN_CHARGED_SHIELD,
					STRIDER_LEG_BUFFER,
					BINDER_CHAIN, BINDER_PAIN_LINK, BINDER_SOUL_BIND,
					BINDER_ANCHOR, BINDER_SOUL_HOOK, BINDER_SOUL_VORTEX ->
					"message.mechaniciancombat.equipment_tree.armor_missing";
			case WARDEN_RESERVED, WARDEN_PASSIVE_RESERVED_2,
					WARDEN_PASSIVE_RESERVED_3, WARDEN_PASSIVE_RESERVED_4,
					WARDEN_ACTIVE_RESERVED_1, WARDEN_ACTIVE_RESERVED_2,
					WARDEN_ACTIVE_RESERVED_3, WARDEN_ACTIVE_RESERVED_4,
					STRIDER_RESERVED, STRIDER_PASSIVE_RESERVED_2,
					STRIDER_PASSIVE_RESERVED_3, STRIDER_PASSIVE_RESERVED_4,
					STRIDER_ACTIVE_RESERVED_1, STRIDER_ACTIVE_RESERVED_2,
					STRIDER_ACTIVE_RESERVED_3, STRIDER_ACTIVE_RESERVED_4,
					BINDER_RESERVED, BINDER_PASSIVE_RESERVED_2,
					BINDER_PASSIVE_RESERVED_3, BINDER_PASSIVE_RESERVED_4,
					BINDER_ACTIVE_RESERVED_1, BINDER_ACTIVE_RESERVED_2,
					BINDER_ACTIVE_RESERVED_3, BINDER_ACTIVE_RESERVED_4,
					GUNNER_RESERVED, GUNNER_PASSIVE_RESERVED_2,
					GUNNER_PASSIVE_RESERVED_3, GUNNER_PASSIVE_RESERVED_4,
					GUNNER_ACTIVE_RESERVED_1, GUNNER_ACTIVE_RESERVED_2,
					GUNNER_ACTIVE_RESERVED_3, GUNNER_ACTIVE_RESERVED_4,
					HERALD_RESERVED, HERALD_PASSIVE_RESERVED_2,
					HERALD_PASSIVE_RESERVED_3, HERALD_PASSIVE_RESERVED_4,
					HERALD_PASSIVE_RESERVED_5,
					HERALD_ACTIVE_RESERVED_1, HERALD_ACTIVE_RESERVED_2,
					HERALD_ACTIVE_RESERVED_3, HERALD_ACTIVE_RESERVED_4,
					HERALD_ACTIVE_RESERVED_5,
					RESERVED_PROTOCOL ->
					"equipment_tree.mechaniciancombat.reserved";
			default ->
					"equipment_tree.mechaniciancombat.missing_receiver";
		};
	}

	private boolean hasReceiver(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		return switch (this) {
			case WARDEN_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case WARDEN_TOTEM, WARDEN_SHOULDER, WARDEN_CHARGED_SHIELD ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit());
			case WARDEN_BANNER, WARDEN_IMMORTAL_LEGION, WARDEN_CHARGED_BANNER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case BINDER_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case BINDER_CHAIN, BINDER_PAIN_LINK, BINDER_SOUL_BIND,
					BINDER_ANCHOR, BINDER_SOUL_HOOK, BINDER_SOUL_VORTEX ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit());
			case STRIDER_CORE, STRIDER_JUMP_THRUST,
					STRIDER_HIGH_ENERGY_ENGINE, STRIDER_LOCK_STRIKE,
					STRIDER_BARRAGE_COVERAGE, STRIDER_FIRE_CONTROL_BARRAGE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case STRIDER_LEG_BUFFER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit());
			case GUNNER_CORE, GUNNER_RADAR_PROBE, GUNNER_SIGNAL_BOOST,
					GUNNER_COMPUTE_OPT, GUNNER_LAUNCHER, GUNNER_ROTARY_MAG,
					GUNNER_EFFICIENT_RELOAD ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case HERALD_CORE, HERALD_ANTENNA, HERALD_ENTITY_LOCK,
					HERALD_GOLEM, HERALD_FORTRESS ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.isCarrier(
									armorDisplay.backpack());
			case WARDEN_RESERVED, WARDEN_PASSIVE_RESERVED_2,
					WARDEN_PASSIVE_RESERVED_3, WARDEN_PASSIVE_RESERVED_4,
					WARDEN_ACTIVE_RESERVED_1, WARDEN_ACTIVE_RESERVED_2,
					WARDEN_ACTIVE_RESERVED_3, WARDEN_ACTIVE_RESERVED_4,
					STRIDER_RESERVED, STRIDER_PASSIVE_RESERVED_2,
					STRIDER_PASSIVE_RESERVED_3, STRIDER_PASSIVE_RESERVED_4,
					STRIDER_ACTIVE_RESERVED_1, STRIDER_ACTIVE_RESERVED_2,
					STRIDER_ACTIVE_RESERVED_3, STRIDER_ACTIVE_RESERVED_4,
					BINDER_RESERVED, BINDER_PASSIVE_RESERVED_2,
					BINDER_PASSIVE_RESERVED_3, BINDER_PASSIVE_RESERVED_4,
					BINDER_ACTIVE_RESERVED_1, BINDER_ACTIVE_RESERVED_2,
					BINDER_ACTIVE_RESERVED_3, BINDER_ACTIVE_RESERVED_4,
					GUNNER_RESERVED, GUNNER_PASSIVE_RESERVED_2,
					GUNNER_PASSIVE_RESERVED_3, GUNNER_PASSIVE_RESERVED_4,
					GUNNER_ACTIVE_RESERVED_1, GUNNER_ACTIVE_RESERVED_2,
					GUNNER_ACTIVE_RESERVED_3, GUNNER_ACTIVE_RESERVED_4,
					HERALD_RESERVED, HERALD_PASSIVE_RESERVED_2,
					HERALD_PASSIVE_RESERVED_3, HERALD_PASSIVE_RESERVED_4,
					HERALD_PASSIVE_RESERVED_5,
					HERALD_ACTIVE_RESERVED_1, HERALD_ACTIVE_RESERVED_2,
					HERALD_ACTIVE_RESERVED_3, HERALD_ACTIVE_RESERVED_4,
					HERALD_ACTIVE_RESERVED_5,
					RESERVED_PROTOCOL -> false;
			default -> true;
		};
	}

	public boolean isActive(PlayerEntity player) {
		return isActive(player, ArmorDisplay.from(player));
	}

	public boolean isActive(PlayerEntity player,
			ArmorDisplay armorDisplay) {
		ItemStack backpack = armorDisplay.backpack();
		return switch (this) {
			case WARDEN_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.hasCore(backpack);
			case WARDEN_TOTEM ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.TOTEM);
			case WARDEN_SHOULDER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.SHOULDER);
			case WARDEN_CHARGED_SHIELD ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.CHARGED_SHIELD);
			case WARDEN_BANNER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.launcherType(backpack)
									== BackpackUpgradeData.LauncherType.BATTLE_BANNER
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.BANNER);
			case WARDEN_IMMORTAL_LEGION ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.IMMORTAL_LEGION);
			case WARDEN_CHARGED_BANNER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isWarden(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasWardenSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.WardenSkill.CHARGED_BANNER);
			case BINDER_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.hasCore(backpack);
			case BINDER_CHAIN ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.SOUL_CHAIN);
			case BINDER_PAIN_LINK ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.PAIN_LINK);
			case BINDER_SOUL_BIND ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.SOUL_BIND);
			case BINDER_ANCHOR ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.SOUL_ANCHOR);
			case BINDER_SOUL_HOOK ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.SOUL_HOOK);
			case BINDER_SOUL_VORTEX ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isBinder(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasBinderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.BinderSkill.SOUL_VORTEX);
			case STRIDER_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.hasCore(backpack);
			case STRIDER_LEG_BUFFER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.LEG_BUFFER);
			case STRIDER_JUMP_THRUST ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.JUMP_THRUST);
			case STRIDER_HIGH_ENERGY_ENGINE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.HIGH_ENERGY_ENGINE);
			case STRIDER_LOCK_STRIKE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.LOCK_STRIKE);
			case STRIDER_BARRAGE_COVERAGE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.BARRAGE_COVERAGE);
			case STRIDER_FIRE_CONTROL_BARRAGE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isStrider(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasStriderSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.StriderSkill.FIRE_CONTROL_BARRAGE);
			case GUNNER_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.hasCore(backpack);
			case GUNNER_RADAR_PROBE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.RADAR_PROBE);
			case GUNNER_SIGNAL_BOOST ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.SIGNAL_BOOST);
			case GUNNER_COMPUTE_OPT ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.COMPUTE_OPTIMIZATION);
			case GUNNER_LAUNCHER ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.LAUNCHER);
			case GUNNER_ROTARY_MAG ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.ROTARY_MAGAZINE);
			case GUNNER_EFFICIENT_RELOAD ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isGunner(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasGunnerSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.GunnerSkill.EFFICIENT_RELOAD);
			case HERALD_CORE ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& BackpackUpgradeData.hasCore(backpack);
			case HERALD_ANTENNA ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasHeraldSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.HeraldSkill.SUMMON_ANTENNA);
			case HERALD_ENTITY_LOCK ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasHeraldSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.HeraldSkill.ENTITY_LOCK);
			case HERALD_GOLEM ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasHeraldSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.HeraldSkill.DISPATCH_GOLEM);
			case HERALD_FORTRESS ->
					armorDisplay.isFullSet()
							&& SuitProfessionRegistry.isHerald(
									armorDisplay.undersuit())
							&& ArmorUpgradeData.hasHeraldSkill(
									armorDisplay.undersuit(),
									ArmorUpgradeData.HeraldSkill.DISPATCH_FORTRESS);
			case WARDEN_RESERVED, WARDEN_PASSIVE_RESERVED_2,
					WARDEN_PASSIVE_RESERVED_3, WARDEN_PASSIVE_RESERVED_4,
					WARDEN_ACTIVE_RESERVED_1, WARDEN_ACTIVE_RESERVED_2,
					WARDEN_ACTIVE_RESERVED_3, WARDEN_ACTIVE_RESERVED_4,
					STRIDER_RESERVED, STRIDER_PASSIVE_RESERVED_2,
					STRIDER_PASSIVE_RESERVED_3, STRIDER_PASSIVE_RESERVED_4,
					STRIDER_ACTIVE_RESERVED_1, STRIDER_ACTIVE_RESERVED_2,
					STRIDER_ACTIVE_RESERVED_3, STRIDER_ACTIVE_RESERVED_4,
					BINDER_RESERVED, BINDER_PASSIVE_RESERVED_2,
					BINDER_PASSIVE_RESERVED_3, BINDER_PASSIVE_RESERVED_4,
					BINDER_ACTIVE_RESERVED_1, BINDER_ACTIVE_RESERVED_2,
					BINDER_ACTIVE_RESERVED_3, BINDER_ACTIVE_RESERVED_4,
					GUNNER_RESERVED, GUNNER_PASSIVE_RESERVED_2,
					GUNNER_PASSIVE_RESERVED_3, GUNNER_PASSIVE_RESERVED_4,
					GUNNER_ACTIVE_RESERVED_1, GUNNER_ACTIVE_RESERVED_2,
					GUNNER_ACTIVE_RESERVED_3, GUNNER_ACTIVE_RESERVED_4,
					HERALD_RESERVED, HERALD_PASSIVE_RESERVED_2,
					HERALD_PASSIVE_RESERVED_3, HERALD_PASSIVE_RESERVED_4,
					HERALD_PASSIVE_RESERVED_5,
					HERALD_ACTIVE_RESERVED_1, HERALD_ACTIVE_RESERVED_2,
					HERALD_ACTIVE_RESERVED_3, HERALD_ACTIVE_RESERVED_4,
					HERALD_ACTIVE_RESERVED_5,
					RESERVED_PROTOCOL -> false;
			case BACKPACK_PORTABLE ->
					BackpackUpgradeData.launcherType(backpack)
							== BackpackUpgradeData.LauncherType.PORTABLE;
			case BACKPACK_AUTO ->
					BackpackUpgradeData.launcherType(backpack)
							== BackpackUpgradeData.LauncherType.AUTO;
			case BACKPACK_ANTENNA ->
					BackpackUpgradeData.launcherType(backpack)
							== BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
			case BACKPACK_GOLEM ->
					BackpackUpgradeData.hasGolemCapsule(backpack);
			case BACKPACK_FORTRESS ->
					BackpackUpgradeData.hasFortressCapsule(backpack);
		};
	}

	public static EquipmentTreeNode fromId(String id) {
		return BY_ID.get(id);
	}
}
