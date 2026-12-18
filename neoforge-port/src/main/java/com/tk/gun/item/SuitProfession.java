package com.tk.gun.item;

import com.tk.gun.screen.EquipmentTreeNode;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable metadata describing a Mechanician undersuit profession protocol.
 *
 * <p>Each undersuit item binds to one profession definition, which owns its
 * skill-tree category, tree background texture, intrinsic energy core rule,
 * backpack platform support, and allowed suit armor module kinds.</p>
 */
public final class SuitProfession {
	private final Identifier id;
	private final String nameKey;
	private final String descriptionKey;
	private final EquipmentTreeNode.Category treeCategory;
	private final Identifier treeTexture;
	private final boolean intrinsicBackpackCore;
	private final boolean supportsBackpackPlatform;
	private final Set<ArmorPartItem.Kind> supportedArmorParts;
	private final Set<BackpackUpgradeData.LauncherType> supportedLaunchers;
	private final boolean supportsMissileBox;
	private final boolean supportsGolemCapsule;
	private final boolean supportsFortressCapsule;
	private final ProfessionBackpackVisual backpackVisual;

	public SuitProfession(
			Identifier id,
			String nameKey,
			String descriptionKey,
			EquipmentTreeNode.Category treeCategory,
			Identifier treeTexture,
			boolean intrinsicBackpackCore,
			boolean supportsBackpackPlatform,
			Set<ArmorPartItem.Kind> supportedArmorParts,
			Set<BackpackUpgradeData.LauncherType> supportedLaunchers,
			boolean supportsMissileBox,
			boolean supportsGolemCapsule,
			boolean supportsFortressCapsule) {
		this(id, nameKey, descriptionKey, treeCategory, treeTexture,
				intrinsicBackpackCore, supportsBackpackPlatform,
				supportedArmorParts, supportedLaunchers,
				supportsMissileBox, supportsGolemCapsule,
				supportsFortressCapsule, ProfessionBackpackVisual.NONE);
	}

	public SuitProfession(
			Identifier id,
			String nameKey,
			String descriptionKey,
			EquipmentTreeNode.Category treeCategory,
			Identifier treeTexture,
			boolean intrinsicBackpackCore,
			boolean supportsBackpackPlatform,
			Set<ArmorPartItem.Kind> supportedArmorParts,
			Set<BackpackUpgradeData.LauncherType> supportedLaunchers,
			boolean supportsMissileBox,
			boolean supportsGolemCapsule,
			boolean supportsFortressCapsule,
			ProfessionBackpackVisual backpackVisual) {
		this.id = Objects.requireNonNull(id, "id");
		this.nameKey = Objects.requireNonNull(nameKey, "nameKey");
		this.descriptionKey = Objects.requireNonNull(descriptionKey, "descriptionKey");
		this.treeCategory = Objects.requireNonNull(treeCategory, "treeCategory");
		this.treeTexture = Objects.requireNonNull(treeTexture, "treeTexture");
		this.intrinsicBackpackCore = intrinsicBackpackCore;
		this.supportsBackpackPlatform = supportsBackpackPlatform;
		this.supportedArmorParts = supportedArmorParts == null || supportedArmorParts.isEmpty()
				? Collections.emptySet()
				: Collections.unmodifiableSet(EnumSet.copyOf(supportedArmorParts));
		this.supportedLaunchers = supportedLaunchers == null || supportedLaunchers.isEmpty()
				? Collections.emptySet()
				: Collections.unmodifiableSet(EnumSet.copyOf(supportedLaunchers));
		this.supportsMissileBox = supportsMissileBox;
		this.supportsGolemCapsule = supportsGolemCapsule;
		this.supportsFortressCapsule = supportsFortressCapsule;
		this.backpackVisual = backpackVisual == null
				? ProfessionBackpackVisual.NONE : backpackVisual;
	}

	public Identifier id() {
		return id;
	}

	public String nameKey() {
		return nameKey;
	}

	public String descriptionKey() {
		return descriptionKey;
	}

	public Text displayName() {
		return Text.translatable(nameKey);
	}

	public Text description() {
		return Text.translatable(descriptionKey);
	}

	public EquipmentTreeNode.Category treeCategory() {
		return treeCategory;
	}

	public Identifier treeTexture() {
		return treeTexture;
	}

	public boolean intrinsicBackpackCore() {
		return intrinsicBackpackCore;
	}

	public boolean supportsBackpackPlatform() {
		return supportsBackpackPlatform;
	}

	public boolean supportsArmorPart(ArmorPartItem.Kind kind) {
		return kind != null && supportedArmorParts.contains(kind);
	}

	public Set<ArmorPartItem.Kind> supportedArmorParts() {
		return supportedArmorParts;
	}

	public boolean supportsLauncher(BackpackUpgradeData.LauncherType type) {
		return type != null && supportedLaunchers.contains(type);
	}

	public Set<BackpackUpgradeData.LauncherType> supportedLaunchers() {
		return supportedLaunchers;
	}

	public boolean supportsMissileBox() {
		return supportsMissileBox;
	}

	public boolean supportsGolemCapsule() {
		return supportsGolemCapsule;
	}

	public boolean supportsFortressCapsule() {
		return supportsFortressCapsule;
	}

	public ProfessionBackpackVisual backpackVisual() {
		return backpackVisual;
	}

	public ProfessionBackpackVisual.AssetSpec resolveBackpackVisual(
			net.minecraft.item.ItemStack backpackStack) {
		return backpackVisual.resolve(backpackStack);
	}
}
