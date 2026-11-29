package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

/** Hidden GeckoLib hierarchy used only to evaluate ordinary player poses. */
public final class PlayerLocomotionRigModel
		extends DefaultedEntityGeoModel<PlayerLocomotionRig> {
	private BakedGeoModel isolatedModel;
	private BakedGeoModel isolatedSource;

	public PlayerLocomotionRigModel() {
		super(TkGun.id("player_locomotion_rig"));
	}

	@Override
	public BakedGeoModel getBakedModel(Identifier location) {
		BakedGeoModel source = super.getBakedModel(location);
		if (isolatedModel == null || isolatedSource != source) {
			isolatedSource = source;
			isolatedModel = GeoModelIsolation.copy(source);
		}
		getAnimationProcessor().setActiveModel(isolatedModel);
		return isolatedModel;
	}

	@Override
	public Identifier getTextureResource(PlayerLocomotionRig animatable,
			GeoRenderer<PlayerLocomotionRig> renderer) {
		AbstractClientPlayerEntity player = animatable.player();
		return player.getSkinTextures().texture();
	}
}
