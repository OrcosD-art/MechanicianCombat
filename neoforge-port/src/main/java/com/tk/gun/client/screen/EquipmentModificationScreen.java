package com.tk.gun.client.screen;

import com.tk.gun.client.ArmorDressingClientState;
import com.tk.gun.client.BackpackPlatformClientState;
import com.tk.gun.client.CombatBackpackGeoRenderer;
import com.tk.gun.client.ModGuiFadeOverlay;
import com.tk.gun.client.PlayerLocomotionAnimation;
import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.item.SuitProfession;
import com.tk.gun.net.EquipmentTreeActionPayload;
import com.tk.gun.screen.EquipmentModificationScreenHandler;
import com.tk.gun.screen.EquipmentTreeNode;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Unified draggable armor/backpack skill tree with a fixed player preview. */
public final class EquipmentModificationScreen
		extends HandledScreen<EquipmentModificationScreenHandler> {
	private static final Identifier FRAME_TEXTURE = Identifier.of(
			"mechaniciancombat",
			"textures/gui/container/equipment_modification_frame.png");
	private static final Identifier TREE_TEXTURE = Identifier.of(
			"mechaniciancombat",
			"textures/gui/container/equipment_skill_tree.png");
	private static final int TEXTURE_SIZE = 256;
	private static final int VIEW_X = 7;
	private static final int VIEW_Y = 7;
	private static final int VIEW_WIDTH = 80;
	private static final int VIEW_HEIGHT = 70;
	private static final int PLAYER_X = 98;
	private static final int PLAYER_Y = 7;
	private static final int PLAYER_WIDTH = 70;
	private static final int PLAYER_HEIGHT = 70;
	private static final int NODE_SIZE = 16;
	private static final int TREE_PAN_STEP = 16;
	private static final int TREE_RIGHT_PADDING = 12;
	private static final double DRAG_THRESHOLD_PX = 3.0D;
	private static final int LOCK_U = 116;
	private static final int LOCK_V = 18;
	private static final int LOCK_WIDTH = 8;
	private static final int LOCK_HEIGHT = 12;
	private static final int BACKPACK_TOGGLE_BUTTON_X = 97;
	private static final int BACKPACK_TOGGLE_BUTTON_Y = 79;
	private static final int BACKPACK_TOGGLE_BUTTON_WIDTH = 18;
	private static final int BACKPACK_TOGGLE_BUTTON_HEIGHT = 18;
	private static final int UNEQUIP_BUTTON_X = 115;
	private static final int UNEQUIP_BUTTON_Y = 79;
	private static final int UNEQUIP_BUTTON_WIDTH = 36;
	private static final int UNEQUIP_BUTTON_HEIGHT = 18;

	private EquipmentTreeNode pressedNode;
	private int horizontalScroll;
	private boolean draggingTree;
	private double dragStartX;
	private int dragStartScroll;
	private boolean draggedPastThreshold;
	private Identifier lastProfessionId;
	private ButtonWidget backpackToggleButton;
	private ButtonWidget unequipButton;
	private int lastBackpackTooltipState = -1;

	public EquipmentModificationScreen(
			EquipmentModificationScreenHandler handler,
			PlayerInventory inventory, Text title) {
		super(handler, inventory, title);
		backgroundWidth = 176;
		backgroundHeight = 198;
	}

	@Override
	protected void init() {
		super.init();
		if (client != null && client.player != null) {
			PlayerLocomotionAnimation.beginFixedIdlePreview(
					client.player.getId());
		}
		lastBackpackTooltipState = -1;
		backpackToggleButton = addDrawableChild(new ButtonWidget(
				x + BACKPACK_TOGGLE_BUTTON_X, y + BACKPACK_TOGGLE_BUTTON_Y,
				BACKPACK_TOGGLE_BUTTON_WIDTH, BACKPACK_TOGGLE_BUTTON_HEIGHT,
				Text.empty(), button -> {
					if (client == null || client.player == null) {
						return;
					}
					boolean currentlyVisible = isBackpackDisplayVisible();
					BackpackPlatformClientState.requestVisibility(
							handler.pos(), !currentlyVisible);
				},
				button -> Text.empty()) {
			@Override
			protected void renderWidget(DrawContext context, int mouseX,
					int mouseY, float delta) {
				int capLeft = getX() + 3;
				int capTop = getY() + 4;
				int capRight = getX() + 15;
				int capBottom = getY() + 15;
				if (!active) {
					context.fill(capLeft, capTop, capRight, capBottom,
							0x80000000);
				} else if (!isBackpackDisplayVisible()) {
					context.fill(capLeft, capTop, capRight, capBottom,
							isHovered() ? 0x48000000 : 0x70000000);
					if (isHovered()) {
						context.drawBorder(capLeft, capTop,
								capRight - capLeft, capBottom - capTop,
								0xAAFFF2B0);
					}
				} else if (isHovered()) {
					context.fill(capLeft, capTop, capRight, capBottom,
							0x33FFFFFF);
					context.drawBorder(capLeft, capTop,
							capRight - capLeft, capBottom - capTop,
							0xCCFFF2B0);
				}
			}
		});
		unequipButton = addDrawableChild(new ButtonWidget(
				x + UNEQUIP_BUTTON_X, y + UNEQUIP_BUTTON_Y,
				UNEQUIP_BUTTON_WIDTH, UNEQUIP_BUTTON_HEIGHT,
				Text.empty(), button -> ClientPlayNetworking.send(
						new com.tk.gun.net.ArmorDressingUnequipPayload(
								handler.pos())),
				button -> Text.empty()) {
			@Override
			protected void renderWidget(DrawContext context, int mouseX,
					int mouseY, float delta) {
				int capLeft = getX() + 4;
				int capTop = getY() + 4;
				int capRight = getX() + 32;
				int capBottom = getY() + 15;
				if (!active) {
					context.fill(capLeft, capTop, capRight, capBottom,
							0x80000000);
				} else if (isHovered()) {
					context.fill(capLeft, capTop, capRight, capBottom,
							0x33FFFFFF);
					context.drawBorder(capLeft, capTop,
							capRight - capLeft, capBottom - capTop,
							0xCCFFF2B0);
				}
			}
		});
		unequipButton.setTooltip(Tooltip.of(Text.translatable(
				"screen.mechaniciancombat.armor_dressing.unequip")));
		updateActionButtons();
	}

	@Override
	public void removed() {
		if (client != null && client.player != null) {
			PlayerLocomotionAnimation.endFixedIdlePreview(
					client.player.getId());
		}
		super.removed();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (client != null && client.player != null
				&& com.tk.gun.client.TkGunClient.matchesInventoryKey(
						client, keyCode, scanCode)) {
			com.tk.gun.client.TkGunClient.suppressMountedStationUiKey(0);
			close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && insideTreeViewport(mouseX, mouseY)) {
			pressedNode = nodeAt(mouseX, mouseY);
			draggingTree = true;
			dragStartX = mouseX;
			dragStartScroll = horizontalScroll;
			draggedPastThreshold = false;
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button,
			double deltaX, double deltaY) {
		if (draggingTree && button == 0) {
			double dx = mouseX - dragStartX;
			if (!draggedPastThreshold && Math.abs(dx) >= DRAG_THRESHOLD_PX) {
				draggedPastThreshold = true;
				pressedNode = null;
			}
			int maxPanX = maxTreePanX(armorDisplay().profession());
			if (draggedPastThreshold && maxPanX > 0) {
				horizontalScroll = clamp(
						dragStartScroll - (int) Math.round(dx),
						0, maxPanX);
			}
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY,
			double horizontalAmount, double verticalAmount) {
		if (insideTreeViewport(mouseX, mouseY)) {
			double amount = verticalAmount != 0.0D
					? verticalAmount : horizontalAmount;
			int maxPanX = maxTreePanX(armorDisplay().profession());
			if (amount != 0.0D && maxPanX > 0) {
				horizontalScroll = clamp(horizontalScroll
								- (int) Math.round(amount * TREE_PAN_STEP),
						0, maxPanX);
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY,
				horizontalAmount, verticalAmount);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (draggingTree && button == 0) {
			EquipmentTreeNode node = pressedNode;
			boolean wasDrag = draggedPastThreshold;
			pressedNode = null;
			draggingTree = false;
			draggedPastThreshold = false;
			if (!wasDrag && node != null && nodeAt(mouseX, mouseY) == node) {
				playNodeClickSound(node);
				ClientPlayNetworking.send(new EquipmentTreeActionPayload(
						handler.pos(), node.id()));
			}
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void playNodeClickSound(EquipmentTreeNode node) {
		if (client == null || client.getSoundManager() == null) {
			return;
		}
		float pitch = 0.7F;
		if (client.player != null && !node.isCoreNode()
				&& !node.isReservedNode()) {
			EquipmentTreeNode.ArmorDisplay display = armorDisplay();
			EquipmentTreeNode.InstallationState state =
					node.installationState(client.player, display);
			if (state == EquipmentTreeNode.InstallationState.READY
					|| (state == EquipmentTreeNode.InstallationState.ACTIVE
							&& node.unlockRequirement()
									.canClear(client.player, node, display)
									.allowed())) {
				pitch = 1.1F;
			}
		}
		client.getSoundManager().play(PositionedSoundInstance.master(
				SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, pitch));
	}

	private SuitProfession syncProfessionViewport(
			EquipmentTreeNode.ArmorDisplay armorDisplay) {
		SuitProfession profession = armorDisplay.profession();
		if (lastProfessionId != null
				&& !lastProfessionId.equals(profession.id())) {
			horizontalScroll = 0;
			pressedNode = null;
			draggingTree = false;
			draggedPastThreshold = false;
			BackpackPlatform.clearRenderCache();
			if (client != null && client.player != null) {
				CombatBackpackGeoRenderer.evictPlayer(client.player.getId());
			}
		}
		lastProfessionId = profession.id();
		horizontalScroll = clamp(horizontalScroll, 0, maxTreePanX(profession));
		return profession;
	}

	@Override
	protected void drawBackground(DrawContext context, float delta,
			int mouseX, int mouseY) {
		EquipmentTreeNode.ArmorDisplay armorDisplay = armorDisplay();
		SuitProfession profession = syncProfessionViewport(armorDisplay);
		EquipmentTreeNode hovered = nodeAt(mouseX, mouseY);
		context.enableScissor(
				x + VIEW_X, y + VIEW_Y,
				x + VIEW_X + VIEW_WIDTH,
				y + VIEW_Y + VIEW_HEIGHT);
		try {
			int drawX = x - horizontalScroll;
			int drawY = y;
			context.drawTexture(profession.treeTexture(), drawX, drawY,
					0.0F, 0.0F, TEXTURE_SIZE, TEXTURE_SIZE,
					TEXTURE_SIZE, TEXTURE_SIZE);
			for (EquipmentTreeNode node : EquipmentTreeNode.nodesFor(profession)) {
				drawNode(context, node, drawX, drawY,
						node == hovered, armorDisplay);
			}
			drawTreeScrollbar(context, profession);
		} finally {
			context.disableScissor();
		}

		context.drawTexture(FRAME_TEXTURE, x, y,
				0.0F, 0.0F, backgroundWidth, backgroundHeight,
				TEXTURE_SIZE, TEXTURE_SIZE);
		drawPlayerPreview(context);
	}

	private EquipmentTreeNode.ArmorDisplay armorDisplay() {
		return new EquipmentTreeNode.ArmorDisplay(
				handler.armorDisplayStack(
						EquipmentModificationScreenHandler.UNDERSUIT_SLOT_INDEX),
				handler.armorDisplayStack(0),
				handler.armorDisplayStack(1),
				handler.armorDisplayStack(2),
				handler.armorDisplayStack(4));
	}

	private void drawNode(DrawContext context, EquipmentTreeNode node,
			int drawX, int drawY, boolean hovered,
			EquipmentTreeNode.ArmorDisplay armorDisplay) {
		int nodeX = drawX + node.cellX();
		int nodeY = drawY + node.cellY();
		EquipmentTreeNode.InstallationState state =
				client == null || client.player == null
						? EquipmentTreeNode.InstallationState.MISSING_RECEIVER
						: node.installationState(
								client.player, armorDisplay);
		boolean active = state == EquipmentTreeNode.InstallationState.ACTIVE;
		boolean ready = state == EquipmentTreeNode.InstallationState.READY;
		boolean missingItem =
				state == EquipmentTreeNode.InstallationState.MISSING_ITEM;
		if (node.usesBakedTreeIcon()) {
			if (node.isReservedNode()) {
				context.fill(nodeX, nodeY, nodeX + NODE_SIZE,
						nodeY + NODE_SIZE, 0x55000000);
			} else if (active) {
				// Full brightness shows the authored baked icon directly.
			} else if (ready) {
				context.fill(nodeX, nodeY, nodeX + NODE_SIZE,
						nodeY + NODE_SIZE, hovered ? 0x22000000 : 0x55000000);
			} else {
				context.fill(nodeX, nodeY, nodeX + NODE_SIZE,
						nodeY + NODE_SIZE, 0x99000000);
			}
		} else if (active) {
			if (!node.isCoreNode()) {
				drawTintedNodeIcon(context, node, nodeX, nodeY, 1.0F);
			}
		} else if (ready) {
			drawTintedNodeIcon(context, node, nodeX, nodeY,
					hovered ? 1.0F : 0.85F);
		} else if (missingItem && node.usesInventoryItem()) {
			drawTintedNodeIcon(context, node, nodeX, nodeY, 0.45F);
			context.fill(nodeX, nodeY, nodeX + NODE_SIZE,
					nodeY + NODE_SIZE, 0x55000000);
		} else {
			drawLockIcon(context, nodeX, nodeY);
			context.fill(nodeX, nodeY, nodeX + NODE_SIZE,
					nodeY + NODE_SIZE, 0x66000000);
		}
		if (node.usesInventoryItem()) {
			drawInventoryCount(context, node, nodeX, nodeY);
		}
		if (hovered) {
			context.drawBorder(nodeX - 1, nodeY - 1,
					NODE_SIZE + 2, NODE_SIZE + 2, 0xFFFFFFFF);
		}
	}

	private void drawTreeScrollbar(DrawContext context,
			SuitProfession profession) {
		int maxPanX = maxTreePanX(profession);
		if (maxPanX <= 0) {
			return;
		}
		int trackLeft = x + VIEW_X + 2;
		int trackRight = x + VIEW_X + VIEW_WIDTH - 2;
		int trackWidth = trackRight - trackLeft;
		int trackY = y + VIEW_Y + VIEW_HEIGHT - 3;
		context.fill(trackLeft, trackY, trackRight, trackY + 2, 0x66000000);
		int contentWidth = VIEW_WIDTH + maxPanX;
		int thumbWidth = Math.max(12,
				Math.round((float) VIEW_WIDTH / contentWidth * trackWidth));
		int thumbTravel = Math.max(1, trackWidth - thumbWidth);
		int thumbX = trackLeft + Math.round(
				(float) horizontalScroll / maxPanX * thumbTravel);
		context.fill(thumbX, trackY, thumbX + thumbWidth, trackY + 2,
				0xB8DCE4EE);
	}

	private static void drawLockIcon(DrawContext context,
			int nodeX, int nodeY) {
		context.fill(nodeX + 1, nodeY + 1,
				nodeX + NODE_SIZE - 1, nodeY + NODE_SIZE - 1,
				0xFF000000);
		context.drawTexture(TREE_TEXTURE,
				nodeX + 4, nodeY + 2,
				LOCK_U, LOCK_V, LOCK_WIDTH, LOCK_HEIGHT,
				TEXTURE_SIZE, TEXTURE_SIZE);
	}

	private void drawInventoryCount(DrawContext context,
			EquipmentTreeNode node, int nodeX, int nodeY) {
		if (client == null || client.player == null) {
			return;
		}
		int count = node.inventoryCount(client.player);
		if (count <= 0) {
			return;
		}
		String label = count > 99 ? "99+" : Integer.toString(count);
		int textX = nodeX + NODE_SIZE - textRenderer.getWidth(label);
		int textY = nodeY + 7;
		context.fill(textX - 1, textY - 1,
				nodeX + NODE_SIZE - 1, nodeY + NODE_SIZE - 1,
				0xB0000000);
		context.drawText(textRenderer, label, textX, textY,
				0xFFFFFFFF, true);
	}

	private void drawTintedNodeIcon(DrawContext context,
			EquipmentTreeNode node, int nodeX, int nodeY, float brightness) {
		ItemStack stack = node.iconStack();
		if (stack.isEmpty()) {
			return;
		}
		context.fill(nodeX + 1, nodeY + 1,
				nodeX + NODE_SIZE - 1, nodeY + NODE_SIZE - 1,
				0xFF000000);
		if (brightness < 0.999F) {
			context.setShaderColor(brightness, brightness, brightness, 1.0F);
		}
		try {
			context.drawItem(stack, nodeX, nodeY);
		} finally {
			if (brightness < 0.999F) {
				context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			}
		}
	}

	private void drawPlayerPreview(DrawContext context) {
		if (client == null || client.player == null) {
			return;
		}
		var player = client.player;
		int previous = ArmorDressingClientState.beginPlayerPreview(
				player.getId());
		context.enableScissor(
				x + PLAYER_X + 1, y + PLAYER_Y + 1,
				x + PLAYER_X + PLAYER_WIDTH - 1,
				y + PLAYER_Y + PLAYER_HEIGHT - 1);
		float oldBodyYaw = player.bodyYaw;
		float oldYaw = player.getYaw();
		float oldPitch = player.getPitch();
		float oldPreviousHeadYaw = player.prevHeadYaw;
		float oldHeadYaw = player.headYaw;
		try {
			player.bodyYaw = 180.0F;
			player.setYaw(180.0F);
			player.setPitch(0.0F);
			player.prevHeadYaw = 180.0F;
			player.headYaw = 180.0F;
			float spin = (Util.getMeasuringTimeMs() % 12000L)
					/ 12000.0F * 360.0F;
			float scale = ArmorPreviewConfig.scale() / player.getScale();
			Vector3f translation = new Vector3f(
					0.0F,
					player.getHeight() / 2.0F + 0.0625F * scale,
					0.0F);
			Quaternionf rotation = new Quaternionf()
					.rotateZ((float) Math.PI)
					.rotateY((float) Math.toRadians(spin));
			Quaternionf camera = new Quaternionf()
					.rotateX((float) Math.toRadians(8.0F));
			InventoryScreen.drawEntity(
					context,
					x + PLAYER_X + PLAYER_WIDTH / 2.0F
							+ ArmorPreviewConfig.x(),
					y + PLAYER_Y + PLAYER_HEIGHT / 2.0F
							+ ArmorPreviewConfig.y(),
					scale,
					translation,
					rotation,
					camera,
					player);
		} finally {
			player.bodyYaw = oldBodyYaw;
			player.setYaw(oldYaw);
			player.setPitch(oldPitch);
			player.prevHeadYaw = oldPreviousHeadYaw;
			player.headYaw = oldHeadYaw;
			ArmorDressingClientState.endPlayerPreview(previous);
			context.disableScissor();
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY,
			float delta) {
		updateActionButtons();
		syncProfessionViewport(armorDisplay());
		super.render(context, mouseX, mouseY, delta);
		EquipmentTreeNode hovered = nodeAt(mouseX, mouseY);
		if (hovered != null) {
			EquipmentTreeNode.ArmorDisplay armorDisplay = armorDisplay();
			List<Text> tooltip = new ArrayList<>();
			tooltip.add(hovered.displayName());
			Formatting roleColor =
					hovered.skillRole() == EquipmentTreeNode.SkillRole.RESERVED
							? Formatting.DARK_GRAY : Formatting.AQUA;
			tooltip.add(Text.translatable(
					"equipment_tree.mechaniciancombat.role."
							+ hovered.skillRole().name()
									.toLowerCase(java.util.Locale.ROOT))
					.formatted(roleColor));
			tooltip.add(Text.translatable(hovered.descriptionKey())
					.formatted(Formatting.GRAY));
			if (client != null && client.player != null) {
				EquipmentTreeNode.InstallationState state =
						hovered.installationState(
								client.player, armorDisplay);
				tooltip.add(installationStateText(
						client.player, hovered, armorDisplay, state));
				if (hovered.usesInventoryItem()) {
					int count = hovered.inventoryCount(client.player);
					if (count > 0) {
						tooltip.add(Text.translatable(
								"equipment_tree.mechaniciancombat.inventory_count",
								count).formatted(Formatting.GRAY));
					}
				}
				if (state == EquipmentTreeNode.InstallationState.ACTIVE) {
					List<EquipmentTreeNode> activeChildren =
							hovered.activeDescendants(client.player, armorDisplay);
					if (!activeChildren.isEmpty()) {
						MutableText joined = Text.empty();
						for (int i = 0; i < activeChildren.size(); i++) {
							if (i > 0) {
								joined.append(Text.literal(" / "));
							}
							joined.append(activeChildren.get(i).displayName());
						}
						tooltip.add(Text.translatable(
								hovered.usesSkillUnlockPolicy()
										? "equipment_tree.mechaniciancombat.cascade_clear"
										: "equipment_tree.mechaniciancombat.cascade_uninstall",
								joined).formatted(Formatting.GOLD));
					}
				}
			}
			if (hovered == EquipmentTreeNode.HERALD_FORTRESS) {
				String boundCode = com.tk.gun.item.BackpackUpgradeData
						.fortressCapsuleCode(armorDisplay.backpack());
				if (!boundCode.isEmpty()) {
					tooltip.add(Text.translatable(
							"tooltip.mechaniciancombat.fortress_capsule.bound",
							boundCode).formatted(Formatting.AQUA));
				} else {
					tooltip.add(Text.translatable(
							"equipment_tree.mechaniciancombat.herald_fortress_bind_hint")
							.formatted(Formatting.YELLOW));
				}
			}
			EquipmentTreeNode parent = hovered.parent();
			if (parent != null) {
				tooltip.add(Text.translatable(
						"equipment_tree.mechaniciancombat.parent",
						parent.displayName()).formatted(Formatting.DARK_GRAY));
			}
			if (hovered.isCoreNode()) {
				tooltip.add(Text.translatable(
						"equipment_tree.mechaniciancombat.core_hint")
						.formatted(Formatting.DARK_GRAY));
			} else if (client != null && client.player != null) {
				tooltip.addAll(hovered.unlockRequirement()
						.tooltipLines(client.player, hovered, armorDisplay));
			}
			context.drawTooltip(textRenderer, tooltip, mouseX, mouseY);
		} else {
			drawMouseoverTooltip(context, mouseX, mouseY);
		}
		ModGuiFadeOverlay.render(this, context);
	}

	private static Text installationStateText(
			net.minecraft.entity.player.PlayerEntity player,
			EquipmentTreeNode node,
			EquipmentTreeNode.ArmorDisplay armorDisplay,
			EquipmentTreeNode.InstallationState state) {
		return switch (state) {
			case ACTIVE -> Text.translatable(
					node.usesSkillUnlockPolicy()
							? "equipment_tree.mechaniciancombat.unlocked"
							: "equipment_tree.mechaniciancombat.selected")
					.formatted(Formatting.GREEN);
			case READY -> Text.translatable(
					node.usesSkillUnlockPolicy()
							? "equipment_tree.mechaniciancombat.ready_unlock"
							: "equipment_tree.mechaniciancombat.ready")
					.formatted(Formatting.YELLOW);
			case MISSING_PARENT -> Text.translatable(
					node.usesSkillUnlockPolicy()
							? "equipment_tree.mechaniciancombat.missing_parent_skill"
							: "equipment_tree.mechaniciancombat.missing_parent",
					node.parent() == null ? Text.empty()
							: node.parent().displayName())
					.formatted(Formatting.RED);
			case MISSING_RECEIVER -> Text.translatable(
					node.receiverRequirementKey())
					.formatted(Formatting.RED);
			case MISSING_ITEM -> {
				Text reason = node.unlockRequirement()
						.canUnlock(player, node, armorDisplay).reason();
				yield !reason.getString().isEmpty()
						? reason
						: Text.translatable(
								"equipment_tree.mechaniciancombat.missing_item",
								node.displayName()).formatted(Formatting.GOLD);
			}
		};
	}

	@Override
	protected void drawForeground(DrawContext context,
			int mouseX, int mouseY) {
	}

	private boolean isBackpackDisplayVisible() {
		if (client == null || client.player == null) {
			return false;
		}
		return BackpackPlatformClientState.isVisible(client.player);
	}

	private void updateActionButtons() {
		if (client == null || client.player == null) {
			return;
		}
		if (backpackToggleButton != null) {
			boolean canToggle = BackpackPlatformClientState.isUnlocked(
					client.player.getId())
					|| BackpackPlatform.isUnlocked(client.player);
			backpackToggleButton.visible = true;
			backpackToggleButton.active = canToggle;
			int tooltipState = !canToggle ? 0
					: (isBackpackDisplayVisible() ? 1 : 2);
			if (tooltipState != lastBackpackTooltipState) {
				lastBackpackTooltipState = tooltipState;
				String key = switch (tooltipState) {
					case 1 -> "screen.mechaniciancombat.equipment_tree.backpack_toggle.shown";
					case 2 -> "screen.mechaniciancombat.equipment_tree.backpack_toggle.hidden";
					default -> "screen.mechaniciancombat.equipment_tree.backpack_toggle.unavailable";
				};
				backpackToggleButton.setTooltip(Tooltip.of(
						Text.translatable(key)));
			}
		}
		if (unequipButton != null) {
			boolean canUnequip = com.tk.gun.item.MechanicianUndersuitItem
					.isWearingOuterSet(client.player);
			unequipButton.visible = true;
			unequipButton.active = canUnequip;
		}
	}

	private EquipmentTreeNode nodeAt(double mouseX, double mouseY) {
		if (!insideTreeViewport(mouseX, mouseY)) {
			return null;
		}
		SuitProfession profession = armorDisplay().profession();
		int localX = (int) Math.floor(mouseX) - x + horizontalScroll;
		int localY = (int) Math.floor(mouseY) - y;
		for (EquipmentTreeNode node : EquipmentTreeNode.nodesFor(profession)) {
			if (localX >= node.cellX()
					&& localX < node.cellX() + NODE_SIZE
					&& localY >= node.cellY()
					&& localY < node.cellY() + NODE_SIZE) {
				return node;
			}
		}
		return null;
	}

	private static int maxTreePanX(SuitProfession profession) {
		int maxRight = 0;
		for (EquipmentTreeNode node : EquipmentTreeNode.nodesFor(profession)) {
			maxRight = Math.max(maxRight, node.cellX() + NODE_SIZE);
		}
		int needed = maxRight + TREE_RIGHT_PADDING - (VIEW_X + VIEW_WIDTH);
		return clamp(needed, 0, Math.max(0, TEXTURE_SIZE - (VIEW_X + VIEW_WIDTH)));
	}

	private boolean insideTreeViewport(double mouseX, double mouseY) {
		return mouseX >= x + VIEW_X && mouseX < x + VIEW_X + VIEW_WIDTH
				&& mouseY >= y + VIEW_Y
				&& mouseY < y + VIEW_Y + VIEW_HEIGHT;
	}

	private static int clamp(int value, int minimum, int maximum) {
		return Math.max(minimum, Math.min(maximum, value));
	}

	public static void registerClientScreen() {
		try {
			Class<?> providerType = Arrays.stream(
							HandledScreens.class.getDeclaredClasses())
					.filter(Class::isInterface)
					.filter(type -> Arrays.stream(type.getDeclaredMethods())
							.anyMatch(method -> "create".equals(method.getName())
									|| method.getParameterCount() == 3))
					.findFirst()
					.orElseThrow(() -> new IllegalStateException(
							"HandledScreens.Provider not found"));
			Object provider = Proxy.newProxyInstance(
					EquipmentModificationScreen.class.getClassLoader(),
					new Class<?>[]{providerType},
					(proxy, method, args) -> {
						if ("create".equals(method.getName())) {
							return new EquipmentModificationScreen(
									(EquipmentModificationScreenHandler) args[0],
									(PlayerInventory) args[1],
									(Text) args[2]);
						}
						return null;
					});
			Method register = Arrays.stream(
							HandledScreens.class.getDeclaredMethods())
					.filter(method -> method.getParameterCount() == 2)
					.filter(method -> method.getParameterTypes()[0]
							.isAssignableFrom(
									net.minecraft.screen.ScreenHandlerType.class))
					.filter(method -> method.getParameterTypes()[1]
							== providerType)
					.findFirst()
					.orElseThrow(() -> new IllegalStateException(
							"HandledScreens.register not found"));
			register.setAccessible(true);
			register.invoke(null, EquipmentModificationScreenHandler.TYPE,
					provider);
		} catch (Throwable error) {
			com.tk.gun.TkGun.LOGGER.error(
					"[mechaniciancombat] Unable to register equipment modification screen",
					error);
		}
	}
}
