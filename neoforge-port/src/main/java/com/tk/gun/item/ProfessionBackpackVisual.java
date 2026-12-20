package com.tk.gun.item;

import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Per-profession backpack model, texture, and animation visual contract.
 *
 * <p>Each {@link SuitProfession} binds a {@link ProfessionBackpackVisual} so
 * client renderers resolve profession-specific {@code .geo.json}, {@code .png},
 * and {@code .animation.json} assets without falling back to another
 * profession's model. Professions whose independent assets are not yet ready
 * return {@link #NONE}, hiding the backpack model while keeping all suit and
 * skill gameplay logic active.</p>
 */
public interface ProfessionBackpackVisual {
	/** Sentinel for professions without a dedicated backpack model/animation yet. */
	ProfessionBackpackVisual NONE = stack -> null;

	/**
	 * Immutable asset bundle for one resolved backpack model variant.
	 *
	 * @param variantKey              stable cache key for renderer and animation isolation
	 * @param modelLocation           GeckoLib {@code geo/.../*.geo.json} identifier
	 * @param textureLocation         base diffuse texture identifier
	 * @param animationLocation       primary {@code animations/.../*.animation.json} identifier
	 * @param extraAnimationLocations optional secondary animation files merged into the pose cache
	 * @param flameTextureLocation    optional animated thruster flame texture, or {@code null}
	 * @param emissiveTextureLocation optional full-bright animated overlay texture (e.g. Binder soul chain), or {@code null}
	 * @param staticModel             true when the model has no pose animation clips
	 * @param sharedModularGeo        true for the legacy shared modular backpack geo that needs cross-module bone hiding and locator sampling
	 */
	record AssetSpec(
			Identifier variantKey,
			Identifier modelLocation,
			Identifier textureLocation,
			Identifier animationLocation,
			List<Identifier> extraAnimationLocations,
			Identifier flameTextureLocation,
			Identifier emissiveTextureLocation,
			boolean staticModel,
			boolean sharedModularGeo) {
		public AssetSpec {
			Objects.requireNonNull(variantKey, "variantKey");
			Objects.requireNonNull(modelLocation, "modelLocation");
			Objects.requireNonNull(textureLocation, "textureLocation");
			Objects.requireNonNull(animationLocation, "animationLocation");
			extraAnimationLocations = extraAnimationLocations == null
					? List.of() : List.copyOf(extraAnimationLocations);
		}
	}

	/**
	 * Resolves the backpack visual asset bundle for the given suit or backpack
	 * stack, or {@code null} when no model/animation should be rendered.
	 */
	AssetSpec resolve(ItemStack backpackStack);

	/** Convenience factory for a profession with one unconditional asset bundle. */
	static ProfessionBackpackVisual fixed(AssetSpec spec) {
		Objects.requireNonNull(spec, "spec");
		return stack -> spec;
	}
}
