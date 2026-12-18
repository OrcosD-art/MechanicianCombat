package com.tk.gun.neoforge;

import com.tk.gun.client.TkGunClient;
import com.tk.gun.client.NeoMechanicianArmorRenderLayer;
import com.tk.gun.client.ArmorIntegratedHud;
import com.tk.gun.mixin.PlayerEntityRendererLayerAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;

public final class NeoForgeClientBootstrap {
	private NeoForgeClientBootstrap() {
	}

	public static void initialize(IEventBus modBus) {
		modBus.addListener(NeoForgeClientBootstrap::clientSetup);
		modBus.addListener(NeoForgeClientBootstrap::keyMappings);
		modBus.addListener(NeoForgeClientBootstrap::menuScreens);
		modBus.addListener(NeoForgeClientBootstrap::particleProviders);
		modBus.addListener(NeoForgeClientBootstrap::entityRenderers);
		modBus.addListener(NeoForgeClientBootstrap::addLayers);
		NeoForge.EVENT_BUS.addListener(NeoForgeClientBootstrap::clientTick);
		NeoForge.EVENT_BUS.addListener(NeoForgeClientBootstrap::renderGui);
		NeoForge.EVENT_BUS.addListener(
				NeoForgeClientBootstrap::renderGuiLayer);
		NeoForge.EVENT_BUS.addListener(NeoForgeClientBootstrap::renderLevel);
	}

	private static void clientSetup(FMLClientSetupEvent event) {
		new TkGunClient().onInitializeClient();
	}

	private static void keyMappings(RegisterKeyMappingsEvent event) {
		// Force TkGunClient's static initializer to create its key bindings
		// before this event snapshots the helper list. NeoForge fires key
		// registration before FMLClientSetupEvent, so merely referencing the
		// helper here leaves the list empty and the X binding never reaches
		// the Controls screen or the input system.
		var backpackAction = TkGunClient.BACKPACK_ACTION_KEY;
		var helmetToggle = TkGunClient.HELMET_TOGGLE_KEY;
		KeyBindingHelper.KEY_BINDINGS.forEach(event::register);
		com.tk.gun.TkGun.LOGGER.info(
				"[mechaniciancombat] NeoForge keybindings registered: {}",
				KeyBindingHelper.KEY_BINDINGS.size());
	}

	private static void menuScreens(RegisterMenuScreensEvent event) {
		try {
			Method register = Arrays.stream(
							RegisterMenuScreensEvent.class.getDeclaredMethods())
					.filter(method -> method.getParameterCount() == 2
							&& method.getParameterTypes()[1].isInterface())
					.findFirst()
					.orElseThrow(() -> new IllegalStateException(
							"RegisterMenuScreensEvent.register not found"));
			Class<?> constructorType = register.getParameterTypes()[1];
			Object screenConstructor = Proxy.newProxyInstance(
					NeoForgeClientBootstrap.class.getClassLoader(),
					new Class<?>[]{constructorType},
					(proxy, method, args) -> {
						if (method.getDeclaringClass() == Object.class) {
							return switch (method.getName()) {
								case "toString" ->
										"mechaniciancombat:ammo_storage_screen";
								case "hashCode" -> System.identityHashCode(proxy);
								case "equals" -> proxy == args[0];
								default -> null;
							};
						}
						if (method.getParameterCount() == 4) {
							net.minecraft.text.Text title =
									(net.minecraft.text.Text) args[0];
							@SuppressWarnings("rawtypes")
							net.minecraft.screen.ScreenHandlerType type =
									(net.minecraft.screen.ScreenHandlerType) args[1];
							net.minecraft.client.MinecraftClient client =
									(net.minecraft.client.MinecraftClient) args[2];
							int syncId = (int) args[3];
							var inventory = client.player.getInventory();
							net.minecraft.screen.ScreenHandler handler =
									type.create(syncId, inventory);
							net.minecraft.client.gui.screen.Screen screen =
									createScreen(handler, inventory, title);
							if (screen == null) {
								return null;
							}
							client.player.currentScreenHandler = handler;
							client.setScreen(screen);
							return null;
						}
						if (method.getParameterCount() == 3) {
							return createScreen(args[0],
									(net.minecraft.entity.player.PlayerInventory) args[1],
									(net.minecraft.text.Text) args[2]);
						}
						return null;
					});
			java.util.List<net.minecraft.screen.ScreenHandlerType<?>>
					screenTypes = new java.util.ArrayList<>();
			screenTypes.add(
					com.tk.gun.screen.AmmoStorageScreenHandler.TYPE);
			screenTypes.add(com.tk.gun.screen
					.EquipmentModificationScreenHandler.TYPE);
			screenTypes.add(com.tk.gun.screen
					.RecipeEditorScreenHandler.TYPE);
			for (net.minecraft.screen.ScreenHandlerType<?> type :
					screenTypes) {
				register.invoke(event, type, screenConstructor);
			}
			com.tk.gun.client.screen.AmmoStorageScreen.markLoaderRegistered();
		} catch (Throwable throwable) {
			com.tk.gun.TkGun.LOGGER.error(
					"[mechaniciancombat] NeoForge 弹药环菜单注册失败",
					throwable);
		}
	}

	private static net.minecraft.client.gui.screen.Screen createScreen(
			Object handler, net.minecraft.entity.player.PlayerInventory inventory,
			net.minecraft.text.Text title) {
		if (handler instanceof com.tk.gun.screen.AmmoStorageScreenHandler ammo) {
			return new com.tk.gun.client.screen.AmmoStorageScreen(
					ammo, inventory, title);
		}
		if (handler instanceof com.tk.gun.screen
				.EquipmentModificationScreenHandler equipment) {
			return new com.tk.gun.client.screen.EquipmentModificationScreen(
					equipment, inventory, title);
		}
		if (handler instanceof com.tk.gun.screen.RecipeEditorScreenHandler recipe) {
			return new com.tk.gun.client.screen.RecipeEditorScreen(
					recipe, inventory, title);
		}
		return null;
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void particleProviders(RegisterParticleProvidersEvent event) {
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.HEAT_VENT,
				com.tk.gun.client.HeatVentParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.ENERGY_CONVERGE,
				com.tk.gun.client.EnergyParticle.MuzzleFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.EX_LAUNCH_CONVERGE,
				com.tk.gun.client.ExLaunchConvergeParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.ENERGY_XPLO,
				com.tk.gun.client.EnergyParticle.HitFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.EXPLOSIVE_BOLT_IMPACT,
				com.tk.gun.client.EnergyParticle.HitFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.MORTAR_AIRBURST,
				com.tk.gun.client.EnergyParticle.MortarAirburstFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.KINETIC_SWORD_EX3_DUST_PILLAR,
				com.tk.gun.client.KineticSwordDustPillarParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.MUZZLE_GLOW,
				com.tk.gun.client.MuzzleGlowParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.THRUSTER_GLOW,
				com.tk.gun.client.ThrusterGlowParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.CUTTING_EXPLO,
				com.tk.gun.client.EnergyParticle.CuttingFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.SONIC_BOOM,
				com.tk.gun.client.EnergyParticle.SonicBoomFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.GRAPESHOT_IMPACT,
				com.tk.gun.client.EnergyParticle.GrapeshotImpactFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.SLASH_HIT_1,
				com.tk.gun.client.EnergyParticle.SlashHitFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.SLASH_HIT_2,
				com.tk.gun.client.EnergyParticle.SlashHitFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.SLASH_HIT_3,
				com.tk.gun.client.EnergyParticle.SlashHitFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.KILL_SPARK,
				com.tk.gun.client.EnergyParticle.KillSparkFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.ROSE_QUARTZ_IMPACT,
				com.tk.gun.client.EnergyParticle.RoseQuartzImpactFactory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.ROSE_QUARTZ_TRAIL,
				com.tk.gun.client.GlowingRoseTrailParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.THUNDER,
				com.tk.gun.client.ThunderParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.THUNDER_BIG,
				com.tk.gun.client.ThunderBigParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.THUNDER_BIG_CHARGE,
				com.tk.gun.client.ThunderBigChargeParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.FLASH,
				com.tk.gun.client.FlashParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.GOLEM_ENERGY_CONVERGE,
				com.tk.gun.client.GolemEnergyParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.GOLEM_ENERGY_CONVERGE_2,
				com.tk.gun.client.GolemEnergyParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.WAR_BANNER_SPARK,
				com.tk.gun.client.WarBannerSparkParticle.Factory::new);
		NeoParticleRegistration.spriteSet(event,
				com.tk.gun.TkGunParticles.SKILL_SPARK,
				com.tk.gun.client.SkillSparkParticle.Factory::new);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void entityRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerEntityRenderer(com.tk.gun.TkGunServer.BOLT_ENTITY,
				com.tk.gun.client.entity.BoltProjectileRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.BULLET_ENTITY,
				com.tk.gun.client.entity.BulletRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.MOLTEN_TRIDENT_ENTITY,
				com.tk.gun.client.entity.MoltenTridentEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.MOLTEN_GOLEM,
				com.tk.gun.client.entity.MoltenGolemEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.FORTRESS_DROP_POD,
				com.tk.gun.client.entity.FortressDropPodEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.WAR_BANNER_ENTITY,
				com.tk.gun.client.entity.WarBannerEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.HUNTER_TURRET_ENTITY,
				com.tk.gun.client.entity.HunterTurretEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.HUNTER_SPEAR_RETURN_ENTITY,
				com.tk.gun.client.entity.HunterSpearReturnEntityRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.STEEL_ARROW_IMPACT_ENTITY,
				com.tk.gun.client.entity.SteelArrowImpactEntityRenderer::new);
		event.registerEntityRenderer(
				com.tk.gun.TkGunServer.ARMOR_DRESSING_PERFORMER_ENTITY,
				com.tk.gun.client.entity
						.ArmorDressingPerformerRenderer::new);
		event.registerEntityRenderer(com.tk.gun.TkGunServer.SOUL_ANCHOR_ENTITY,
				com.tk.gun.client.entity.SoulAnchorProjectileGeoRenderer::new);
		event.registerBlockEntityRenderer(
				com.tk.gun.TkGunServer.ARMOR_DRESSING_STATION_BLOCK_ENTITY,
				context -> new com.tk.gun.client.ArmorDressingStationRenderer());
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void addLayers(EntityRenderersEvent.AddLayers event) {
		for (var skin : event.getSkins()) {
			var renderer = event.getSkin(skin);
			((PlayerEntityRendererLayerAccessor) renderer)
					.mechaniciancombat$addFeature(
							new NeoMechanicianArmorRenderLayer(
									(FeatureRendererContext) renderer));
			((PlayerEntityRendererLayerAccessor) renderer)
					.mechaniciancombat$addFeature(
							new com.tk.gun.client.FortressBackFeatureRenderer(
									(FeatureRendererContext) renderer));
			((PlayerEntityRendererLayerAccessor) renderer)
					.mechaniciancombat$addFeature(
							new com.tk.gun.client
									.CombatBackpackFeatureRenderer(
									(FeatureRendererContext) renderer));
		}
	}

	private static void clientTick(ClientTickEvent.Post event) {
		MinecraftClient client = MinecraftClient.getInstance();
		for (ClientTickEvents.EndTick listener :
				ClientTickEvents.END_CLIENT_TICK.listeners()) {
			listener.onEndTick(client);
		}
	}

	private static void renderGui(RenderGuiEvent.Post event) {
		for (HudRenderCallback.HudRender listener : HudRenderCallback.EVENT.listeners()) {
			listener.onHudRender(event.getGuiGraphics(), event.getPartialTick());
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.currentScreen == null) {
			com.tk.gun.client.HelmetScreenCoverAnimation.render(
					event.getGuiGraphics(),
					event.getPartialTick().getTickDelta(false));
		}
	}

	private static void renderGuiLayer(RenderGuiLayerEvent.Pre event) {
		if (!ArmorIntegratedHud.shouldSuppressVanillaHud()) {
			return;
		}
		var layer = event.getName();
		if (layer.equals(VanillaGuiLayers.HOTBAR)
				|| layer.equals(VanillaGuiLayers.EXPERIENCE_BAR)
				|| layer.equals(VanillaGuiLayers.PLAYER_HEALTH)
				|| layer.equals(VanillaGuiLayers.ARMOR_LEVEL)
				|| layer.equals(VanillaGuiLayers.FOOD_LEVEL)
				|| layer.equals(VanillaGuiLayers.AIR_LEVEL)
				|| layer.equals(VanillaGuiLayers.VEHICLE_HEALTH)
				|| layer.equals(VanillaGuiLayers.JUMP_METER)
				|| layer.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)
				|| layer.equals(VanillaGuiLayers.EFFECTS)) {
			event.setCanceled(true);
		}
	}

	private static void renderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		WorldRenderContext context = new WorldRenderContext(
				client.world, event.getPoseStack(),
				client.getBufferBuilders().getEntityVertexConsumers(),
				event.getCamera(), event.getPartialTick());
		for (WorldRenderEvents.End listener :
				WorldRenderEvents.AFTER_ENTITIES.listeners()) {
			listener.onEnd(context);
		}
	}
}
