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

/** NeoForge platform adapters for Mojmap-named third-party API overrides. */
public final class PlatformCompat {
	private PlatformCompat() {
	}

	public static boolean isNeoForge() {
		return true;
	}

	public static void registerServerLifecycleHooks() {
		// Handled by NeoForgeBootstrap -> NeoForgeEventBridge.playerResync.
	}

	public static void registerClientFeatureRenderers() {
		// Handled by NeoForgeClientBootstrap.addLayers.
	}

	public static <T extends net.minecraft.entity.LivingEntity> void registerDefaultAttributes(
			net.minecraft.entity.EntityType<T> type,
			java.util.function.Supplier<net.minecraft.entity.attribute.DefaultAttributeContainer.Builder> builderSupplier) {
		net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry.register(
				type, () -> builderSupplier.get().build());
	}

	public static <T extends ScreenHandler, D> ScreenHandlerType<T> createExtendedScreenHandlerType(
			ExtendedScreenHandlerType.ExtendedFactory<T, D> factory,
			PacketCodec<? super RegistryByteBuf, D> codec) {
		return ExtendedScreenHandlerType.create(factory, codec);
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
