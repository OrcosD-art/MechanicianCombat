package com.tk.gun.neoforge;

import io.wispforest.accessories.impl.ExpandedSimpleContainer;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/** Fabric platform adapters for Yarn-named third-party API overrides. */
public final class PlatformCompat {
	private PlatformCompat() {
	}

	public static boolean isNeoForge() {
		return false;
	}

	public static void registerServerLifecycleHooks() {
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents
				.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
						com.tk.gun.TkGunServer.onPlayerWorldTransition(player));
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents
				.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
						com.tk.gun.TkGunServer.onPlayerWorldTransition(newPlayer));
	}

	public static void registerClientFeatureRenderers() {
		ClientHooks.registerFeatureRenderers();
	}

	public static <T extends net.minecraft.entity.LivingEntity> void registerDefaultAttributes(
			net.minecraft.entity.EntityType<T> type,
			java.util.function.Supplier<net.minecraft.entity.attribute.DefaultAttributeContainer.Builder> builderSupplier) {
		net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry.register(
				type, builderSupplier.get());
	}

	private static final class ClientHooks {
		@SuppressWarnings({"rawtypes", "unchecked"})
		static void registerFeatureRenderers() {
			net.fabricmc.fabric.api.client.rendering.v1
					.LivingEntityFeatureRendererRegistrationCallback.EVENT.register(
					(entityType, renderer, registrationHelper, context) -> {
						if (renderer instanceof net.minecraft.client.render.entity.PlayerEntityRenderer playerRenderer) {
							registrationHelper.register(
									new com.tk.gun.client.FortressBackFeatureRenderer(
											(net.minecraft.client.render.entity.feature.FeatureRendererContext) playerRenderer));
							registrationHelper.register(
									new com.tk.gun.client.CombatBackpackFeatureRenderer(
											(net.minecraft.client.render.entity.feature.FeatureRendererContext) playerRenderer));
						}
					});
		}
	}

	public static <T extends ScreenHandler, D> ScreenHandlerType<T> createExtendedScreenHandlerType(
			ExtendedScreenHandlerType.ExtendedFactory<T, D> factory,
			PacketCodec<? super RegistryByteBuf, D> codec) {
		return new ExtendedScreenHandlerType<>(factory, codec);
	}

	public static ItemStack getAccessoryStack(ExpandedSimpleContainer inventory, int slot) {
		return inventory.getStack(slot);
	}

	public static void setAccessoryStack(ExpandedSimpleContainer inventory, int slot, ItemStack stack) {
		inventory.setStack(slot, stack);
	}

	public static void renderGeoItem(GeoItemRenderer<?> renderer, ItemStack stack,
			ModelTransformationMode mode, MatrixStack matrices,
			VertexConsumerProvider consumers, int light, int overlay) {
		renderer.render(stack, mode, matrices, consumers, light, overlay);
	}
}
