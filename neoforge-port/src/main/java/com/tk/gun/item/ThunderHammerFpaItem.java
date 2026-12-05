package com.tk.gun.item;

import com.tk.gun.client.ThunderHammerFirstPersonState;
import com.tk.gun.client.ThunderHammerParticleEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Hidden controller item used only by the Thunder Hammer first-person renderer. */
public final class ThunderHammerFpaItem extends Item implements GeoItem {
	private static final Map<String, RawAnimation> RAW =
			new ConcurrentHashMap<>();
	private final AnimatableInstanceCache animationCache =
			GeckoLibUtil.createInstanceCache(this);

	public ThunderHammerFpaItem(Settings settings) {
		super(settings);
	}

	@Override
	public void registerControllers(
			AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "hammer_fpa", 0,
				state -> {
					ThunderHammerFirstPersonState.animationTick(
							state.getAnimationTick());
					String name =
							ThunderHammerFirstPersonState.animationName();
					if (name == null || name.isBlank()) {
						return PlayState.STOP;
					}
					return state.setAndContinue(rawFor(name));
				})
				.setAnimationSpeedHandler(item ->
						ThunderHammerFirstPersonState.animationSpeed())
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event -> {
					if (MinecraftClient.getInstance().player != null) {
						String effect =
								event.getKeyframeData().getEffect();
						String animation =
								ThunderHammerFirstPersonState
										.animationName();
						boolean stage34Impact =
								"thunder_big".equals(effect)
								&& "GH-EX_ATK_stage3/4".equals(animation);
						if (!stage34Impact
								&& ("thunder".equals(effect)
										|| "thunder_big".equals(effect))
								&& animation != null
								&& animation.startsWith("GH-EX_ATK")) {
							return;
						}
						ThunderHammerParticleEvents.play(
								MinecraftClient.getInstance().player,
								effect,
								event.getKeyframeData().getLocator());
					}
				}));
	}

	private static RawAnimation rawFor(String name) {
		return RAW.computeIfAbsent(name, key -> isLooping(key)
				? RawAnimation.begin().thenLoop(key)
				: RawAnimation.begin().thenPlayAndHold(key));
	}

	private static boolean isLooping(String name) {
		return "idle".equals(name) || "GS_run".equals(name)
				|| "idle-gallop".equals(name)
				|| name.startsWith("GS_walk_");
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return animationCache;
	}
}
