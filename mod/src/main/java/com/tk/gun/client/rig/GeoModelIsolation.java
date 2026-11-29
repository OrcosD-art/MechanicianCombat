package com.tk.gun.client.rig;

import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.ArrayList;
import java.util.List;

/**
 * Creates a per-renderer copy of GeckoLib's resource-level baked model.
 *
 * <p>GeckoLib caches {@link BakedGeoModel} by resource id, so two players
 * holding the same weapon otherwise receive the exact same mutable
 * {@link GeoBone} objects. Each renderer then writes its own animation,
 * locator and visibility state into those shared bones, contaminating the
 * next player's render. Cubes are immutable and are shared; the mutable bone
 * hierarchy and transform snapshots are copied.</p>
 */
public final class GeoModelIsolation {
	private GeoModelIsolation() {
	}

	public static BakedGeoModel copy(BakedGeoModel source) {
		List<GeoBone> topLevel = new ArrayList<>(
				source.topLevelBones().size());
		for (GeoBone bone : source.topLevelBones()) {
			topLevel.add(copyBone(bone, null));
		}
		return new BakedGeoModel(List.copyOf(topLevel), source.properties());
	}

	private static GeoBone copyBone(GeoBone source, GeoBone parent) {
		GeoBone copy = new GeoBone(parent, source.getName(),
				source.getMirror(), source.getInflate(),
				source.shouldNeverRender(), source.getReset());
		copy.setPivotX(source.getPivotX());
		copy.setPivotY(source.getPivotY());
		copy.setPivotZ(source.getPivotZ());

		BoneSnapshot initial = source.getInitialSnapshot();
		if (initial == null) {
			copy.updatePosition(source.getPosX(), source.getPosY(),
					source.getPosZ());
			copy.updateRotation(source.getRotX(), source.getRotY(),
					source.getRotZ());
			copy.updateScale(source.getScaleX(), source.getScaleY(),
					source.getScaleZ());
		} else {
			copy.updatePosition(initial.getOffsetX(), initial.getOffsetY(),
					initial.getOffsetZ());
			copy.updateRotation(initial.getRotX(), initial.getRotY(),
					initial.getRotZ());
			copy.updateScale(initial.getScaleX(), initial.getScaleY(),
					initial.getScaleZ());
		}
		copy.getCubes().addAll(source.getCubes());
		for (GeoBone child : source.getChildBones()) {
			copy.getChildBones().add(copyBone(child, copy));
		}
		copy.saveInitialSnapshot();
		copy.resetStateChanges();
		return copy;
	}
}
