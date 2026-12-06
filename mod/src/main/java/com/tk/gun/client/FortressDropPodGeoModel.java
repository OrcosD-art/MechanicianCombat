package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.entity.FortressDropPodEntity;
import com.tk.gun.item.FortressCapsuleBindingData;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class FortressDropPodGeoModel extends GeoModel<FortressDropPodEntity> {
	private static final Identifier MODEL_FORTRESS =
			TkGun.id("geo/entity/fortress_drop_pod.geo.json");
	private static final Identifier MODEL_SILENT_STORM =
			TkGun.id("geo/entity/silent_storm_drop_pod.geo.json");
	private static final Identifier MODEL_VERITAS =
			TkGun.id("geo/entity/veritas_drop_pod.geo.json");

	private static final Identifier TEXTURE_FORTRESS =
			TkGun.id("textures/entity/fortress_drop_pod.png");
	private static final Identifier TEXTURE_SILENT_STORM =
			TkGun.id("textures/entity/silent_storm_drop_pod.png");
	private static final Identifier TEXTURE_VERITAS =
			TkGun.id("textures/entity/veritas_drop_pod.png");

	private static final Identifier ANIMATION_FORTRESS =
			TkGun.id("animations/entity/fortress_drop_pod.animation.json");
	private static final Identifier ANIMATION_SILENT_STORM =
			TkGun.id("animations/entity/silent_storm_drop_pod.animation.json");
	private static final Identifier ANIMATION_VERITAS =
			TkGun.id("animations/entity/veritas_drop_pod.animation.json");

	@Override
	public Identifier getModelResource(FortressDropPodEntity animatable) {
		int variant = animatable == null ? 0 : animatable.gunVariant();
		if (variant == FortressCapsuleBindingData.VARIANT_SILENT_STORM) {
			return MODEL_SILENT_STORM;
		}
		if (variant == FortressCapsuleBindingData.VARIANT_VERITAS) {
			return MODEL_VERITAS;
		}
		return MODEL_FORTRESS;
	}

	@Override
	public Identifier getTextureResource(FortressDropPodEntity animatable) {
		int variant = animatable == null ? 0 : animatable.gunVariant();
		if (variant == FortressCapsuleBindingData.VARIANT_SILENT_STORM) {
			return TEXTURE_SILENT_STORM;
		}
		if (variant == FortressCapsuleBindingData.VARIANT_VERITAS) {
			return TEXTURE_VERITAS;
		}
		return TEXTURE_FORTRESS;
	}

	@Override
	public Identifier getAnimationResource(FortressDropPodEntity animatable) {
		int variant = animatable == null ? 0 : animatable.gunVariant();
		if (variant == FortressCapsuleBindingData.VARIANT_SILENT_STORM) {
			return ANIMATION_SILENT_STORM;
		}
		if (variant == FortressCapsuleBindingData.VARIANT_VERITAS) {
			return ANIMATION_VERITAS;
		}
		return ANIMATION_FORTRESS;
	}

	@Override
	public RenderLayer getRenderType(FortressDropPodEntity animatable,
									 Identifier texture) {
		return RenderLayer.getEntityTranslucent(texture);
	}
}
