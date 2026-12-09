package com.tk.gun.client;

import com.tk.gun.block.ArmorDressingStationBlock;
import com.tk.gun.block.ArmorDressingStationBlockEntity;
import com.tk.gun.item.ArmorPartItem;
import com.tk.gun.item.ArmorUpgradeData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.math.Direction;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public final class ArmorDressingStationRenderer
		extends GeoBlockRenderer<ArmorDressingStationBlockEntity> {
	private boolean hideLeftArmForShield;
	private boolean hideLowerBootsForThruster;
	private boolean renderingLegArmorBone;

	public ArmorDressingStationRenderer() {
		super(new ArmorDressingStationGeoModel());
		addRenderLayer(new ArmorDressingHeadSkinLayer(this));
		addRenderLayer(new ArmorDressingStationEquipmentLayer(this));
	}

	@Override
	protected Direction getFacing(ArmorDressingStationBlockEntity animatable) {
		var state = animatable.getCachedState();
		return state.contains(ArmorDressingStationBlock.FACING)
				? state.get(ArmorDressingStationBlock.FACING)
				: Direction.NORTH;
	}

	@Override
	public void renderRecursively(MatrixStack matrices,
			ArmorDressingStationBlockEntity animatable, GeoBone bone,
			RenderLayer renderType, VertexConsumerProvider consumers,
			VertexConsumer buffer, boolean isReRender, float tickDelta,
			int packedLight, int packedOverlay, int packedColor) {
		ArmorDressingStationBlockEntity.Phase phase = animatable.phase();
		if (bone.getParent() == null) {
			ArmorStationCreateAnimationRuntime.applyStationRoot(
					animatable, bone, tickDelta);
		}
		String boneName = bone.getName();
		if ("body".equals(boneName)) {
			var player = ArmorDressingClientState.playerAt(
					animatable.getPos());
			boolean mounted = player != null
					&& ArmorDressingClientState.mountedStationPos(
							player.getId()) != null;
			boolean handoff = ArmorDressingClientState
					.dressingHandoffActive(animatable.getPos());
			boolean showPlayer = phase == ArmorDressingStationBlockEntity.Phase.DRESSING
					|| phase == ArmorDressingStationBlockEntity.Phase.ACTIVE
							&& (mounted || handoff);
			float scale = showPlayer ? 1.0F : 0.0F;
			bone.setScaleX(scale);
			bone.setScaleY(scale);
			bone.setScaleZ(scale);
			if (showPlayer && player != null) {
				var chest = player.getEquippedStack(EquipmentSlot.CHEST);
				var feet = player.getEquippedStack(EquipmentSlot.FEET);
				boolean hasC2 = ArmorUpgradeData.hasPart(chest, ArmorPartItem.Kind.C2);
				if (player == MinecraftClient.getInstance().player) {
					hasC2 = hasC2 || ArmorAbilityClientState.shieldInstalled();
				}
				hideLeftArmForShield = hasC2;
				hideLowerBootsForThruster = ArmorUpgradeData.hasPart(
						feet, ArmorPartItem.Kind.F1);
			} else {
				hideLeftArmForShield = false;
				hideLowerBootsForThruster = false;
			}
		}
		if ("\u5de6\u81c2\u88c5\u7532".equals(boneName)) {
			bone.setHidden(hideLeftArmForShield);
		}
		boolean prevLegArmor = renderingLegArmorBone;
		if ("\u5de6\u817f\u88c5\u7532".equals(boneName)
				|| "\u53f3\u817f\u88c5\u7532".equals(boneName)) {
			renderingLegArmorBone = true;
		}
		try {
			ArmorStationHelmetPose.apply(animatable, bone, tickDelta);
			super.renderRecursively(matrices, animatable, bone, renderType,
					consumers, buffer, isReRender, tickDelta, packedLight,
					packedOverlay, packedColor);
		} finally {
			renderingLegArmorBone = prevLegArmor;
		}
	}

	@Override
	public void renderCube(MatrixStack matrices, GeoCube cube,
			VertexConsumer buffer, int packedLight, int packedOverlay,
			int colour) {
		// When F1 boot thruster is installed, skip the station's lower 6-px
		// base boot cube so boots_thruster.bbmodel replaces it without z-fighting.
		if (renderingLegArmorBone && hideLowerBootsForThruster
				&& cube.size().y >= 5.5D) {
			return;
		}
		super.renderCube(matrices, cube, buffer, packedLight, packedOverlay,
				colour);
	}
}
