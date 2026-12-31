package com.tk.gun.client;

import com.tk.gun.TkGunServer;
import com.tk.gun.client.rig.ThunderHammerEffect;
import com.tk.gun.client.rig.ThunderHammerEffectItemLayer;
import com.tk.gun.item.ThunderHammerFpaItem;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoItemRenderer;

import java.util.Set;

/** Camera-space playback for the Thunder Hammer basic combat clips. */
public final class ThunderHammerFirstPersonRenderer
		extends GeoItemRenderer<ThunderHammerFpaItem> {
	private static final float CAMERA_HEAD_HEIGHT = 24.0F / 16.0F;
	private static final double FPA_OFFSET_X = 0.28D;
	private static final double FPA_OFFSET_Y = -0.31D;
	private static final double FPA_OFFSET_Z = -0.71D;
	private static final Set<String> HAMMER_BONES =
			Set.of("Great_hammer", "bone", "bone2", "bone3");
	private static ThunderHammerFirstPersonRenderer instance;
	private static String lastAnimation;
	private static long lastRevision = Long.MIN_VALUE;

	private ThunderHammerFirstPersonRenderer(ThunderHammerFpaItem item) {
		super(new ThunderHammerFpaGeoModel());
		this.animatable = item;
		addRenderLayer(new ThunderHammerEffectItemLayer(this));
	}

	public static void render(ClientPlayerEntity player, float tickDelta,
			MatrixStack matrices, VertexConsumerProvider consumers, int light) {
		if (!(TkGunServer.THUNDER_HAMMER_FPA_MODEL
				instanceof ThunderHammerFpaItem item)) {
			return;
		}
		if (instance == null) {
			instance = new ThunderHammerFirstPersonRenderer(item);
		}
		ThunderHammerFirstPersonState.Snapshot snapshot =
				ThunderHammerFirstPersonState.resolve(player);
		ThunderHammerFirstPersonState.update(snapshot);
		ItemStack stack = new ItemStack(item);
		instance.currentItemStack = stack;
		boolean animationChanged = !snapshot.animation().equals(lastAnimation);
		boolean actionClip = snapshot.animation().startsWith("GH_ATK_")
				|| (snapshot.animation().startsWith("GH-EX_")
						&& !"GH-EX_ATK_fall_slam".equals(snapshot.animation()))
				|| snapshot.animation().startsWith("GS_ATK_")
				|| "jump".equals(snapshot.animation())
				|| "GS_run_jump".equals(snapshot.animation())
				|| "fall-attack".equals(snapshot.animation())
				|| "GS_run_fall-attack".equals(snapshot.animation());
		if (animationChanged
				|| (actionClip && snapshot.revision() != lastRevision)) {
			String prevAnimation = lastAnimation;
			String nextAnimation = snapshot.animation();
			boolean gallopTransition =
					"idle_to_idle-gallop".equals(nextAnimation)
					|| "idle-gallop_to_idle".equals(nextAnimation)
					|| "idle-gallop_to_run".equals(nextAnimation)
					|| "GS_run_to_idle-gallop".equals(nextAnimation);
			boolean blendRecovery = animationChanged
					&& nextAnimation.endsWith("_back-idle");
			boolean leavingRecoveryToMove = animationChanged
					&& prevAnimation != null
					&& (prevAnimation.endsWith("_back-idle")
							|| "fall_back-idle".equals(prevAnimation)
							|| "idle-gallop_to_idle".equals(prevAnimation))
					&& (nextAnimation.startsWith("GS_walk_")
							|| "GS_run".equals(nextAnimation)
							|| "idle-gallop".equals(nextAnimation)
							|| "idle".equals(nextAnimation));
			boolean keepSnapshot = gallopTransition || blendRecovery || leavingRecoveryToMove;
			int blendTicks = leavingRecoveryToMove
					? ("idle".equals(nextAnimation) ? 2 : 4)
					: (gallopTransition || blendRecovery ? 1 : 0);
			lastAnimation = nextAnimation;
			lastRevision = snapshot.revision();
			var manager = item.getAnimatableInstanceCache()
					.getManagerForId(instance.getInstanceId(item));
			var controller = manager.getAnimationControllers()
					.get("hammer_fpa");
			if (controller != null) {
				controller.transitionLength(blendTicks);
				if (!keepSnapshot) {
					controller.forceAnimationReset();
				}
			}
			if (!keepSnapshot) {
				manager.clearSnapshotCache();
			}
		}
		ModelTransformationMode mode =
				player.getMainArm() == Arm.LEFT
						? ModelTransformationMode.FIRST_PERSON_LEFT_HAND
						: ModelTransformationMode.FIRST_PERSON_RIGHT_HAND;
		matrices.push();
		try {
			matrices.translate(FPA_OFFSET_X, FPA_OFFSET_Y, FPA_OFFSET_Z);
			com.tk.gun.neoforge.PlatformCompat.renderGeoItem(instance, stack, mode,
					matrices, consumers, light, OverlayTexture.DEFAULT_UV);
		} finally {
			matrices.pop();
		}
		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	@Override
	public void preRender(MatrixStack matrices,
			ThunderHammerFpaItem animatable, BakedGeoModel model,
			VertexConsumerProvider consumers, VertexConsumer buffer,
			boolean isReRender, float tickDelta, int packedLight,
			int packedOverlay, int colour) {
		itemRenderTranslations =
				new Matrix4f(matrices.peek().getPositionMatrix());
		scaleModelForRender(scaleWidth, scaleHeight, matrices, animatable,
				model, isReRender, tickDelta, packedLight, packedOverlay);
		matrices.translate(0.0F, -CAMERA_HEAD_HEIGHT, 0.0F);
	}

	@Override
	public void renderCubesOfBone(MatrixStack matrices, GeoBone bone,
			VertexConsumer buffer, int packedLight, int packedOverlay,
			int colour) {
		if (HAMMER_BONES.contains(bone.getName())) {
			super.renderCubesOfBone(matrices, bone, buffer,
					LightmapTextureManager.MAX_LIGHT_COORDINATE,
					packedOverlay, colour);
		}
	}

	@Override
	public void renderRecursively(MatrixStack matrices,
			ThunderHammerFpaItem animatable, GeoBone bone,
			RenderLayer renderType, VertexConsumerProvider consumers,
			VertexConsumer buffer, boolean isReRender, float tickDelta,
			int packedLight, int packedOverlay, int colour) {
		net.minecraft.entity.Entity fpPlayer =
				net.minecraft.client.MinecraftClient.getInstance().player;
		ThunderHammerEffect.apply(bone,
				fpPlayer,
				ThunderHammerFirstPersonState.animationName(),
				ThunderHammerFpaItem.lastIntegratedTick() / 20.0D);
		boolean hitstopJitterAdjusted = false;
		float savedHitstopRotX = bone.getRotX();
		float savedHitstopRotZ = bone.getRotZ();
		if (!isReRender && "Great_hammer".equals(bone.getName())
				&& MeleeImpactClientState.hitstopActive(fpPlayer)) {
			float jitter = MeleeImpactClientState
					.hitstopJitterRad(fpPlayer, tickDelta);
			bone.setRotX(savedHitstopRotX + jitter);
			bone.setRotZ(savedHitstopRotZ + jitter * 0.6F);
			hitstopJitterAdjusted = true;
		}
		super.renderRecursively(matrices, animatable, bone, renderType,
				consumers, buffer, isReRender, tickDelta,
				LightmapTextureManager.MAX_LIGHT_COORDINATE,
				packedOverlay, colour);
		if (hitstopJitterAdjusted) {
			bone.setRotX(savedHitstopRotX);
			bone.setRotZ(savedHitstopRotZ);
		}
		if (!isReRender && net.minecraft.client.MinecraftClient
				.getInstance().player != null
				&& ("effects".equals(bone.getName())
						|| "EFFECT_1".equals(bone.getName())
						|| "EFFECT_2".equals(bone.getName()))) {
			net.minecraft.client.MinecraftClient client =
					net.minecraft.client.MinecraftClient.getInstance();
			org.joml.Vector3d local = bone.getWorldPosition();
			// First-person item bones are in camera-local view space (+X right,
			// +Y up, -Z forward). Transform into world space and enforce a safe
			// forward distance so close-range hammer particles never clip the lens.
			double lx = local.x;
			double ly = local.y;
			double lz = local.z;
			if (lz > -0.90D) {
				lz = -0.90D;
			}
			var camera = client.gameRenderer.getCamera();
			org.joml.Vector3f rotated = camera.getRotation().transform(
					new org.joml.Vector3f((float) lx, (float) ly, (float) lz));
			net.minecraft.util.math.Vec3d worldPos = camera.getPos().add(
					rotated.x, rotated.y, rotated.z);
			com.tk.gun.client.rig.BowgunRigRenderer
					.acceptFirstPersonEffectPosition(
							client.player.getId(),
							bone.getName(),
							worldPos);
		}
	}
}
