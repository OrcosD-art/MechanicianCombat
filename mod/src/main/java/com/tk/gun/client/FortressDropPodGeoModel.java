package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.entity.FortressDropPodEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class FortressDropPodGeoModel extends GeoModel<FortressDropPodEntity> {
	private static final Identifier MODEL =
			TkGun.id("geo/entity/fortress_drop_pod.geo.json");
	private static final Identifier TEXTURE =
			TkGun.id("textures/entity/fortress_drop_pod.png");
	private static final Identifier ANIMATION =
			TkGun.id("animations/entity/fortress_drop_pod.animation.json");

	@Override
	public Identifier getModelResource(FortressDropPodEntity animatable) {
		return MODEL;
	}

	@Override
	public Identifier getTextureResource(FortressDropPodEntity animatable) {
		return TEXTURE;
	}

	@Override
	public Identifier getAnimationResource(FortressDropPodEntity animatable) {
		return ANIMATION;
	}

	@Override
	public RenderLayer getRenderType(FortressDropPodEntity animatable,
									 Identifier texture) {
		return RenderLayer.getEntityTranslucent(texture);
	}
}
