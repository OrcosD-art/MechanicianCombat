package com.tk.gun.client.entity;

import com.tk.gun.TkGun;
import com.tk.gun.entity.BulletEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders {@code mechaniciancombat:bullet}: animated billboard projectiles for
 * standard ammo, plus the authored 3D {@code 迫击弹} shell model aligned tip-to-tail
 * along the parabolic trajectory for mortar shells.
 */
public class BulletRenderer extends EntityRenderer<BulletEntity> {
	private static final Identifier TEXTURE = Identifier.of("mechaniciancombat", "textures/entity/bullet.png");
	private static final Identifier CUTTING_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/cutting_bullet.png");
	private static final Identifier SCULK_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/sculk_bullet.png");
	private static final Identifier GRAPESHOT_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/grapeshot.png");
	private static final Identifier ROSE_QUARTZ_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/rose_quartz_bullet.png");
	private static final Identifier MORTAR_SHELL_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/mortar_shell.png");
	private static final int FRAMES = 4;
	private static final float FRAMES_PER_SECOND = 12.0F;
	private static final float SIZE = 3.0F;

	public BulletRenderer(EntityRendererFactory.Context context) {
		super(context);
	}

	@Override
	public void render(BulletEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		if (entity.isInvisible()) {
			return;
		}
		int style = entity.bulletStyle();
		if (style == BulletEntity.STYLE_TRAIL) {
			return;
		}
		if (style == BulletEntity.STYLE_MORTAR_SHELL) {
			renderMortarShell(entity, tickDelta, matrices, vertexConsumers, light);
			return;
		}
		Identifier texture = switch (style) {
			case BulletEntity.STYLE_CUTTING -> CUTTING_TEXTURE;
			case BulletEntity.STYLE_SCULK -> SCULK_TEXTURE;
			case BulletEntity.STYLE_GRAPESHOT -> GRAPESHOT_TEXTURE;
			case BulletEntity.STYLE_ROSE_QUARTZ -> ROSE_QUARTZ_TEXTURE;
			default -> TEXTURE;
		};
		int frames = style == BulletEntity.STYLE_SCULK ? 6
				: (style == BulletEntity.STYLE_GRAPESHOT ? 3 : FRAMES);
		float framesPerSecond = style == BulletEntity.STYLE_SCULK ? 10.0F
				: (style == BulletEntity.STYLE_GRAPESHOT
				? 60.0F / TkGun.GRAPESHOT_FLIGHT_TICKS
				: (style == BulletEntity.STYLE_ROSE_QUARTZ
				? FRAMES_PER_SECOND * 2.0F : FRAMES_PER_SECOND));
		float seconds = (entity.age() + tickDelta) / 20.0F;
		int frame = ((int) (seconds * framesPerSecond)) % frames;
		float v0 = frame / (float) frames;
		float v1 = (frame + 1) / (float) frames;
		float renderSize = style == BulletEntity.STYLE_GRAPESHOT ? 1.0F : SIZE;
		float half = renderSize / 2.0F;

		matrices.push();
		MatrixStack.Entry entry = matrices.peek();
		entry.getPositionMatrix().rotate(this.dispatcher.getRotation());
		Matrix4f m = entry.getPositionMatrix();
		VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(texture));
		vc.vertex(m, -half, -half, 0.0F).color(255, 255, 255, 255).texture(0.0F, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, half, -half, 0.0F).color(255, 255, 255, 255).texture(1.0F, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, half, half, 0.0F).color(255, 255, 255, 255).texture(1.0F, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, -half, half, 0.0F).color(255, 255, 255, 255).texture(0.0F, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		matrices.pop();
	}

	/**
	 * Renders the authored 2-cube mortar shell model ({@code down} tail at -Y,
	 * {@code top} tip at +Y) aligned head-to-tail along the parabolic velocity.
	 */
	private static void renderMortarShell(BulletEntity entity, float tickDelta,
										  MatrixStack matrices,
										  VertexConsumerProvider vertexConsumers,
										  int light) {
		Vec3d dir = entity.mortarTangent(tickDelta);
		Quaternionf rotation = new Quaternionf().rotateTo(
				new Vector3f(0.0F, 1.0F, 0.0F),
				new Vector3f((float) dir.x, (float) dir.y, (float) dir.z));

		matrices.push();
		matrices.multiply(rotation);
		MatrixStack.Entry entry = matrices.peek();
		VertexConsumer vc = vertexConsumers.getBuffer(
				RenderLayer.getEntityCutoutNoCull(MORTAR_SHELL_TEXTURE));
		float inv64 = 1.0F / 64.0F;
		float halfW = 1.5F / 16.0F;

		// Cube "down": from (6.5, 0, 6.5) to (9.5, 6, 9.5) centered at (8, 4, 8)
		float downY0 = -4.0F / 16.0F;
		float downY1 = 2.0F / 16.0F;
		drawBox(entry, vc, -halfW, downY0, -halfW, halfW, downY1, halfW,
				1.0F * inv64, 47.0F * inv64, 4.0F * inv64, 53.0F * inv64,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 47.0F * inv64,
				1.0F * inv64, 47.0F * inv64, 4.0F * inv64, 50.0F * inv64,
				true, true, light);

		// Cube "top": from (6.5, 6, 6.5) to (9.5, 8, 9.5) centered at (8, 4, 8)
		float topY0 = 2.0F / 16.0F;
		float topY1 = 4.0F / 16.0F;
		drawBox(entry, vc, -halfW, topY0, -halfW, halfW, topY1, halfW,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 46.0F * inv64,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 47.0F * inv64,
				0.0F, 0.0F, 0.0F, 0.0F,
				true, false, light);
		matrices.pop();
	}

	private static void drawBox(MatrixStack.Entry entry, VertexConsumer vc,
								float x0, float y0, float z0,
								float x1, float y1, float z1,
								float su0, float sv0, float su1, float sv1,
								float uu0, float uv0, float uu1, float uv1,
								float du0, float dv0, float du1, float dv1,
								boolean drawUp, boolean drawDown, int light) {
		// North (-Z)
		quad(entry, vc, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0,
				su0, sv0, su1, sv1, 0.0F, 0.0F, -1.0F, light);
		// South (+Z)
		quad(entry, vc, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1,
				su0, sv0, su1, sv1, 0.0F, 0.0F, 1.0F, light);
		// West (-X)
		quad(entry, vc, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0,
				su0, sv0, su1, sv1, -1.0F, 0.0F, 0.0F, light);
		// East (+X)
		quad(entry, vc, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1,
				su0, sv0, su1, sv1, 1.0F, 0.0F, 0.0F, light);
		if (drawUp) {
			quad(entry, vc, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
					uu0, uv0, uu1, uv1, 0.0F, 1.0F, 0.0F, light);
		}
		if (drawDown) {
			quad(entry, vc, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
					du0, dv0, du1, dv1, 0.0F, -1.0F, 0.0F, light);
		}
	}

	private static void quad(MatrixStack.Entry entry, VertexConsumer vc,
							 float x0, float y0, float z0,
							 float x1, float y1, float z1,
							 float x2, float y2, float z2,
							 float x3, float y3, float z3,
							 float u0, float v0, float u1, float v1,
							 float nx, float ny, float nz, int light) {
		vc.vertex(entry, x0, y0, z0).color(255, 255, 255, 255).texture(u0, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x1, y1, z1).color(255, 255, 255, 255).texture(u1, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x2, y2, z2).color(255, 255, 255, 255).texture(u1, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x3, y3, z3).color(255, 255, 255, 255).texture(u0, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
	}

	@Override
	public Identifier getTexture(BulletEntity entity) {
		return entity.bulletStyle() == BulletEntity.STYLE_MORTAR_SHELL
				? MORTAR_SHELL_TEXTURE : TEXTURE;
	}
}
