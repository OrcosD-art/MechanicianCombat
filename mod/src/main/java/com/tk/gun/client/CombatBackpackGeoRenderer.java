package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.CombatBackpackAnimation;
import com.tk.gun.item.CombatBackpackItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.cache.texture.AnimatableTexture;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified {@link GeoObjectRenderer} for the combat backpack and war-banner
 * replacement model across all three render contexts:
 * <ul>
 *   <li>Vanilla player renderer ({@link CombatBackpackAccessoryRenderer})</li>
 *   <li>Custom player rig ({@link com.tk.gun.client.rig.CombatBackpackRigLayer})</li>
 *   <li>Modification table 3D preview ({@link com.tk.gun.client.screen.BackpackModificationTableScreen})</li>
 * </ul>
 *
 * <p>Uses a single waist-relative ({@code y = 12}) coordinate frame with zero
 * item-centering offsets, conditional flame rendering (only when a jump thruster
 * is equipped), cached scaled flame cubes, and zero-regex O(1) locator sampling.</p>
 */
public final class CombatBackpackGeoRenderer
		extends GeoObjectRenderer<CombatBackpackItem> {
	private static final Identifier FLAME_TEXTURE =
			TkGun.id("textures/entity/combat_backpack_flame.png");
	/**
	 * Base geometry uses a 48x48 atlas while combat_backpack_flame.png is a
	 * 16x48 3-frame blaze flipbook synced at 8 FPS (125 ms/frame) with the
	 * F1 boot thruster's effect cubes.
	 */
	private static final float FLAME_U_SCALE = 3.0F;
	private static final int FLAME_FRAME_COUNT = 3;
	private static final long FLAME_FRAME_MS = 125L;
	private static final Set<String> MISSILE_PORT_BONES = Set.of(
			"port1_left", "port2_left", "port3_left",
			"port1_right", "port2_right", "port3_right");
	/**
	 * Offset that maps the unified waist-relative backpack model into the exact
	 * GUI preview frame previously produced by the legacy shifted geo +
	 * GeoItemRenderer (+0.5, +0.51, +0.5) centering.
	 */
	private static final float PREVIEW_OFFSET_X = 0.75F;
	private static final float PREVIEW_OFFSET_Y = -0.24F;
	private static final float PREVIEW_OFFSET_Z = 0.375F;

	private static CombatBackpackGeoRenderer standardInstance;
	private static CombatBackpackGeoRenderer bannerInstance;

	private static final Map<Integer, Vec3d> FRONT_POSITIONS = new HashMap<>();
	private static final Map<Integer, Vec3d> FRONT_LOCAL_OFFSETS = new HashMap<>();
	private static final Map<Integer, Long> FRONT_SAMPLE_TICKS = new HashMap<>();
	private static final Map<Integer, Vec3d> REAR_POSITIONS = new HashMap<>();
	private static final Map<Integer, Vec3d> REAR_LOCAL_OFFSETS = new HashMap<>();
	private static final Map<Integer, Long> REAR_SAMPLE_TICKS = new HashMap<>();
	private static final Map<Integer, Vec3d> SUMMON_LOCATORS = new HashMap<>();
	private static final Map<Integer, Long> SUMMON_LOCATOR_TICKS = new HashMap<>();
	private static final Map<Integer, Map<String, Vec3d>> MISSILE_PORT_POSITIONS =
			new HashMap<>();
	private static final Map<Integer, Long> MISSILE_PORT_TICKS = new HashMap<>();
	private static final Map<Integer, Vec3d> CANONICAL_FRONT_OFFSETS = new HashMap<>();
	private static final Map<Integer, AimFilter> AIM_FILTERS = new HashMap<>();
	private static final Set<String> POSE_ISOLATION_DIAGNOSTICS = new HashSet<>();
	private static final Map<GeoCube, GeoCube[]> SCALED_FLAME_CUBES =
			new IdentityHashMap<>();

	private static final double AIM_DEADBAND_COS =
			Math.cos(Math.toRadians(2.0D));
	private static final double AIM_SMOOTHING = 0.25D;

	private LivingEntity currentEntity;
	private boolean previewMode;
	private boolean suppressC3Cubes;
	private boolean autoAimCubesOnly;
	private boolean allowAutoAimCubeRender;
	private boolean flamePass;
	private boolean attachedCoreInstalled;
	private boolean attachedMissileBox;
	private BackpackUpgradeData.LauncherType attachedLauncherType =
			BackpackUpgradeData.LauncherType.NONE;
	private boolean attachedJumpThruster;

	private static final class AimFilter {
		int targetId = -1;
		long tick = -1L;
		Vec3d direction = Vec3d.ZERO;
	}

	private CombatBackpackGeoRenderer(GeoModel<CombatBackpackItem> model) {
		super(model);
	}

	public static CombatBackpackGeoRenderer get(boolean banner) {
		if (banner) {
			if (bannerInstance == null) {
				bannerInstance = new CombatBackpackGeoRenderer(
						new CombatBackpackGeoModel(true));
			}
			return bannerInstance;
		}
		if (standardInstance == null) {
			standardInstance = new CombatBackpackGeoRenderer(
					new CombatBackpackGeoModel(false));
		}
		return standardInstance;
	}

	public static CombatBackpackGeoRenderer getAccessory(boolean banner) {
		return get(banner);
	}

	public static CombatBackpackGeoRenderer getRig(boolean banner) {
		return get(banner);
	}

	public static CombatBackpackGeoRenderer getPreview(boolean banner) {
		return get(banner);
	}

	public static boolean usesBannerBackpack(ItemStack stack) {
		return BackpackUpgradeData.canUseLauncher(stack)
				&& BackpackUpgradeData.launcherType(stack)
						== BackpackUpgradeData.LauncherType.BATTLE_BANNER;
	}

	public static void clearPoseDiagnostics() {
		POSE_ISOLATION_DIAGNOSTICS.clear();
	}

	/** Removes all cached locators and aim filters for a departed/reset player. */
	public static void evictPlayer(int playerId) {
		FRONT_POSITIONS.remove(playerId);
		FRONT_LOCAL_OFFSETS.remove(playerId);
		FRONT_SAMPLE_TICKS.remove(playerId);
		REAR_POSITIONS.remove(playerId);
		REAR_LOCAL_OFFSETS.remove(playerId);
		REAR_SAMPLE_TICKS.remove(playerId);
		SUMMON_LOCATORS.remove(playerId);
		SUMMON_LOCATOR_TICKS.remove(playerId);
		MISSILE_PORT_POSITIONS.remove(playerId);
		MISSILE_PORT_TICKS.remove(playerId);
		CANONICAL_FRONT_OFFSETS.remove(playerId);
		AIM_FILTERS.remove(playerId);
	}

	/** Evicts cached entries for entities that are no longer loaded in the client world. */
	public static void pruneMissingEntities(MinecraftClient client) {
		if (client == null || client.world == null) {
			return;
		}
		Set<Integer> stale = null;
		for (Integer id : FRONT_POSITIONS.keySet()) {
			if (client.world.getEntityById(id) == null) {
				if (stale == null) {
					stale = new HashSet<>();
				}
				stale.add(id);
			}
		}
		for (Integer id : AIM_FILTERS.keySet()) {
			if (client.world.getEntityById(id) == null) {
				if (stale == null) {
					stale = new HashSet<>();
				}
				stale.add(id);
			}
		}
		for (Integer id : MISSILE_PORT_POSITIONS.keySet()) {
			if (client.world.getEntityById(id) == null) {
				if (stale == null) {
					stale = new HashSet<>();
				}
				stale.add(id);
			}
		}
		for (Integer id : SUMMON_LOCATORS.keySet()) {
			if (client.world.getEntityById(id) == null) {
				if (stale == null) {
					stale = new HashSet<>();
				}
				stale.add(id);
			}
		}
		if (stale != null) {
			for (Integer id : stale) {
				evictPlayer(id);
			}
		}
	}

	/**
	 * Entity ids are only unique inside one client world. Clear cached locator
	 * samples when the world/session changes so a reused remote id cannot
	 * inherit another player's launcher position or animation phase.
	 */
	public static void clearSessionCaches() {
		FRONT_POSITIONS.clear();
		FRONT_LOCAL_OFFSETS.clear();
		FRONT_SAMPLE_TICKS.clear();
		REAR_POSITIONS.clear();
		REAR_LOCAL_OFFSETS.clear();
		REAR_SAMPLE_TICKS.clear();
		SUMMON_LOCATORS.clear();
		SUMMON_LOCATOR_TICKS.clear();
		MISSILE_PORT_POSITIONS.clear();
		MISSILE_PORT_TICKS.clear();
		CANONICAL_FRONT_OFFSETS.clear();
		AIM_FILTERS.clear();
		POSE_ISOLATION_DIAGNOSTICS.clear();
		SCALED_FLAME_CUBES.clear();
	}

	/**
	 * Draws the selected backpack in the modification table GUI while forcing
	 * the Maintenance pose via the deterministic bone sampler.
	 */
	public void renderMaintenancePreview(
			ItemStack stack,
			MatrixStack matrices,
			VertexConsumerProvider consumers,
			int light,
			int overlay) {
		if (!(stack.getItem() instanceof CombatBackpackItem item)) {
			return;
		}
		this.currentEntity = null;
		this.previewMode = true;
		this.attachedLauncherType = BackpackUpgradeData.canUseLauncher(stack)
				? BackpackUpgradeData.launcherType(stack)
				: BackpackUpgradeData.LauncherType.NONE;
		this.attachedJumpThruster = this.attachedLauncherType
				== BackpackUpgradeData.LauncherType.JUMP_THRUSTER;
		this.attachedCoreInstalled = BackpackUpgradeData.hasCore(stack);
		this.attachedMissileBox = BackpackUpgradeData.canUseMissileBox(stack);
		this.flamePass = false;
		matrices.push();
		try {
			net.minecraft.client.render.DiffuseLighting.disableGuiDepthLighting();
			matrices.translate(PREVIEW_OFFSET_X, PREVIEW_OFFSET_Y, PREVIEW_OFFSET_Z);
			Identifier texture = getTextureLocation(item);
			RenderLayer layer = getRenderType(item, texture, consumers, 0.0F);
			VertexConsumer buffer = consumers.getBuffer(layer);
			render(matrices, item, consumers, layer, buffer, light, 0.0F);
			if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
				immediate.draw();
			}
			com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
			net.minecraft.client.render.DiffuseLighting.enableGuiDepthLighting();
		} finally {
			matrices.pop();
			this.previewMode = false;
			this.attachedLauncherType = BackpackUpgradeData.LauncherType.NONE;
			this.attachedJumpThruster = false;
			this.attachedCoreInstalled = false;
			this.attachedMissileBox = false;
			this.flamePass = false;
		}
	}

	public void renderAttached(ItemStack stack, LivingEntity entity, MatrixStack matrices,
							   VertexConsumerProvider consumers, int light, float tickDelta) {
		if (!(stack.getItem() instanceof CombatBackpackItem item)) {
			return;
		}
		this.currentEntity = entity;
		this.previewMode = false;
		CombatBackpackAnimation.setRenderingPlayer(entity.getId());
		BackpackUpgradeData.LauncherType syncedType =
				CombatBackpackClientState.launcherType(entity.getId());
		BackpackUpgradeData.LauncherType installedType =
				BackpackUpgradeData.canUseLauncher(stack)
						? BackpackUpgradeData.launcherType(stack)
						: BackpackUpgradeData.LauncherType.NONE;
		this.attachedLauncherType = installedType
						!= BackpackUpgradeData.LauncherType.NONE
				? installedType : syncedType;
		this.attachedJumpThruster = this.attachedLauncherType
				== BackpackUpgradeData.LauncherType.JUMP_THRUSTER;
		this.attachedCoreInstalled = BackpackUpgradeData.hasCore(stack);
		this.attachedMissileBox = BackpackUpgradeData.canUseMissileBox(stack);
		CombatBackpackAnimation.setManualJumpRendering(true);
		try {
			Identifier texture = getTextureLocation(item);
			RenderLayer layer = getRenderType(item, texture, consumers, tickDelta);
			VertexConsumer buffer = consumers.getBuffer(layer);
			render(matrices, item, consumers, layer, buffer, light, tickDelta);
			// Only run the second animated-flame pass when a jump thruster is
			// installed AND flames are active (synced with boot thruster effect:
			// active flight, swimming pose, or boot slow-fall cushioning).
			if (this.attachedJumpThruster && !usesBannerBackpack(stack)
					&& isBackpackFlameActive(entity)) {
				this.flamePass = true;
				RenderLayer flameLayer = RenderLayer.getEntityCutoutNoCull(FLAME_TEXTURE);
				VertexConsumer flameBuffer = consumers.getBuffer(flameLayer);
				render(matrices, item, consumers, flameLayer, flameBuffer, light, tickDelta);
			}
		} finally {
			CombatBackpackAnimation.clearRenderingPlayer();
			this.currentEntity = null;
			this.attachedLauncherType = BackpackUpgradeData.LauncherType.NONE;
			this.attachedJumpThruster = false;
			this.attachedCoreInstalled = false;
			this.attachedMissileBox = false;
			this.flamePass = false;
		}
	}

	@Override
	public void preRender(MatrixStack poseStack,
						  CombatBackpackItem animatable,
						  BakedGeoModel model,
						  VertexConsumerProvider bufferSource,
						  VertexConsumer buffer,
						  boolean isReRender,
						  float partialTick,
						  int packedLight,
						  int packedOverlay,
						  int colour) {
		// Omit GeoObjectRenderer's default (+0.5, +0.51, +0.5) centering offset so
		// the model renders strictly at the caller's waist-relative origin.
		this.objectRenderTranslations =
				new Matrix4f(poseStack.peek().getPositionMatrix());
		scaleModelForRender(this.scaleWidth, this.scaleHeight,
				poseStack, animatable, model, isReRender,
				partialTick, packedLight, packedOverlay);
	}

	@Override
	public void actuallyRender(MatrixStack matrices, CombatBackpackItem animatable,
							   BakedGeoModel model, RenderLayer renderType,
							   VertexConsumerProvider consumers, VertexConsumer buffer,
							   boolean isReRender, float tickDelta, int packedLight,
							   int packedOverlay, int colour) {
		// Always pass isReRender=true so GeckoLib's shared item AnimationController
		// never overwrites bones driven by CombatBackpackPoseAnimation.
		super.actuallyRender(matrices, animatable, model, renderType, consumers,
				buffer, true, tickDelta, packedLight, packedOverlay, colour);
		if (attachedJumpThruster && currentEntity != null) {
			CombatBackpackAnimation.Phase phase =
					CombatBackpackAnimation.phase(currentEntity.getId());
			String key = currentEntity.getId() + ":" + phase + ":"
					+ (flamePass ? "flame" : "body");
			if (POSE_ISOLATION_DIAGNOSTICS.add(key)) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] backpack pose isolated player={} phase={} clip={} "
								+ "pass={} geckoController=skipped manualSampler=on ageTicks={}",
						currentEntity.getId(), phase,
						CombatBackpackPoseAnimation.clipName(
								phase, attachedJumpThruster),
						flamePass ? "flame" : "body",
						CombatBackpackClientState.animationAgeTicks(
								currentEntity.getId(), tickDelta));
			}
		}
	}

	private static boolean isBackpackFlameActive(LivingEntity entity) {
		if (entity == null) {
			return false;
		}
		int entityId = entity.getId();
		JumpBackpackClientState.Phase jumpPhase =
				JumpBackpackClientState.phase(entityId);
		if (jumpPhase == JumpBackpackClientState.Phase.READY_TO_FLY
				|| jumpPhase == JumpBackpackClientState.Phase.FLYING) {
			return true;
		}
		CombatBackpackAnimation.Phase backpackPhase =
				CombatBackpackAnimation.phase(entityId);
		if (jumpPhase != JumpBackpackClientState.Phase.FALLING
				&& (backpackPhase == CombatBackpackAnimation.Phase.READY_TO_FLY
						|| backpackPhase == CombatBackpackAnimation.Phase.FLYING)) {
			return true;
		}
		if (entity.isSwimming()
				|| entity.getPose() == net.minecraft.entity.EntityPose.SWIMMING) {
			return true;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client != null && entity == client.player) {
			return ArmorAbilityClientState.bootSlowFallActive();
		}
		return !entity.isOnGround()
				&& entity.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SLOW_FALLING);
	}

	@Override
	public void updateAnimatedTextureFrame(CombatBackpackItem animatable) {
		if (flamePass) {
			// Driven deterministically at 8 FPS via flipbook UV shift in scaledFlameCube.
			return;
		}
		super.updateAnimatedTextureFrame(animatable);
	}

	@Override
	public void renderCube(MatrixStack matrices, GeoCube cube, VertexConsumer buffer,
						   int packedLight, int packedOverlay, int colour) {
		if (flamePass) {
			int frame = (int) ((net.minecraft.util.Util.getMeasuringTimeMs()
					/ FLAME_FRAME_MS) % FLAME_FRAME_COUNT);
			super.renderCube(matrices, scaledFlameCube(cube, frame), buffer,
					LightmapTextureManager.MAX_LIGHT_COORDINATE,
					packedOverlay, colour);
			return;
		}
		super.renderCube(matrices, cube, buffer, packedLight, packedOverlay, colour);
	}

	private static GeoCube scaledFlameCube(GeoCube source, int frame) {
		GeoCube[] frames = SCALED_FLAME_CUBES.get(source);
		if (frames == null) {
			frames = new GeoCube[FLAME_FRAME_COUNT];
			for (int i = 0; i < FLAME_FRAME_COUNT; i++) {
				frames[i] = scaleFlameUvs(source, i);
			}
			SCALED_FLAME_CUBES.put(source, frames);
		}
		return frames[frame];
	}

	private static GeoCube scaleFlameUvs(GeoCube cube, int frame) {
		float vOffset = frame / (float) FLAME_FRAME_COUNT;
		GeoQuad[] source = cube.quads();
		GeoQuad[] scaled = new GeoQuad[source.length];
		for (int i = 0; i < source.length; i++) {
			GeoQuad quad = source[i];
			if (quad == null) {
				continue;
			}
			GeoVertex[] vertices = quad.vertices();
			GeoVertex[] updated = new GeoVertex[vertices.length];
			for (int j = 0; j < vertices.length; j++) {
				GeoVertex vertex = vertices[j];
				updated[j] = new GeoVertex(vertex.position(),
						vertex.texU() * FLAME_U_SCALE,
						vertex.texV() + vOffset);
			}
			scaled[i] = new GeoQuad(updated, quad.normal(), quad.direction());
		}
		return new GeoCube(scaled, cube.pivot(), cube.rotation(), cube.size(),
				cube.inflate(), cube.mirror());
	}

	@Override
	public void renderRecursively(MatrixStack matrices, CombatBackpackItem animatable, GeoBone bone,
								  RenderLayer renderType, VertexConsumerProvider consumers,
								  VertexConsumer buffer, boolean isReRender, float tickDelta,
								  int packedLight, int packedOverlay, int colour) {
		boolean coreInstalled = attachedCoreInstalled;
		boolean launcherInstalled = attachedLauncherType
				!= BackpackUpgradeData.LauncherType.NONE;
		boolean autoLauncher = attachedLauncherType
				== BackpackUpgradeData.LauncherType.AUTO;
		boolean summonLauncher = attachedLauncherType
				== BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
		boolean battleBanner = attachedLauncherType
				== BackpackUpgradeData.LauncherType.BATTLE_BANNER;
		boolean jumpThruster = attachedJumpThruster;
		if (previewMode) {
			CombatBackpackPoseAnimation.apply(bone,
					battleBanner
							? CombatBackpackAnimation.Phase.BANNER_CD
							: CombatBackpackAnimation.Phase.MAINTENANCE,
					0.0D, false);
			bone.setHidden(false);
		} else if (currentEntity != null) {
			if (battleBanner) {
				CombatBackpackPoseAnimation.apply(bone,
						CombatBackpackAnimation.Phase.BANNER_CD, 0.0D, false);
				bone.setHidden(false);
			} else {
				double seconds = CombatBackpackClientState.animationAgeTicks(
						currentEntity.getId(), tickDelta) / 20.0D;
				CombatBackpackAnimation.Phase posePhase =
						CombatBackpackAnimation.phase(currentEntity.getId());
				if (isBannerPhase(posePhase)) {
					posePhase = CombatBackpackAnimation.Phase.READY;
				}
				CombatBackpackPoseAnimation.apply(bone,
						posePhase, seconds,
						jumpThruster);
				if (!jumpThruster && "B".equals(bone.getName())) {
					bone.setScaleX(1.0F);
					bone.setScaleY(1.0F);
					bone.setScaleZ(1.0F);
					bone.setHidden(false);
				}
				if (attachedMissileBox) {
					CombatBackpackPoseAnimation.applyMissileOverlay(bone,
							CombatBackpackAnimation.missilePhase(
									currentEntity.getId()),
							CombatBackpackClientState.missileAnimationAgeTicks(
									currentEntity.getId(), tickDelta) / 20.0D);
				}
			}
		}
		Quaternionf aimRotation = null;
		if (currentEntity != null && launcherInstalled && !summonLauncher
				&& !jumpThruster && !battleBanner
				&& CombatBackpackAnimation.phase(currentEntity.getId())
				== CombatBackpackAnimation.Phase.AIM) {
			if (autoLauncher && "C3".equals(bone.getName())) {
				bone.updateRotation(0.0F, 0.0F, 0.0F);
			} else if ((!autoLauncher && "C3".equals(bone.getName()))
					|| (autoLauncher && "auto_C3".equals(bone.getName()))) {
				aimRotation = calculateAimRotation(matrices, currentEntity, bone);
				if (aimRotation != null) {
					Vector3f euler = aimRotation.getEulerAnglesZYX(new Vector3f());
					bone.updateRotation((float) Math.toDegrees(euler.x()),
							(float) Math.toDegrees(euler.y()),
							(float) Math.toDegrees(euler.z()));
				}
			}
		}
		switch (bone.getName()) {
			case "A", "B" -> bone.setHidden(jumpThruster);
			case "core" -> bone.setHidden(!coreInstalled);
			case "C1", "C2", "C3" ->
					bone.setHidden(!launcherInstalled || autoLauncher
							|| summonLauncher || jumpThruster
							|| battleBanner);
			case "auto_C1" -> bone.setHidden(!autoLauncher);
			case "auto_ejector", "auto_box", "auto_sight", "auto_barrel" ->
					bone.setHidden(!autoLauncher);
			case "summon_C1", "summon_C2", "summon_C3", "summon_locator" ->
					bone.setHidden(!summonLauncher);
			case "jet_bar", "jet_F", "jet_F2", "jet_right", "jet_left" ->
					bone.setHidden(!jumpThruster);
			case "jet_F2_flame", "jet_right_flame", "jet_left_flame" ->
					bone.setHidden(!jumpThruster);
			default -> {
			}
		}
		if (aimRotation != null) {
			renderC3Independently(matrices, bone, buffer, packedLight, packedOverlay,
					colour, aimRotation);
			boolean previousSuppress = suppressC3Cubes;
			boolean previousAutoAimCubesOnly = autoAimCubesOnly;
			boolean previousAllowAutoAimCubeRender = allowAutoAimCubeRender;
			suppressC3Cubes = true;
			autoAimCubesOnly = autoLauncher && "auto_C3".equals(bone.getName());
			allowAutoAimCubeRender = false;
			try {
				super.renderRecursively(matrices, animatable, bone, renderType, consumers,
						buffer, isReRender, tickDelta, packedLight, packedOverlay, colour);
			} finally {
				suppressC3Cubes = previousSuppress;
				autoAimCubesOnly = previousAutoAimCubesOnly;
				allowAutoAimCubeRender = previousAllowAutoAimCubeRender;
			}
		} else {
			super.renderRecursively(matrices, animatable, bone, renderType, consumers, buffer,
					isReRender, tickDelta, packedLight, packedOverlay, colour);
		}
		if (currentEntity != null && !flamePass && !previewMode) {
			recordLocator(matrices, bone, currentEntity, autoLauncher);
			if ("summon_locator".equals(bone.getName())) {
				Vector3d position = bone.getWorldPosition();
				SUMMON_LOCATORS.put(currentEntity.getId(),
						new Vec3d(position.x, position.y, position.z));
				SUMMON_LOCATOR_TICKS.put(currentEntity.getId(),
						currentEntity.getWorld().getTime());
			}
		}
	}

	private static boolean isBannerPhase(
			CombatBackpackAnimation.Phase phase) {
		return phase == CombatBackpackAnimation.Phase.BANNER_READY
				|| phase == CombatBackpackAnimation.Phase.BANNER_AIM
				|| phase == CombatBackpackAnimation.Phase.BANNER_CD;
	}

	@Override
	public void renderCubesOfBone(MatrixStack matrices, GeoBone bone, VertexConsumer buffer,
								  int packedLight, int packedOverlay, int colour) {
		boolean flameBone = bone.getName().endsWith("_flame");
		if (flamePass != flameBone) {
			return;
		}
		boolean autoLauncher = attachedLauncherType
				== BackpackUpgradeData.LauncherType.AUTO;
		boolean summonLauncher = attachedLauncherType
				== BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
		boolean battleBanner = attachedLauncherType
				== BackpackUpgradeData.LauncherType.BATTLE_BANNER;
		boolean jumpThruster = attachedJumpThruster;
		if (!attachedMissileBox && (bone.getName().startsWith("missile_")
				|| MISSILE_PORT_BONES.contains(bone.getName()))) {
			return;
		}
		if (("C3".equals(bone.getName()) || "auto_C3".equals(bone.getName()))
				&& suppressC3Cubes) {
			return;
		}
		if (autoLauncher && autoAimCubesOnly
				&& ("auto_ejector".equals(bone.getName())
						|| "auto_box".equals(bone.getName())
						|| "auto_sight".equals(bone.getName())
						|| "auto_barrel".equals(bone.getName()))) {
			return;
		}
		if (autoLauncher && "auto_C3".equals(bone.getName())
				&& !allowAutoAimCubeRender) {
			return;
		}
		if (jumpThruster && ("A".equals(bone.getName())
				|| "B".equals(bone.getName()))) {
			return;
		}
		if (!jumpThruster && "jet_bar".equals(bone.getName())) {
			return;
		}
		if ((autoLauncher || summonLauncher || jumpThruster || battleBanner)
				&& ("C1".equals(bone.getName())
				|| "C2".equals(bone.getName())
				|| "C3".equals(bone.getName()))) {
			return;
		}
		super.renderCubesOfBone(matrices, bone, buffer, packedLight, packedOverlay, colour);
	}

	private void renderC3Independently(MatrixStack matrices, GeoBone bone,
									   VertexConsumer buffer, int packedLight,
									   int packedOverlay, int colour,
									   Quaternionf rotation) {
		boolean previousAllowAutoAimCubeRender = allowAutoAimCubeRender;
		allowAutoAimCubeRender = true;
		matrices.push();
		try {
			RenderUtil.translateMatrixToBone(matrices, bone);
			RenderUtil.translateToPivotPoint(matrices, bone);
			matrices.multiply(rotation);
			RenderUtil.scaleMatrixForBone(matrices, bone);
			RenderUtil.translateAwayFromPivotPoint(matrices, bone);
			renderCubesOfBone(matrices, bone, buffer, packedLight, packedOverlay, colour);
		} finally {
			matrices.pop();
			allowAutoAimCubeRender = previousAllowAutoAimCubeRender;
		}
	}

	private static Quaternionf calculateAimRotation(MatrixStack matrices, LivingEntity entity,
													 GeoBone c3) {
		int targetId = CombatBackpackClientState.targetEntityId(entity.getId());
		if (targetId < 0) {
			AIM_FILTERS.remove(entity.getId());
			return null;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		net.minecraft.entity.Entity targetEntity = client.world == null ? null
				: client.world.getEntityById(targetId);
		if (targetEntity == null) {
			AIM_FILTERS.remove(entity.getId());
			return null;
		}
		Vec3d targetWorld = targetEntity.getBoundingBox().getCenter();
		Vec3d aimOrigin = entity.getBoundingBox().getCenter();
		Vec3d aimAxis = targetWorld.subtract(aimOrigin);
		if (aimAxis.lengthSquared() < 1.0E-8D) {
			return null;
		}
		Vec3d filteredDirection = filterAimDirection(
				entity.getId(), targetId, aimAxis.normalize(),
				entity.getWorld().getTime());

		String frontName = "auto_C3".equals(c3.getName()) ? "auto_front" : "front";
		String rearName = frontName.equals("auto_front") ? "auto_rear" : "rear";
		GeoBone front = findBoneRecursive(c3, frontName);
		GeoBone rear = findBoneRecursive(c3, rearName);
		Vector3f localAxis = front != null && rear != null
				? new Vector3f(
						front.getPivotX() - rear.getPivotX(),
						front.getPivotY() - rear.getPivotY(),
						front.getPivotZ() - rear.getPivotZ()).normalize()
				: new Vector3f(0.0F, 0.0F, -1.0F);
		Matrix3f parentNormal = new Matrix3f(matrices.peek().getNormalMatrix());
		Vector3f targetInParent = parentNormal.invert().transform(
				new Vector3f((float) filteredDirection.x,
						(float) filteredDirection.y, (float) filteredDirection.z))
				.normalize();
		return new Quaternionf().rotationTo(localAxis, targetInParent);
	}

	private static Vec3d filterAimDirection(int playerId, int targetId,
											 Vec3d current, long tick) {
		AimFilter filter = AIM_FILTERS.computeIfAbsent(playerId,
				ignored -> new AimFilter());
		if (filter.targetId != targetId) {
			filter.targetId = targetId;
			filter.tick = tick;
			filter.direction = current;
			return current;
		}
		if (filter.tick == tick) {
			return filter.direction;
		}
		filter.tick = tick;
		if (filter.direction.lengthSquared() < 1.0E-8D
				|| filter.direction.dotProduct(current) >= AIM_DEADBAND_COS) {
			return filter.direction;
		}
		filter.direction = filter.direction.multiply(1.0D - AIM_SMOOTHING)
				.add(current.multiply(AIM_SMOOTHING))
				.normalize();
		return filter.direction;
	}

	private static GeoBone findBoneRecursive(GeoBone root, String name) {
		if (root == null) {
			return null;
		}
		if (name.equals(root.getName())) {
			return root;
		}
		for (GeoBone child : root.getChildBones()) {
			GeoBone found = findBoneRecursive(child, name);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private void recordLocator(MatrixStack matrices, GeoBone bone, LivingEntity entity,
			boolean autoLauncher) {
		String boneName = bone.getName();
		String activeFront = autoLauncher ? "auto_front" : "front";
		String activeRear = autoLauncher ? "auto_rear" : "rear";
		boolean isFront = activeFront.equals(boneName);
		boolean isRear = !isFront && activeRear.equals(boneName);
		boolean isMissilePort = !isFront && !isRear
				&& attachedMissileBox && MISSILE_PORT_BONES.contains(boneName);
		if (!isFront && !isRear && !isMissilePort) {
			return;
		}
		matrices.push();
		Vector3f renderedPosition;
		try {
			RenderUtil.prepMatrixForBone(matrices, bone);
			Vector4f point = matrices.peek().getPositionMatrix()
					.transform(new Vector4f(0.0F, 0.0F, 0.0F, 1.0F));
			renderedPosition = new Vector3f(point.x, point.y, point.z);
		} finally {
			matrices.pop();
		}
		Vec3d camera = MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
		Vec3d renderSpace = new Vec3d(
				renderedPosition.x, renderedPosition.y, renderedPosition.z);
		Vec3d worldPos = chooseLocatorWorldPosition(entity, renderSpace, camera);
		Vec3d delta = worldPos.subtract(entity.getPos());
		Vec3d local = rotateY(delta, -entity.getBodyYaw());
		if (isFront) {
			FRONT_POSITIONS.put(entity.getId(), worldPos);
			FRONT_LOCAL_OFFSETS.put(entity.getId(), local);
			FRONT_SAMPLE_TICKS.put(entity.getId(), entity.getWorld().getTime());
			if (autoLauncher || CombatBackpackAnimation.phase(entity.getId())
					== CombatBackpackAnimation.Phase.READY) {
				CANONICAL_FRONT_OFFSETS.put(entity.getId(), local);
			}
		} else if (isRear) {
			REAR_POSITIONS.put(entity.getId(), worldPos);
			REAR_LOCAL_OFFSETS.put(entity.getId(), local);
			REAR_SAMPLE_TICKS.put(entity.getId(), entity.getWorld().getTime());
		} else {
			MISSILE_PORT_POSITIONS.computeIfAbsent(
					entity.getId(), ignored -> new HashMap<>())
					.put(boneName, worldPos);
			MISSILE_PORT_TICKS.put(entity.getId(), entity.getWorld().getTime());
		}
	}

	private static Vec3d chooseLocatorWorldPosition(LivingEntity entity,
			Vec3d renderSpace, Vec3d camera) {
		Vec3d entityAnchor = entity.getPos().add(0.0D, 1.0D, 0.0D);
		Vec3d cameraRelative = renderSpace.add(camera);
		Vec3d worldAbsolute = renderSpace;
		Vec3d best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Vec3d candidate : List.of(worldAbsolute, cameraRelative)) {
			if (!Double.isFinite(candidate.x) || !Double.isFinite(candidate.y)
					|| !Double.isFinite(candidate.z)) {
				continue;
			}
			double distance = candidate.squaredDistanceTo(entityAnchor);
			if (distance <= 16.0D && distance < bestDistance) {
				best = candidate;
				bestDistance = distance;
			}
		}
		return best == null ? cameraRelative : best;
	}

	public static Vec3d frontPosition(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		net.minecraft.entity.Entity entity = client.world == null ? null
				: client.world.getEntityById(playerId);
		Vec3d canonical = CANONICAL_FRONT_OFFSETS.get(playerId);
		if (canonical != null && entity != null) {
			return entity.getPos().add(rotateY(canonical, modelYaw(entity)));
		}
		Vec3d exact = FRONT_POSITIONS.get(playerId);
		Long sampleTick = FRONT_SAMPLE_TICKS.get(playerId);
		if (entity != null && exact != null && sampleTick != null
				&& Math.abs(client.world.getTime() - sampleTick) <= 2L) {
			return exact;
		}
		Vec3d local = FRONT_LOCAL_OFFSETS.get(playerId);
		if (local != null && entity != null) {
			return entity.getPos().add(rotateY(local, modelYaw(entity)));
		}
		return exact;
	}

	/** Frozen launcher non-aim origin shared by launcher states. */
	public static Vec3d canonicalLaunchPosition(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		net.minecraft.entity.Entity entity = client.world == null ? null
				: client.world.getEntityById(playerId);
		Vec3d canonical = CANONICAL_FRONT_OFFSETS.get(playerId);
		if (canonical != null && entity != null) {
			return entity.getPos().add(rotateY(canonical, modelYaw(entity)));
		}
		return frontPosition(playerId);
	}

	public static Vec3d rearPosition(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		net.minecraft.entity.Entity entity = client.world == null ? null
				: client.world.getEntityById(playerId);
		Vec3d exact = REAR_POSITIONS.get(playerId);
		Long sampleTick = REAR_SAMPLE_TICKS.get(playerId);
		if (entity != null && exact != null && sampleTick != null
				&& Math.abs(client.world.getTime() - sampleTick) <= 2L) {
			return exact;
		}
		Vec3d local = REAR_LOCAL_OFFSETS.get(playerId);
		if (local != null && entity != null) {
			return entity.getPos().add(rotateY(local, modelYaw(entity)));
		}
		return exact;
	}

	public static Vec3d summonLocatorPosition(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return null;
		}
		Long tick = SUMMON_LOCATOR_TICKS.get(playerId);
		if (tick == null || Math.abs(client.world.getTime() - tick) > 3L) {
			return null;
		}
		return SUMMON_LOCATORS.get(playerId);
	}

	public static Map<String, Vec3d> missilePortPositions(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return Map.of();
		}
		Long tick = MISSILE_PORT_TICKS.get(playerId);
		if (tick == null || Math.abs(client.world.getTime() - tick) > 3L) {
			return Map.of();
		}
		return Map.copyOf(MISSILE_PORT_POSITIONS.getOrDefault(
				playerId, Map.of()));
	}

	private static float modelYaw(net.minecraft.entity.Entity entity) {
		return entity instanceof LivingEntity living
				? living.getBodyYaw() : entity.getYaw();
	}

	private static Vec3d rotateY(Vec3d offset, float yawDegrees) {
		double radians = Math.toRadians(yawDegrees);
		double cos = Math.cos(radians);
		double sin = Math.sin(radians);
		return new Vec3d(
				offset.x * cos - offset.z * sin,
				offset.y,
				offset.x * sin + offset.z * cos);
	}
}
