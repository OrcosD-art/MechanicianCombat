package com.tk.gun.item;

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
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Hidden controller item used only by the Kinetic Sword first-person renderer. */
public final class KineticSwordFpaItem extends Item implements GeoItem {
	private static final Map<String, RawAnimation> RAW =
			new ConcurrentHashMap<>();
	private static volatile DoubleConsumer clientTickListener = tick -> { };
	private static volatile Supplier<String> clientAnimationSupplier = () -> null;
	private static volatile DoubleSupplier clientSpeedSupplier = () -> 1.0D;

	public static void setClientBridge(DoubleConsumer tickListener,
									   Supplier<String> animationSupplier,
									   DoubleSupplier speedSupplier) {
		clientTickListener = tickListener != null ? tickListener : tick -> { };
		clientAnimationSupplier = animationSupplier != null ? animationSupplier : () -> null;
		clientSpeedSupplier = speedSupplier != null ? speedSupplier : () -> 1.0D;
	}

	private final AnimatableInstanceCache animationCache =
			GeckoLibUtil.createInstanceCache(this);

	public KineticSwordFpaItem(Settings settings) {
		super(settings);
	}

	@Override
	public void registerControllers(
			AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "sword_fpa", 0,
				state -> {
					clientTickListener.accept(state.getAnimationTick());
					String name = clientAnimationSupplier.get();
					if (name == null || name.isBlank()) {
						return PlayState.STOP;
					}
					return state.setAndContinue(rawFor(name));
				})
				.setAnimationSpeedHandler(item -> clientSpeedSupplier.getAsDouble()));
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
