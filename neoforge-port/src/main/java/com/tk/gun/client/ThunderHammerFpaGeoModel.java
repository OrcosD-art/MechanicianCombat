package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.ThunderHammerFpaItem;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

/** Thunder Hammer rig geometry, texture and animation set. */
public final class ThunderHammerFpaGeoModel
		extends GeoModel<ThunderHammerFpaItem> {
	private static final Identifier MODEL =
			TkGun.id("geo/entity/thunder_hammer_rig.geo.json");
	private static final Identifier TEXTURE =
			TkGun.id("textures/entity/thunder_hammer.png");
	private static final Identifier ANIMATION =
			TkGun.id("animations/entity/thunder_hammer_rig.animation.json");

	@Override
	public Identifier getModelResource(ThunderHammerFpaItem animatable) {
		return MODEL;
	}

	@Override
	public Identifier getTextureResource(ThunderHammerFpaItem animatable) {
		return TEXTURE;
	}

	@Override
	public Identifier getAnimationResource(ThunderHammerFpaItem animatable) {
		return ANIMATION;
	}

	@Override
	public RenderLayer getRenderType(ThunderHammerFpaItem animatable,
			Identifier texture) {
		return RenderLayer.getEntityCutoutNoCull(texture);
	}
}
