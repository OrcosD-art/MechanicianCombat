package com.tk.gun.client;

import com.tk.gun.client.rig.GeoModelIsolation;
import com.tk.gun.item.CombatBackpackItem;
import com.tk.gun.item.ProfessionBackpackVisual;
import com.tk.gun.item.SuitProfessionRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;

import java.util.Objects;

/**
 * Isolated GeckoLib {@link GeoModel} bound to one profession's
 * {@link ProfessionBackpackVisual.AssetSpec}.
 */
public final class CombatBackpackGeoModel extends GeoModel<CombatBackpackItem> {
	private final ProfessionBackpackVisual.AssetSpec assetSpec;
	private BakedGeoModel isolatedModel;
	private BakedGeoModel isolatedSource;

	public CombatBackpackGeoModel(ProfessionBackpackVisual.AssetSpec assetSpec) {
		this.assetSpec = Objects.requireNonNull(assetSpec, "assetSpec");
	}

	public CombatBackpackGeoModel(boolean banner) {
		this(banner
				? SuitProfessionRegistry.WARDEN_BANNER_BACKPACK_ASSET
				: SuitProfessionRegistry.GUNNER_BACKPACK_ASSET);
	}

	public ProfessionBackpackVisual.AssetSpec assetSpec() {
		return assetSpec;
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
		return assetSpec.modelLocation();
	}

	@Override
	public Identifier getTextureResource(CombatBackpackItem animatable) {
		return assetSpec.textureLocation();
	}

	@Override
	public Identifier getAnimationResource(CombatBackpackItem animatable) {
		return assetSpec.animationLocation();
	}

	@Override
	public RenderLayer getRenderType(CombatBackpackItem animatable, Identifier texture) {
		return RenderLayer.getEntityCutoutNoCull(texture);
	}
}
