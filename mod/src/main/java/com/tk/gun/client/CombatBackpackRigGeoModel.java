package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.client.rig.GeoModelIsolation;
import com.tk.gun.item.CombatBackpackItem;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;

public final class CombatBackpackRigGeoModel extends GeoModel<CombatBackpackItem> {
	private static final Identifier MODEL =
			TkGun.id("geo/entity/combat_backpack_rig.geo.json");
	private static final Identifier ANIMATION =
			TkGun.id("animations/entity/combat_backpack.animation.json");
	private static final Identifier BANNER_MODEL =
			TkGun.id("geo/entity/war_banner_backpack_rig.geo.json");
	private static final Identifier BANNER_TEXTURE =
			TkGun.id("textures/entity/war_banner_backpack.png");
	private static final Identifier BANNER_ANIMATION =
			TkGun.id("animations/entity/war_banner_backpack.animation.json");
	private final boolean banner;
	private BakedGeoModel isolatedModel;
	private BakedGeoModel isolatedSource;

	public CombatBackpackRigGeoModel() {
		this(false);
	}

	public CombatBackpackRigGeoModel(boolean banner) {
		this.banner = banner;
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
	public Identifier getModelResource(CombatBackpackItem animatable) {
		return banner ? BANNER_MODEL : MODEL;
	}

	@Override
	public Identifier getTextureResource(CombatBackpackItem animatable) {
		return banner ? BANNER_TEXTURE : animatable.textureLocation();
	}

	@Override
	public Identifier getAnimationResource(CombatBackpackItem animatable) {
		return banner ? BANNER_ANIMATION : ANIMATION;
	}

	@Override
	public RenderLayer getRenderType(CombatBackpackItem animatable, Identifier texture) {
		return RenderLayer.getEntityCutoutNoCull(texture);
	}
}
