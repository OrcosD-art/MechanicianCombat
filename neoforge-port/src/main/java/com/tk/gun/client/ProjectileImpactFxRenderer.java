package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.net.ProjectileImpactFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.AnchorLockRenderLayers;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Camera-facing world billboards for the ammo-specific projectile impacts.
 * Rendering here avoids the short particle packet distance without changing
 * generic near-range flame, smoke, critical or spark particles.
 */
public final class ProjectileImpactFxRenderer {
	private static final RenderLayer[][] LAYERS;

	static {
		ProjectileImpactFxPayload.Kind[] kinds =
				ProjectileImpactFxPayload.Kind.values();
		LAYERS = new RenderLayer[kinds.length][];
		for (ProjectileImpactFxPayload.Kind kind : kinds) {
			RenderLayer[] frames = new RenderLayer[kind.frameCount()];
			for (int frame = 0; frame < frames.length; frame++) {
				Identifier texture = TkGun.id(
						"textures/particle/" + kind.textureBase()
								+ "_" + frame + ".png");
				frames[frame] = AnchorLockRenderLayers.createDepthTested(
						texture, "mechaniciancombat_projectile_impact_"
								+ kind.textureBase() + "_" + frame);
			}
			LAYERS[kind.id()] = frames;
		}
	}

	private ProjectileImpactFxRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(
				ProjectileImpactFxRenderer::render);
	}

	private static void render(
			net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext context) {
		if (context.world() == null
				|| ProjectileImpactFxClientState.effects().isEmpty()) {
			return;
		}
		VertexConsumerProvider consumers = context.consumers();
		MatrixStack matrices = context.matrixStack();
		Matrix4f matrix = matrices.peek().getPositionMatrix();
		Vec3d camera = context.camera().getPos();
		Vector3f right = context.camera().getRotation()
				.transform(new Vector3f(1.0F, 0.0F, 0.0F));
		Vector3f up = context.camera().getRotation()
				.transform(new Vector3f(0.0F, 1.0F, 0.0F));
		long now = context.world().getTime();

		for (ProjectileImpactFxClientState.Effect effect
				: ProjectileImpactFxClientState.effects()) {
			int age = effect.age(now);
			if (age >= effect.kind().lifetimeTicks()) {
				continue;
			}
			int frame = Math.min(effect.kind().frameCount() - 1,
					age * effect.kind().frameCount()
							/ effect.kind().lifetimeTicks());
			float progress = MathHelper.clamp(
					(float) age / effect.kind().lifetimeTicks(),
					0.0F, 1.0F);
			int alpha = Math.round(255.0F
					* Math.max(0.0F, 1.0F - progress * progress));
			RenderLayer layer = LAYERS[effect.kind().id()][frame];
			VertexConsumer buffer = consumers.getBuffer(layer);
			drawBillboard(matrix, buffer,
					effect.position().subtract(camera),
					right, up,
					effect.kind().halfSize() * 2.0F, alpha);
			if (consumers
					instanceof VertexConsumerProvider.Immediate immediate) {
				immediate.draw(layer);
			}
		}
	}

	private static void drawBillboard(Matrix4f matrix, VertexConsumer buffer,
			Vec3d center, Vector3f right, Vector3f up, float size, int alpha) {
		float half = size * 0.5F;
		Vector3f left = new Vector3f(right).mul(-half);
		Vector3f rightSide = new Vector3f(right).mul(half);
		Vector3f down = new Vector3f(up).mul(-half);
		Vector3f top = new Vector3f(up).mul(half);
		Vec3d bottomLeft = center.add(left.x + down.x,
				left.y + down.y, left.z + down.z);
		Vec3d bottomRight = center.add(rightSide.x + down.x,
				rightSide.y + down.y, rightSide.z + down.z);
		Vec3d topRight = center.add(rightSide.x + top.x,
				rightSide.y + top.y, rightSide.z + top.z);
		Vec3d topLeft = center.add(left.x + top.x,
				left.y + top.y, left.z + top.z);
		vertex(matrix, buffer, bottomLeft, 0.0F, 1.0F, alpha);
		vertex(matrix, buffer, bottomRight, 1.0F, 1.0F, alpha);
		vertex(matrix, buffer, topRight, 1.0F, 0.0F, alpha);
		vertex(matrix, buffer, topLeft, 0.0F, 0.0F, alpha);
	}

	private static void vertex(Matrix4f matrix, VertexConsumer buffer,
			Vec3d point, float u, float v, int alpha) {
		buffer.vertex(matrix, (float) point.x, (float) point.y,
						(float) point.z)
				.color(255, 255, 255, alpha)
				.texture(u, v)
				.light(LightmapTextureManager.MAX_LIGHT_COORDINATE);
	}
}
