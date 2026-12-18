package com.tk.gun.client;

import com.tk.gun.TkGun;
import io.wispforest.accessories.api.client.AccessoryRenderer;
import io.wispforest.accessories.api.slot.SlotReference;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Accessories renderer for players using the vanilla player renderer.
 *
 * <p>Uses the same pure rigid-body waist-relative transform as
 * {@link FortressBackFeatureRenderer} (no negative scaling or item-centering
 * offsets), so the unified waist-relative backpack model aligns identically on
 * both vanilla and custom-rig players.</p>
 */
public final class CombatBackpackAccessoryRenderer implements AccessoryRenderer {
	private static final java.util.Set<String> ATTACH_DIAGNOSTICS =
			new java.util.HashSet<>();

	@Override
	@SuppressWarnings({"rawtypes", "unchecked"})
	public <M extends LivingEntity> void render(ItemStack stack, SlotReference reference,
												 MatrixStack matrices, EntityModel<M> model,
												 VertexConsumerProvider consumers, int light,
												 float limbAngle, float limbDistance, float tickDelta,
												 float animationProgress, float headYaw, float headPitch) {
		// Holding a gun/melee rig renders the backpack from CombatBackpackRigLayer.
		ItemStack renderStack =
				BackpackPlatformClientState.renderStack(reference.entity());
		if (renderStack.isEmpty()) {
			return;
		}
		if (reference.entity() instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.holdingGun(player)) {
			return;
		}
		if (!(model instanceof PlayerEntityModel playerModel)) {
			return;
		}
		net.minecraft.client.model.ModelTransform bodyTransform =
				playerModel.body.getTransform();
		String diagnosticKey = reference.entity().getId() + ":"
				+ JumpBackpackClientState.phase(reference.entity().getId());
		if (JumpBackpackClientState.isActive(reference.entity().getId())
				&& ATTACH_DIAGNOSTICS.add(diagnosticKey)) {
			TkGun.LOGGER.info(
					"[mechaniciancombat] backpack chest attach part=body pivot=({},{},{}) "
							+ "rotation=({},{},{})",
					bodyTransform.pivotX, bodyTransform.pivotY, bodyTransform.pivotZ,
					bodyTransform.pitch, bodyTransform.yaw, bodyTransform.roll);
		}
		matrices.push();
		try {
			// Vanilla body pivot is at shoulders (y=24 Bedrock) with +Y down;
			// translate 12 px down to waist (y=12) and rotate Z by 180 deg so
			// coordinates match Bedrock chest-relative space 1:1 with positive scale.
			playerModel.body.rotate(matrices);
			matrices.translate(0.0F, 12.0F / 16.0F, 0.0F);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180.0F));
			CombatBackpackGeoRenderer renderer =
					CombatBackpackGeoRenderer.getForStack(renderStack);
			if (renderer != null) {
				renderer.renderAttached(renderStack, reference.entity(), matrices,
						consumers, light, tickDelta);
			}
		} finally {
			matrices.pop();
		}
	}

	@Override
	public boolean shouldRenderInFirstPerson(net.minecraft.util.Arm arm, ItemStack stack,
											 SlotReference reference) {
		return false;
	}
}
