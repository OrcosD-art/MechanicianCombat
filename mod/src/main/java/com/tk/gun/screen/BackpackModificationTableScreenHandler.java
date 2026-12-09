package com.tk.gun.screen;

import com.tk.gun.TkGunServer;
import com.tk.gun.block.ArmorDressingStationBlockEntity;
import com.tk.gun.block.BackpackWorkstationBinding;
import com.tk.gun.block.BackpackWorkstationStorage;
import com.tk.gun.item.BackpackPartItem;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.CombatBackpackItem;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.Arrays;

/**
 * Persistent backpack component installer.
 *
 * <p>The backpack remains in the right-hand slot. The upper-left component slot
 * accepts only a core, the upper-right accepts one swappable launcher/thruster
 * module, and the lower two slots remain reserved. Closing the screen never
 * returns the backpack to the player.</p>
 */
public final class BackpackModificationTableScreenHandler extends ScreenHandler {
	public static final int BACKPACK_SLOT_X = 152;
	public static final int BACKPACK_SLOT_Y = 66;
	public static final int BACKPACK_SLOT_INDEX =
			BackpackWorkstationStorage.BACKPACK_SLOT;
	public static final int FIRST_PART_SLOT_INDEX = 1;
	public static final int PLAYER_SLOT_START = 5;
	public static final int HOTBAR_SLOT_START = 32;
	public static final int CORE_PART_SLOT = 0;
	public static final int LAUNCHER_PART_SLOT = 1;
	public static final int MISSILE_BOX_PART_SLOT = 3;
	public static final int GOLEM_CAPSULE_PART_SLOT = 3;

	private static final int[][] PART_SLOT_POSITIONS = {
			{8, 30},
			{26, 30},
			{8, 48},
			{26, 48}
	};

	public static final ScreenHandlerType<BackpackModificationTableScreenHandler> TYPE =
			createVanillaType();

	private final BlockPos pos;
	private final Inventory tableInventory;
	private final Inventory backpackInventory;
	private final PlayerEntity owner;
	private final ArmorDressingStationBlockEntity station;
	private ItemStack lastBackpack = ItemStack.EMPTY;
	private boolean installing;

	public BackpackModificationTableScreenHandler(
			int syncId,
			PlayerInventory playerInventory,
			BlockPos pos) {
		super(TYPE, syncId);
		this.pos = pos.toImmutable();
		this.owner = playerInventory.player;
		if (playerInventory.player instanceof ServerPlayerEntity
				&& playerInventory.player.getWorld()
						.getBlockEntity(this.pos)
						instanceof ArmorDressingStationBlockEntity station) {
			this.station = station;
			tableInventory = station.backpackInventory();
			backpackInventory = new EquippedBackpackInventory(
					(ServerPlayerEntity) playerInventory.player, station);
			station.bindBackpackOwner(playerInventory.player.getUuid());
			bindExistingBackpack((ServerPlayerEntity) playerInventory.player,
					station);
			migrateStoredBackpack((ServerPlayerEntity) playerInventory.player,
					station);
		} else {
			this.station = null;
			tableInventory = new SimpleInventory(
					BackpackWorkstationStorage.SIZE);
			backpackInventory = new SimpleInventory(1);
		}

		addSlot(new Slot(backpackInventory,
				BackpackWorkstationStorage.BACKPACK_SLOT,
				BACKPACK_SLOT_X, BACKPACK_SLOT_Y) {
			@Override
			public boolean canInsert(ItemStack stack) {
				return stack.getItem() instanceof CombatBackpackItem
						&& BackpackWorkstationBinding.equipped(owner)
								.isEmpty();
			}
		});
		for (int index = 0; index < PART_SLOT_POSITIONS.length; index++) {
			int slotIndex = BackpackWorkstationStorage.PART_SLOT_START
					+ index;
			int[] position = PART_SLOT_POSITIONS[index];
			int fixedIndex = index;
			addSlot(new Slot(tableInventory, slotIndex, position[0], position[1]) {
				@Override
				public boolean canInsert(ItemStack stack) {
					return stack.getItem() instanceof BackpackPartItem part
								&& acceptsPart(fixedIndex, part.kind())
								&& upgradeSlotAccepts(fixedIndex, part.kind());
				}
			});
		}
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 9; column++) {
				addSlot(new Slot(playerInventory, column + row * 9 + 9,
						8 + column * 18, 84 + row * 18));
			}
		}
		for (int column = 0; column < 9; column++) {
			addSlot(new Slot(playerInventory, column, 8 + column * 18, 142));
		}
		syncTableState();
		normalizeFixedPartSlots();
	}

	private BackpackModificationTableScreenHandler(
			int syncId, PlayerInventory playerInventory) {
		this(syncId, playerInventory, BlockPos.ORIGIN);
	}

	@Override
	public ScreenHandlerType<?> getType() {
		return TYPE;
	}

	public BlockPos pos() {
		return pos;
	}

	@Override
	public ItemStack quickMove(PlayerEntity player, int slotIndex) {
		if (slotIndex < 0 || slotIndex >= slots.size()) {
			return ItemStack.EMPTY;
		}
		Slot slot = slots.get(slotIndex);
		if (!slot.hasStack()) {
			return ItemStack.EMPTY;
		}
		ItemStack original = slot.getStack();
		ItemStack copy = original.copy();
		boolean moved = false;
		if (slotIndex < PLAYER_SLOT_START) {
			moved = insertItem(
					original,
					PLAYER_SLOT_START,
					slots.size(),
					true);
		} else if (original.getItem() instanceof CombatBackpackItem) {
			moved = insertItem(
					original,
					BackpackWorkstationStorage.BACKPACK_SLOT,
					BackpackWorkstationStorage.BACKPACK_SLOT + 1,
					true);
		} else if (original.getItem() instanceof BackpackPartItem) {
			BackpackPartItem.Kind kind =
					((BackpackPartItem) original.getItem()).kind();
			int target = BackpackWorkstationStorage.PART_SLOT_START
					+ fixedSlot(kind);
			moved = insertItem(original, target, target + 1, true);
		} else if (slotIndex < HOTBAR_SLOT_START) {
			moved = insertItem(original, HOTBAR_SLOT_START, slots.size(), true);
		} else {
			moved = insertItem(original, PLAYER_SLOT_START, HOTBAR_SLOT_START, true);
		}
		if (!moved) {
			return ItemStack.EMPTY;
		}
		if (original.isEmpty()) {
			slot.setStack(ItemStack.EMPTY);
		} else {
			slot.markDirty();
		}
		syncTableState();
		return copy;
	}

	@Override
	public void onSlotClick(
			int slotIndex,
			int button,
			SlotActionType actionType,
			PlayerEntity player) {
		if (station != null
				&& owner instanceof ServerPlayerEntity
				&& slotIndex == BACKPACK_SLOT_INDEX
				&& actionType == SlotActionType.PICKUP
				&& button == 0
				&& getCursorStack().getItem() instanceof CombatBackpackItem
				&& slots.get(slotIndex).hasStack()) {
			replaceEquippedBackpackFromCursor();
			return;
		}
		super.onSlotClick(slotIndex, button, actionType, player);
		syncTableState();
	}

	private void replaceEquippedBackpackFromCursor() {
		ItemStack incoming = getCursorStack().copyWithCount(1);
		ItemStack outgoing = slots.get(BACKPACK_SLOT_INDEX)
				.getStack().copyWithCount(1);
		installing = true;
		try {
			backpackInventory.setStack(
					BackpackWorkstationStorage.BACKPACK_SLOT, incoming);
			ItemStack installed = backpackInventory.getStack(
					BackpackWorkstationStorage.BACKPACK_SLOT);
			if (!ItemStack.areEqual(installed, incoming)) {
				return;
			}
			setCursorStack(outgoing);
			populatePartSlotsFromInstalled(installed);
			lastBackpack = installed.copy();
			tableInventory.markDirty();
		} finally {
			installing = false;
		}
		sendContentUpdates();
	}

	private void populatePartSlotsFromInstalled(ItemStack backpack) {
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE; slot++) {
			tableInventory.setStack(slot, ItemStack.EMPTY);
		}
		if (BackpackUpgradeData.hasCore(backpack)) {
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START
							+ CORE_PART_SLOT,
					newPart(BackpackPartItem.Kind.CORE));
		}
		if (BackpackUpgradeData.hasLauncher(backpack)) {
			ItemStack launcher = switch (
					BackpackUpgradeData.launcherType(backpack)) {
				case AUTO -> newPart(BackpackPartItem.Kind.AUTO_LAUNCHER);
				case SUMMON_ANTENNA ->
						newPart(BackpackPartItem.Kind.SUMMON_ANTENNA);
				case JUMP_THRUSTER ->
						newPart(BackpackPartItem.Kind.JUMP_THRUSTER);
				case BATTLE_BANNER ->
						newPart(BackpackPartItem.Kind.BATTLE_BANNER);
				case PORTABLE -> newPart(BackpackPartItem.Kind.LAUNCHER);
				case NONE -> ItemStack.EMPTY;
			};
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START
							+ LAUNCHER_PART_SLOT,
					launcher);
		}
		if (BackpackUpgradeData.hasMissileBox(backpack)) {
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START
							+ MISSILE_BOX_PART_SLOT,
					newPart(BackpackPartItem.Kind.MISSILE_BOX));
		} else if (BackpackUpgradeData.hasGolemCapsule(backpack)) {
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START
							+ GOLEM_CAPSULE_PART_SLOT,
					newPart(BackpackPartItem.Kind.GOLEM_CAPSULE));
		} else if (BackpackUpgradeData.hasFortressCapsule(backpack)) {
			ItemStack capsule = newPart(BackpackPartItem.Kind.FORTRESS_CAPSULE);
			com.tk.gun.item.FortressCapsuleBindingData.setCapsuleBinding(
					capsule,
					BackpackUpgradeData.fortressCapsuleGunUuid(backpack),
					BackpackUpgradeData.fortressCapsuleCode(backpack),
					BackpackUpgradeData.fortressCapsuleVariant(backpack));
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START
							+ GOLEM_CAPSULE_PART_SLOT,
					capsule);
		}
	}

	@Override
	public void onContentChanged(Inventory inventory) {
		super.onContentChanged(inventory);
		syncTableState();
	}

	private void syncTableState() {
		if (installing || !(owner instanceof ServerPlayerEntity)) {
			return;
		}
		ItemStack backpack = backpackInventory.getStack(
				BackpackWorkstationStorage.BACKPACK_SLOT);
		if (!(backpack.getItem() instanceof CombatBackpackItem)) {
			if (!lastBackpack.isEmpty()) {
				stowInstalledPart(lastBackpack, BackpackPartItem.Kind.CORE);
					stowInstalledLauncher(lastBackpack);
					stowInstalledMissileBox(lastBackpack);
					stowInstalledGolemCapsule(lastBackpack);
					stowInstalledFortressCapsule(lastBackpack);
				tableInventory.markDirty();
				sendContentUpdates();
			}
			lastBackpack = ItemStack.EMPTY;
			return;
		}
		installing = true;
		try {
			boolean replaced = !ItemStack.areEqual(backpack, lastBackpack);
			boolean preserveCore = false;
			boolean preserveLauncher = false;
				boolean preserveMissileBox = false;
				boolean preserveGolemCapsule = false;
				boolean preserveFortressCapsule = false;
			if (replaced) {
				if (BackpackUpgradeData.hasCore(backpack)
						&& !hasPart(BackpackPartItem.Kind.CORE)) {
					if (insertPart(
							BackpackPartItem.Kind.CORE)) {
						preserveCore = false;
					} else {
						preserveCore = true;
					}
				}
				if (BackpackUpgradeData.hasLauncher(backpack)
						&& !hasLauncherPart()) {
					if (insertLauncherPart(
							BackpackUpgradeData.launcherType(backpack))) {
						preserveLauncher = false;
					} else {
						preserveLauncher = true;
					}
				}
					if (BackpackUpgradeData.hasMissileBox(backpack)
							&& !hasMissileBoxPart()) {
						if (insertPart(BackpackPartItem.Kind.MISSILE_BOX)) {
							preserveMissileBox = false;
						} else {
							preserveMissileBox = true;
						}
					}
					if (BackpackUpgradeData.hasGolemCapsule(backpack)
							&& !hasGolemCapsulePart()) {
						if (insertPart(BackpackPartItem.Kind.GOLEM_CAPSULE)) {
							preserveGolemCapsule = false;
						} else {
							preserveGolemCapsule = true;
						}
					}
					if (BackpackUpgradeData.hasFortressCapsule(backpack)
							&& !hasFortressCapsulePart()) {
						if (insertPart(BackpackPartItem.Kind.FORTRESS_CAPSULE)) {
							ItemStack restored = fortressCapsulePartStack();
							com.tk.gun.item.FortressCapsuleBindingData.setCapsuleBinding(
									restored,
									BackpackUpgradeData.fortressCapsuleGunUuid(backpack),
									BackpackUpgradeData.fortressCapsuleCode(backpack),
									BackpackUpgradeData.fortressCapsuleVariant(backpack));
							preserveFortressCapsule = false;
						} else {
							preserveFortressCapsule = true;
						}
					}
			}
			int coreSlot = partSlot(BackpackPartItem.Kind.CORE);
			ItemStack launcherPart = launcherPartStack();
			BackpackUpgradeData.LauncherType launcherType =
					launcherPart.isEmpty() && preserveLauncher
							? BackpackUpgradeData.launcherType(backpack)
							: launcherType(launcherPart);
			boolean core = coreSlot >= 0 || preserveCore;
			boolean launcher = core
					&& (!launcherPart.isEmpty() || preserveLauncher);
				boolean missileBox = launcher
						&& launcherType == BackpackUpgradeData.LauncherType.JUMP_THRUSTER
						&& (!missileBoxPartStack().isEmpty() || preserveMissileBox);
				boolean golemCapsule = launcher
						&& launcherType == BackpackUpgradeData.LauncherType.SUMMON_ANTENNA
						&& (!golemCapsulePartStack().isEmpty()
								|| preserveGolemCapsule);
				boolean fortressCapsule = launcher
						&& launcherType == BackpackUpgradeData.LauncherType.SUMMON_ANTENNA
						&& !golemCapsule
						&& (!fortressCapsulePartStack().isEmpty()
								|| preserveFortressCapsule);
			BackpackUpgradeData.setCore(backpack, core);
			BackpackUpgradeData.setLauncherType(backpack,
					launcher ? launcherType : BackpackUpgradeData.LauncherType.NONE);
			BackpackUpgradeData.setCoreSlot(
					backpack,
					coreSlot >= 0 ? coreSlot
							: (preserveCore ? BackpackUpgradeData.coreSlot(backpack) : -1));
			BackpackUpgradeData.setLauncherSlot(
					backpack,
					launcher ? LAUNCHER_PART_SLOT
							: (preserveLauncher ? BackpackUpgradeData.launcherSlot(backpack) : -1));
				BackpackUpgradeData.setMissileBox(backpack, missileBox);
				BackpackUpgradeData.setMissileBoxSlot(
						backpack, missileBox ? MISSILE_BOX_PART_SLOT : -1);
				BackpackUpgradeData.setGolemCapsule(backpack, golemCapsule);
				BackpackUpgradeData.setGolemCapsuleSlot(
						backpack, golemCapsule ? GOLEM_CAPSULE_PART_SLOT : -1);
				BackpackUpgradeData.setFortressCapsule(backpack, fortressCapsule);
				BackpackUpgradeData.setFortressCapsuleSlot(
						backpack, fortressCapsule ? GOLEM_CAPSULE_PART_SLOT : -1);
				if (fortressCapsule) {
					ItemStack capsuleStack = fortressCapsulePartStack();
					if (!capsuleStack.isEmpty()) {
						BackpackUpgradeData.setFortressCapsuleBinding(
								backpack,
								com.tk.gun.item.FortressCapsuleBindingData
										.capsuleGunUuid(capsuleStack),
								com.tk.gun.item.FortressCapsuleBindingData
										.capsuleCode(capsuleStack),
								com.tk.gun.item.FortressCapsuleBindingData
										.capsuleVariant(capsuleStack));
					}
				}
			boolean backpackChanged = !ItemStack.areEqual(
					backpack, lastBackpack);
			if (backpackChanged) {
				backpackInventory.setStack(
						BackpackWorkstationStorage.BACKPACK_SLOT, backpack);
			}
			lastBackpack = backpack.copy();
			tableInventory.markDirty();
		} finally {
			installing = false;
		}
		sendContentUpdates();
	}

	private void bindExistingBackpack(ServerPlayerEntity player,
			ArmorDressingStationBlockEntity station) {
		ItemStack backpack = BackpackWorkstationBinding.equipped(player);
		if (backpack.isEmpty()) {
			return;
		}
		UUID binding = BackpackUpgradeData.workstationBinding(backpack);
		if (binding == null) {
			binding = UUID.randomUUID();
			BackpackUpgradeData.setWorkstationBinding(backpack, binding);
			BackpackWorkstationBinding.update(player, backpack);
		}
		station.markBackpackEquipped(player.getUuid(), binding);
	}

	private void migrateStoredBackpack(ServerPlayerEntity player,
			ArmorDressingStationBlockEntity station) {
		ItemStack stored = station.backpackInventory().getStack(
				BackpackWorkstationStorage.BACKPACK_SLOT);
		if (stored.isEmpty()) {
			return;
		}
		ItemStack equipped = BackpackWorkstationBinding.equipped(player);
		if (equipped.isEmpty() && stored.getItem()
				instanceof CombatBackpackItem) {
			UUID binding = UUID.randomUUID();
			if (BackpackWorkstationBinding.equip(player, stored, binding)) {
				station.markBackpackEquipped(player.getUuid(), binding);
				station.backpackInventory().setStack(
						BackpackWorkstationStorage.BACKPACK_SLOT,
						ItemStack.EMPTY);
				return;
			}
		}
		player.getInventory().offerOrDrop(stored.copy());
		station.backpackInventory().setStack(
				BackpackWorkstationStorage.BACKPACK_SLOT, ItemStack.EMPTY);
	}

	private final class EquippedBackpackInventory
			extends SimpleInventory {
		private final ServerPlayerEntity player;
		private final ArmorDressingStationBlockEntity workstation;

		private EquippedBackpackInventory(ServerPlayerEntity player,
				ArmorDressingStationBlockEntity workstation) {
			super(1);
			this.player = player;
			this.workstation = workstation;
		}

		@Override
		public int size() {
			return 1;
		}

		@Override
		public ItemStack getStack(int slot) {
			return slot == 0
					? BackpackWorkstationBinding.equipped(player)
					: ItemStack.EMPTY;
		}

		@Override
		public boolean isEmpty() {
			return BackpackWorkstationBinding.equipped(player).isEmpty();
		}

		@Override
		public ItemStack removeStack(int slot, int amount) {
			if (slot != 0 || amount <= 0) {
				return ItemStack.EMPTY;
			}
			ItemStack removed = BackpackWorkstationBinding.remove(player);
			if (!removed.isEmpty()) {
				workstation.clearBackpackBinding();
				sendContentUpdates();
			}
			return removed;
		}

		@Override
		public void setStack(int slot, ItemStack stack) {
			if (slot != 0) {
				return;
			}
			ItemStack current = BackpackWorkstationBinding.equipped(player);
			if (stack.isEmpty()) {
				if (!current.isEmpty()) {
					BackpackWorkstationBinding.remove(player);
					workstation.clearBackpackBinding();
					sendContentUpdates();
				}
				return;
			}
			if (!(stack.getItem() instanceof CombatBackpackItem)) {
				return;
			}
			UUID binding = BackpackUpgradeData.workstationBinding(stack);
			if (binding == null) {
				binding = current.isEmpty()
						? UUID.randomUUID()
						: BackpackUpgradeData.workstationBinding(current);
			}
			if (binding == null) {
				binding = UUID.randomUUID();
			}
			BackpackUpgradeData.setWorkstationBinding(stack, binding);
			boolean changed = current.isEmpty()
					? BackpackWorkstationBinding.equip(player, stack,
							binding)
					: BackpackWorkstationBinding.update(player, stack);
			if (changed) {
				workstation.markBackpackEquipped(player.getUuid(), binding);
				sendContentUpdates();
			}
		}

		@Override
		public void markDirty() {
			workstation.markDirty();
		}
	}

	private void stowInstalledLauncher(ItemStack backpack) {
		if (!BackpackUpgradeData.hasLauncher(backpack)) {
			return;
		}
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE; slot++) {
			ItemStack stack = tableInventory.getStack(slot);
			if (stack.getItem() instanceof BackpackPartItem part && part.isLauncherKind()) {
				removeOne(tableInventory, slot, stack);
				return;
			}
		}
	}

	private void stowInstalledMissileBox(ItemStack backpack) {
		if (!BackpackUpgradeData.hasMissileBox(backpack)) {
			return;
		}
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE; slot++) {
			ItemStack stack = tableInventory.getStack(slot);
			if (stack.getItem() instanceof BackpackPartItem part
					&& part.kind() == BackpackPartItem.Kind.MISSILE_BOX) {
				removeOne(tableInventory, slot, stack);
				return;
			}
		}
	}

	private void stowInstalledGolemCapsule(ItemStack backpack) {
		if (!BackpackUpgradeData.hasGolemCapsule(backpack)) {
			return;
		}
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE; slot++) {
			ItemStack stack = tableInventory.getStack(slot);
			if (stack.getItem() instanceof BackpackPartItem part
					&& part.kind() == BackpackPartItem.Kind.GOLEM_CAPSULE) {
				removeOne(tableInventory, slot, stack);
				return;
			}
		}
	}

	private void stowInstalledFortressCapsule(ItemStack backpack) {
		if (!BackpackUpgradeData.hasFortressCapsule(backpack)) {
			return;
		}
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE; slot++) {
			ItemStack stack = tableInventory.getStack(slot);
			if (stack.getItem() instanceof BackpackPartItem part
					&& part.kind() == BackpackPartItem.Kind.FORTRESS_CAPSULE) {
				removeOne(tableInventory, slot, stack);
				return;
			}
		}
	}

	private void stowInstalledPart(ItemStack backpack, BackpackPartItem.Kind kind) {
		boolean installed = kind == BackpackPartItem.Kind.CORE
				? BackpackUpgradeData.hasCore(backpack)
				: BackpackUpgradeData.hasLauncher(backpack);
		if (!installed) {
			return;
		}
		for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
				slot < BackpackWorkstationStorage.SIZE;
				slot++) {
			ItemStack stack = tableInventory.getStack(slot);
			if (stack.getItem() instanceof BackpackPartItem part
					&& part.kind() == kind) {
				removeOne(tableInventory, slot, stack);
				return;
			}
		}
	}

	private void removeOne(Inventory inventory, int slot, ItemStack stack) {
		stack.decrement(1);
		if (stack.isEmpty()) {
			inventory.setStack(slot, ItemStack.EMPTY);
		}
	}

	private boolean hasPart(BackpackPartItem.Kind kind) {
		return partSlot(kind) >= 0;
	}

	private boolean hasLauncherPart() {
		return !launcherPartStack().isEmpty();
	}

	private ItemStack launcherPartStack() {
		ItemStack stack = tableInventory.getStack(
				BackpackWorkstationStorage.PART_SLOT_START + LAUNCHER_PART_SLOT);
		return stack.getItem() instanceof BackpackPartItem part && part.isLauncherKind()
				? stack : ItemStack.EMPTY;
	}

	private ItemStack missileBoxPartStack() {
		ItemStack stack = tableInventory.getStack(
				BackpackWorkstationStorage.PART_SLOT_START
						+ MISSILE_BOX_PART_SLOT);
		return stack.getItem() instanceof BackpackPartItem part
				&& part.kind() == BackpackPartItem.Kind.MISSILE_BOX
				? stack : ItemStack.EMPTY;
	}

	private ItemStack golemCapsulePartStack() {
		ItemStack stack = tableInventory.getStack(
				BackpackWorkstationStorage.PART_SLOT_START
						+ GOLEM_CAPSULE_PART_SLOT);
		return stack.getItem() instanceof BackpackPartItem part
				&& part.kind() == BackpackPartItem.Kind.GOLEM_CAPSULE
				? stack : ItemStack.EMPTY;
	}

	private ItemStack fortressCapsulePartStack() {
		ItemStack stack = tableInventory.getStack(
				BackpackWorkstationStorage.PART_SLOT_START
						+ GOLEM_CAPSULE_PART_SLOT);
		return stack.getItem() instanceof BackpackPartItem part
				&& part.kind() == BackpackPartItem.Kind.FORTRESS_CAPSULE
				? stack : ItemStack.EMPTY;
	}

	private boolean hasMissileBoxPart() {
		return !missileBoxPartStack().isEmpty();
	}

	private boolean hasGolemCapsulePart() {
		return !golemCapsulePartStack().isEmpty();
	}

	private boolean hasFortressCapsulePart() {
		return !fortressCapsulePartStack().isEmpty();
	}

	private boolean hasJumpThrusterInstalled() {
		return launcherType(launcherPartStack())
				== BackpackUpgradeData.LauncherType.JUMP_THRUSTER;
	}

	private boolean hasSummonAntennaInstalled() {
		return launcherType(launcherPartStack())
				== BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
	}

	private boolean upgradeSlotAccepts(int slot, BackpackPartItem.Kind kind) {
		if (slot != MISSILE_BOX_PART_SLOT) {
			return true;
		}
		return switch (kind) {
			case MISSILE_BOX -> hasJumpThrusterInstalled();
			case GOLEM_CAPSULE, FORTRESS_CAPSULE -> hasSummonAntennaInstalled();
			default -> false;
		};
	}

	private int partSlot(BackpackPartItem.Kind kind) {
		ItemStack stack = tableInventory.getStack(
				BackpackWorkstationStorage.PART_SLOT_START + fixedSlot(kind));
		return stack.getItem() instanceof BackpackPartItem part && part.kind() == kind
				? fixedSlot(kind) : -1;
	}

	private boolean insertPart(BackpackPartItem.Kind kind) {
		int fixedIndex = BackpackWorkstationStorage.PART_SLOT_START
				+ fixedSlot(kind);
		if (tableInventory.getStack(fixedIndex).isEmpty()) {
			tableInventory.setStack(fixedIndex, newPart(kind));
			return true;
		}
		return false;
	}

	private boolean insertLauncherPart(BackpackUpgradeData.LauncherType type) {
		if (type == BackpackUpgradeData.LauncherType.NONE) {
			return false;
		}
		return insertPart(switch (type) {
			case AUTO -> BackpackPartItem.Kind.AUTO_LAUNCHER;
			case SUMMON_ANTENNA -> BackpackPartItem.Kind.SUMMON_ANTENNA;
			case JUMP_THRUSTER -> BackpackPartItem.Kind.JUMP_THRUSTER;
			case BATTLE_BANNER -> BackpackPartItem.Kind.BATTLE_BANNER;
			default -> BackpackPartItem.Kind.LAUNCHER;
		});
	}

	private void normalizeFixedPartSlots() {
		if (installing || !(owner instanceof ServerPlayerEntity)) {
			return;
		}
		installing = true;
		try {
			ItemStack core = ItemStack.EMPTY;
			ItemStack launcher = ItemStack.EMPTY;
				ItemStack missileBox = ItemStack.EMPTY;
				ItemStack golemCapsule = ItemStack.EMPTY;
			for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
					slot < BackpackWorkstationStorage.SIZE; slot++) {
				ItemStack stack = tableInventory.getStack(slot);
				if (stack.isEmpty()) {
					continue;
				}
				BackpackPartItem.Kind kind = stack.getItem() instanceof BackpackPartItem part
						? part.kind() : null;
				if (kind == BackpackPartItem.Kind.CORE && core.isEmpty()) {
					core = stack.copy();
				} else if ((kind == BackpackPartItem.Kind.LAUNCHER
						|| kind == BackpackPartItem.Kind.AUTO_LAUNCHER
						|| kind == BackpackPartItem.Kind.SUMMON_ANTENNA
						|| kind == BackpackPartItem.Kind.JUMP_THRUSTER
						|| kind == BackpackPartItem.Kind.BATTLE_BANNER)
						&& launcher.isEmpty()) {
					launcher = stack.copy();
					} else if (kind == BackpackPartItem.Kind.MISSILE_BOX
							&& missileBox.isEmpty()) {
						missileBox = stack.copy();
					} else if ((kind == BackpackPartItem.Kind.GOLEM_CAPSULE
							|| kind == BackpackPartItem.Kind.FORTRESS_CAPSULE)
							&& golemCapsule.isEmpty()) {
						golemCapsule = stack.copy();
				} else {
					owner.getInventory().offerOrDrop(stack.copy());
				}
				tableInventory.setStack(slot, ItemStack.EMPTY);
			}
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START + CORE_PART_SLOT,
					core);
			tableInventory.setStack(
					BackpackWorkstationStorage.PART_SLOT_START + LAUNCHER_PART_SLOT,
					launcher);
				tableInventory.setStack(
						BackpackWorkstationStorage.PART_SLOT_START
								+ MISSILE_BOX_PART_SLOT,
						missileBox.isEmpty() ? golemCapsule : missileBox);
			tableInventory.markDirty();
		} finally {
			installing = false;
		}
		sendContentUpdates();
	}

	private static int fixedSlot(BackpackPartItem.Kind kind) {
		return switch (kind) {
			case CORE -> CORE_PART_SLOT;
			case MISSILE_BOX -> MISSILE_BOX_PART_SLOT;
			case GOLEM_CAPSULE, FORTRESS_CAPSULE -> GOLEM_CAPSULE_PART_SLOT;
			default -> LAUNCHER_PART_SLOT;
		};
	}

	private static boolean acceptsPart(int slot, BackpackPartItem.Kind kind) {
		return switch (slot) {
			case CORE_PART_SLOT -> kind == BackpackPartItem.Kind.CORE;
			case LAUNCHER_PART_SLOT ->
					kind == BackpackPartItem.Kind.LAUNCHER
							|| kind == BackpackPartItem.Kind.AUTO_LAUNCHER
							|| kind == BackpackPartItem.Kind.SUMMON_ANTENNA
							|| kind == BackpackPartItem.Kind.JUMP_THRUSTER
							|| kind == BackpackPartItem.Kind.BATTLE_BANNER;
			case MISSILE_BOX_PART_SLOT ->
					kind == BackpackPartItem.Kind.MISSILE_BOX
							|| kind == BackpackPartItem.Kind.GOLEM_CAPSULE
							|| kind == BackpackPartItem.Kind.FORTRESS_CAPSULE;
			default -> false;
		};
	}

	private static BackpackUpgradeData.LauncherType launcherType(ItemStack stack) {
		if (!(stack.getItem() instanceof BackpackPartItem part)) {
			return BackpackUpgradeData.LauncherType.NONE;
		}
		return switch (part.kind()) {
			case AUTO_LAUNCHER -> BackpackUpgradeData.LauncherType.AUTO;
			case SUMMON_ANTENNA -> BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
			case JUMP_THRUSTER -> BackpackUpgradeData.LauncherType.JUMP_THRUSTER;
			case BATTLE_BANNER -> BackpackUpgradeData.LauncherType.BATTLE_BANNER;
			case LAUNCHER -> BackpackUpgradeData.LauncherType.PORTABLE;
			default -> BackpackUpgradeData.LauncherType.NONE;
		};
	}

	private ItemStack newPart(BackpackPartItem.Kind kind) {
		return switch (kind) {
			case CORE -> new ItemStack(TkGunServer.BACKPACK_CORE);
			case LAUNCHER -> new ItemStack(TkGunServer.PORTABLE_LAUNCHER);
			case AUTO_LAUNCHER -> new ItemStack(TkGunServer.AUTO_PORTABLE_LAUNCHER);
			case SUMMON_ANTENNA -> new ItemStack(TkGunServer.SUMMON_ANTENNA);
			case JUMP_THRUSTER -> new ItemStack(TkGunServer.JUMP_BACKPACK_THRUSTER);
			case MISSILE_BOX -> new ItemStack(TkGunServer.MISSILE_BOX);
			case BATTLE_BANNER -> new ItemStack(TkGunServer.WAR_BANNER);
			case GOLEM_CAPSULE ->
					new ItemStack(TkGunServer.GOLEM_DISPATCH_CAPSULE);
			case FORTRESS_CAPSULE ->
					new ItemStack(TkGunServer.FORTRESS_DISPATCH_CAPSULE);
		};
	}

	@Override
	public void onClosed(PlayerEntity player) {
		syncTableState();
		if (backpackInventory.getStack(
				BackpackWorkstationStorage.BACKPACK_SLOT).isEmpty()) {
			for (int slot = BackpackWorkstationStorage.PART_SLOT_START;
					slot < BackpackWorkstationStorage.SIZE; slot++) {
				ItemStack stack = tableInventory.getStack(slot);
				if (!stack.isEmpty()) {
					player.getInventory().offerOrDrop(stack.copy());
				}
			}
		}
		tableInventory.clear();
		tableInventory.markDirty();
		super.onClosed(player);
	}

	@Override
	public boolean canUse(PlayerEntity player) {
		var state = player.getWorld().getBlockState(pos);
		return com.tk.gun.block.ArmorDressingStationBlock.isStation(state)
				&& player instanceof ServerPlayerEntity serverPlayer
				&& com.tk.gun.block.ArmorDressingStationService
						.isMounted(serverPlayer)
				&& player.squaredDistanceTo(
						pos.getX() + 0.5D,
						pos.getY() + 0.5D,
						pos.getZ() + 0.5D) <= 64.0D;
	}

	@SuppressWarnings("unchecked")
	private static ScreenHandlerType<BackpackModificationTableScreenHandler>
			createVanillaType() {
		try {
			Class<?> factoryType = Arrays.stream(
							ScreenHandlerType.class.getDeclaredClasses())
					.filter(Class::isInterface)
					.filter(type -> Arrays.stream(type.getDeclaredMethods())
							.anyMatch(method -> method.getParameterCount() == 2
									&& method.getParameterTypes()[0] == int.class
									&& method.getParameterTypes()[1]
											== PlayerInventory.class))
					.findFirst()
					.orElseThrow(() -> new IllegalStateException(
							"ScreenHandlerType.Factory not found"));
			Object factory = Proxy.newProxyInstance(
					BackpackModificationTableScreenHandler.class.getClassLoader(),
					new Class<?>[]{factoryType},
					(proxy, method, args) -> {
						if (method.getDeclaringClass() == Object.class) {
							return switch (method.getName()) {
								case "toString" ->
										"mechaniciancombat:backpack_station_factory";
								case "hashCode" -> System.identityHashCode(proxy);
								case "equals" -> proxy == args[0];
								default -> null;
							};
						}
						return new BackpackModificationTableScreenHandler(
								(int) args[0], (PlayerInventory) args[1]);
					});
			Constructor<ScreenHandlerType> constructor =
					(Constructor<ScreenHandlerType>) ScreenHandlerType.class
							.getDeclaredConstructor(factoryType, FeatureSet.class);
			constructor.setAccessible(true);
			return (ScreenHandlerType<BackpackModificationTableScreenHandler>)
					constructor.newInstance(factory, FeatureSet.empty());
		} catch (Throwable throwable) {
			throw new ExceptionInInitializerError(throwable);
		}
	}
}
