package com.tk.gun.client;

import com.tk.gun.block.ArmorDressingStationBlockEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Renders the mounted/dressing player's installed armor modules (C1 totem, C2
 * shoulder shield, C3 soul chain, T1 soul anchor, F1 boot thruster) and equipped
 * Combat Backpack (with all installed modules) directly onto the Armor Dressing
 * Station's standing player skeleton.
 */
public final class ArmorDressingStationEquipmentLayer
		extends GeoRenderLayer<ArmorDressingStationBlockEntity> {
	/** Station player stands on the 2 px platform, so waist is at y = 14 px. */
	private static final double STATION_WAIST_Y = 14.0D / 16.0D;

	public ArmorDressingStationEquipmentLayer(
			GeoRenderer<ArmorDressingStationBlockEntity> renderer) {
		super(renderer);
	}

	@Override
	public void renderForBone(MatrixStack matrices,
			ArmorDressingStationBlockEntity animatable, GeoBone bone,
			RenderLayer renderLayer, VertexConsumerProvider consumers,
			VertexConsumer buffer, float tickDelta, int light, int overlay) {
		String boneName = bone.getName();
		if (!"chest".equals(boneName)
				&& !"arm_left".equals(boneName)
				&& !"arm_right".equals(boneName)
				&& !"leg_left".equals(boneName)
				&& !"leg_right".equals(boneName)) {
			return;
		}
		ArmorDressingStationBlockEntity.Phase phase = animatable.phase();
		if (phase == ArmorDressingStationBlockEntity.Phase.INACTIVE) {
			return;
		}
		AbstractClientPlayerEntity player =
				ArmorDressingClientState.playerAt(animatable.getPos());
		if (player == null) {
			return;
		}
		boolean handoff = phase == ArmorDressingStationBlockEntity.Phase.ACTIVE
				&& ArmorDressingClientState.dressingHandoffActive(
						animatable.getPos());
		boolean dressingVisual = phase
				== ArmorDressingStationBlockEntity.Phase.DRESSING || handoff;
		boolean mounted = phase == ArmorDressingStationBlockEntity.Phase.ACTIVE
				&& animatable.getPos().equals(
						ArmorDressingClientState.mountedStationPos(
								player.getId()));
		if (!dressingVisual && !mounted) {
			return;
		}

		// 1. Render equipped armor sub-parts (C1, C2, C3, T1, F1) on matching bones.
		MechanicianArmorGeometry.renderStationPart(
				player, boneName, matrices, consumers, light);

		// 2. Render equipped Combat Backpack on the chest bone.
		if ("chest".equals(boneName)) {
			ItemStack backpack =
					BackpackPlatformClientState.renderStack(player);
			if (!backpack.isEmpty()) {
				matrices.push();
				try {
					matrices.translate(0.0D, STATION_WAIST_Y, 0.0D);
					CombatBackpackGeoRenderer renderer =
							CombatBackpackGeoRenderer.getForStack(backpack);
					if (renderer != null) {
						renderer.renderAttached(backpack, player, matrices,
								consumers, light, tickDelta);
					}
				} finally {
					matrices.pop();
				}
			}
		}
	}
}
