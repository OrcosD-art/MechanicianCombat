package com.tk.gun.client.rig;

import com.tk.gun.client.CombatBackpackGeoRenderer;
import com.tk.gun.client.BackpackPlatformClientState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Draws the unified waist-relative backpack on the {@code chest} bone of the custom player rig. */
public final class CombatBackpackRigLayer extends GeoRenderLayer<BowgunRig> {
	public CombatBackpackRigLayer(BowgunRigRenderer renderer) {
		super(renderer);
	}

	public static void clearCachedStack(int entityId) {
		// Stateless: equipped stack is queried directly each frame.
	}

	public static void clearAllCachedStacks() {
		// Stateless: equipped stack is queried directly each frame.
	}

	@Override
	public void renderForBone(MatrixStack matrices, BowgunRig animatable, GeoBone bone,
							  RenderLayer renderLayer, VertexConsumerProvider consumers,
							  VertexConsumer buffer, float tickDelta, int light, int overlay) {
		if (!"chest".equals(bone.getName())) {
			return;
		}
		Entity entity = ((BowgunRigRenderer) getRenderer()).getCurrentEntity();
		if (!(entity instanceof AbstractClientPlayerEntity player)) {
			return;
		}
		ItemStack stack = BackpackPlatformClientState.renderStack(player);
		if (stack.isEmpty()) {
			return;
		}
		matrices.push();
		try {
			// GeckoLib translates away from the chest bone's (0,12,0) pivot before
			// invoking renderForBone; shift back up 12 px to align with waist y=12.
			matrices.translate(0.0D, 12.0D / 16.0D, 0.0D);
			CombatBackpackGeoRenderer renderer =
					CombatBackpackGeoRenderer.getForStack(stack);
			if (renderer != null) {
				renderer.renderAttached(
						stack, player, matrices, consumers, light, tickDelta);
			}
		} finally {
			matrices.pop();
		}
	}
}
