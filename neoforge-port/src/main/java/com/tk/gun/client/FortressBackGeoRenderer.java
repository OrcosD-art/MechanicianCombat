package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

/**
 * Renders the stowed heavy cannon ({@code fortress_back}, {@code silent_storm_back},
 * or {@code veritas_back}) attached to the player's torso using the shared
 * {@code fortress_back.animation.json} Molang sway controller.
 */
public final class FortressBackGeoRenderer
		extends GeoObjectRenderer<FortressBackAnimatable> {
	private static final Identifier ANIMATION_ID =
			TkGun.id("animations/entity/fortress_back.animation.json");
	private static final Identifier FORTRESS_GUN_ID = TkGun.id("bowgun");
	private static final Identifier SILENT_STORM_ID =
			TkGun.id("abyssal_ancient_cannon");
	private static final Identifier VERITAS_ID =
			TkGun.id("veritas_et_justitia");

	private static FortressBackGeoRenderer fortressInstance;
	private static FortressBackGeoRenderer silentStormInstance;
	private static FortressBackGeoRenderer veritasInstance;

	private final Identifier textureId;

	private FortressBackGeoRenderer(Identifier modelId, Identifier textureId) {
		super(new GeoModel<>() {
			@Override
			public Identifier getModelResource(FortressBackAnimatable animatable) {
				return modelId;
			}

			@Override
			public Identifier getTextureResource(FortressBackAnimatable animatable) {
				return textureId;
			}

			@Override
			public Identifier getAnimationResource(FortressBackAnimatable animatable) {
				return ANIMATION_ID;
			}
		});
		this.textureId = textureId;
	}

	private static FortressBackGeoRenderer forGunId(Identifier gunId) {
		if (SILENT_STORM_ID.equals(gunId)) {
			if (silentStormInstance == null) {
				silentStormInstance = new FortressBackGeoRenderer(
						TkGun.id("geo/entity/silent_storm_back.geo.json"),
						TkGun.id("textures/entity/silent_storm_back.png"));
			}
			return silentStormInstance;
		}
		if (VERITAS_ID.equals(gunId)) {
			if (veritasInstance == null) {
				veritasInstance = new FortressBackGeoRenderer(
						TkGun.id("geo/entity/veritas_back.geo.json"),
						TkGun.id("textures/entity/veritas_back.png"));
			}
			return veritasInstance;
		}
		if (fortressInstance == null) {
			fortressInstance = new FortressBackGeoRenderer(
					TkGun.id("geo/entity/fortress_back.geo.json"),
					TkGun.id("textures/entity/fortress_back.png"));
		}
		return fortressInstance;
	}

	/**
	 * True when the player has any of the 3 heavy cannons in the offhand slot
	 * and is NOT actively holding it in heavy-gun stance.
	 */
	public static boolean shouldRenderStowedFortress(PlayerEntity player) {
		if (player == null || player.isInvisible()
				|| TkGun.isHeavyGunActive(player)) {
			return false;
		}
		ItemStack offhand = player.getOffHandStack();
		if (!TkGun.isHeavyCannon(offhand)) {
			return false;
		}
		Identifier gunId = TkGun.definition(offhand).id();
		return FORTRESS_GUN_ID.equals(gunId)
				|| SILENT_STORM_ID.equals(gunId)
				|| VERITAS_ID.equals(gunId);
	}

	public static void renderAttached(PlayerEntity player,
									  MatrixStack matrices,
									  VertexConsumerProvider consumers,
									  int light,
									  float tickDelta,
									  double chestCompYDeg,
									  double chestCompZDeg) {
		renderAttached(player, matrices, consumers, light, tickDelta,
				chestCompYDeg, chestCompZDeg, 0.0D);
	}

	public static void renderAttached(PlayerEntity player,
									  MatrixStack matrices,
									  VertexConsumerProvider consumers,
									  int light,
									  float tickDelta,
									  double chestCompYDeg,
									  double chestCompZDeg,
									  double torsoForwardPitchDeg) {
		ItemStack offhand = player.getOffHandStack();
		Identifier gunId = TkGun.definition(offhand).id();
		FortressBackGeoRenderer renderer = forGunId(gunId);
		FortressBackAnimatable animatable =
				FortressBackAnimatable.forPlayer(player);
		animatable.updateMotion(player, gunId, chestCompYDeg, chestCompZDeg,
				torsoForwardPitchDeg);
		RenderLayer layer = RenderLayer.getEntityCutoutNoCull(renderer.textureId);
		renderer.render(matrices, animatable, consumers, layer, null,
				light, tickDelta);
	}

	@Override
	public void preRender(MatrixStack poseStack,
						  FortressBackAnimatable animatable,
						  BakedGeoModel model,
						  VertexConsumerProvider bufferSource,
						  VertexConsumer buffer,
						  boolean isReRender,
						  float partialTick,
						  int packedLight,
						  int packedOverlay,
						  int colour) {
		this.objectRenderTranslations =
				new Matrix4f(poseStack.peek().getPositionMatrix());
		scaleModelForRender(this.scaleWidth, this.scaleHeight,
				poseStack, animatable, model, isReRender,
				partialTick, packedLight, packedOverlay);
	}
}
