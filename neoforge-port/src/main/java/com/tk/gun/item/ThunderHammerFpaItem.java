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
import java.util.function.BiConsumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Hidden controller item used only by the Thunder Hammer first-person renderer. */
public final class ThunderHammerFpaItem extends Item implements GeoItem {
	private static final Map<String, RawAnimation> RAW =
			new ConcurrentHashMap<>();
	private static volatile DoubleConsumer clientTickListener = tick -> { };
	private static volatile Supplier<String> clientAnimationSupplier = () -> null;
	private static volatile DoubleSupplier clientSpeedSupplier = () -> 1.0D;
	private static volatile BiConsumer<String, String> clientParticleHandler =
			(effect, locator) -> { };
	private static volatile double lastIntegratedTick = 0.0D;

	public static double lastIntegratedTick() {
		return lastIntegratedTick;
	}

	public static void setClientBridge(DoubleConsumer tickListener,
									   Supplier<String> animationSupplier,
									   DoubleSupplier speedSupplier,
									   BiConsumer<String, String> particleHandler) {
		clientTickListener = tickListener != null ? tickListener : tick -> { };
		clientAnimationSupplier = animationSupplier != null ? animationSupplier : () -> null;
		clientSpeedSupplier = speedSupplier != null ? speedSupplier : () -> 1.0D;
		clientParticleHandler = particleHandler != null
				? particleHandler : (effect, locator) -> { };
	}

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
					clientTickListener.accept(state.getAnimationTick());
					String name = clientAnimationSupplier.get();
					if (name == null || name.isBlank()) {
						return PlayState.STOP;
					}
					return state.setAndContinue(rawFor(name));
				}) {
			private double lastRawTick = Double.NaN;
			private double integratedTick = 0.0D;

			@Override
			protected double adjustTick(double tick) {
				if (this.shouldResetTick) {
					if (getAnimationState() != State.STOPPED) {
						this.tickOffset = tick;
					}
					this.shouldResetTick = false;
					this.lastRawTick = tick;
					this.integratedTick = 0.0D;
					lastIntegratedTick = 0.0D;
					return 0.0D;
				}
				double speed = Math.max(0.0D, getAnimationSpeed());
				if (Double.isNaN(this.lastRawTick) || tick < this.lastRawTick) {
					this.lastRawTick = tick;
					this.integratedTick = Math.max(0.0D, tick - this.tickOffset) * speed;
					lastIntegratedTick = this.integratedTick;
					return this.integratedTick;
				}
				double dt = tick - this.lastRawTick;
				this.lastRawTick = tick;
				this.integratedTick += dt * speed;
				lastIntegratedTick = this.integratedTick;
				return this.integratedTick;
			}
		}
				.setAnimationSpeedHandler(item -> clientSpeedSupplier.getAsDouble())
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event ->
						clientParticleHandler.accept(
								event.getKeyframeData().getEffect(),
								event.getKeyframeData().getLocator())));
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
