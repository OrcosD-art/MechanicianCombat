package com.tk.gun;

import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/**
 * 711 素材里那个「散热粒子.json」是 Bedrock 草稿（identifier/texture 都是空的），
 * 这里把它补完并落到本服能用的形式上：一个真正的 MC 粒子 mechaniciancombat:heat_vent，
 * 12 帧贴图在 resources/assets/mechaniciancombat/textures/particle/heat_vent_0..11.png。
 *
 * 2026-10-13 机械师素材又给了 `粒子.zip`：`converge.png`(32x192) / `xplo.png`(48x288)
 * 两张竖条翻页贴图 —— 切成单帧后登记成
 * {@link #ENERGY_CONVERGE}（枪口能量汇聚）和 {@link #ENERGY_XPLO}（命中能量爆），
 * 生成脚本 `_mech_work\make_particles.py`。
 */
public final class TkGunParticles {
	/** SimpleParticleType 既是注册表里的类型，也是 spawn 时要传的 effect。 */
	public static final SimpleParticleType HEAT_VENT = FabricParticleTypes.simple(true);
	/** 枪口能量汇聚（素材 粒子.zip 的 converge，6 帧）。 */
	public static final SimpleParticleType ENERGY_CONVERGE = FabricParticleTypes.simple(true);
	/** Looping converge marker attached to entities launched by GH-EX. */
	public static final SimpleParticleType EX_LAUNCH_CONVERGE =
			FabricParticleTypes.simple(true);
	/** 命中能量爆（素材 粒子.zip 的 xplo，6 帧）。 */
	public static final SimpleParticleType ENERGY_XPLO = FabricParticleTypes.simple(true);
	/** Explosive-bolt impact effect using the original orange xplo2 texture strip. */
	public static final SimpleParticleType EXPLOSIVE_BOLT_IMPACT = FabricParticleTypes.simple(true);
	/**
	 * **二级加速弹壳**（素材 v4 `粒子\二级加速弹壳.png`，6 帧 48x48）：
	 * 专注连射射速提上来之后，每出一发甩出去的弹壳（见 `TkGunServer#fireOnce`）。
	 */
	public static final SimpleParticleType SHELL_BOOST = FabricParticleTypes.simple(true);
	/** 枪口自发光辉光（与 fire1..4 枪口焰同为 5 tick，由亮到暗）。 */
	public static final SimpleParticleType MUZZLE_GLOW = FabricParticleTypes.simple(true);
	/** Cutting-round impact effect (6 frames from 粒子/切割弹/cutting.png). */
	public static final SimpleParticleType CUTTING_EXPLO = FabricParticleTypes.simple(true);
	/** Sculk-round impact effect (8 frames from 粒子/幽匿弹/sonic_boom.ase). */
	public static final SimpleParticleType SONIC_BOOM = FabricParticleTypes.simple(true);
	/** Grapeshot pellet impact effect, six frames from grapeshot_explo.png. */
	public static final SimpleParticleType GRAPESHOT_IMPACT = FabricParticleTypes.simple(true);
	/** Three authored five-frame melee hit effects. */
	public static final SimpleParticleType SLASH_HIT_1 = FabricParticleTypes.simple(true);
	public static final SimpleParticleType SLASH_HIT_2 = FabricParticleTypes.simple(true);
	public static final SimpleParticleType SLASH_HIT_3 = FabricParticleTypes.simple(true);
	/** Authored 4-frame 48x48 melee-kill slash spark (kill_spark.gif). */
	public static final SimpleParticleType KILL_SPARK = FabricParticleTypes.simple(true);
	public static final int KILL_SPARK_EFFECT_ID = 3;
	public static final SimpleParticleType[] MELEE_HIT_EFFECTS = {
			SLASH_HIT_1, SLASH_HIT_2, SLASH_HIT_3
	};
	/** Rose quartz impact effect, four frames from rose_quartz_explo.png. */
	public static final SimpleParticleType ROSE_QUARTZ_IMPACT = FabricParticleTypes.simple(true);
	/** Full-bright rose quartz guidance trail. */
	public static final SimpleParticleType ROSE_QUARTZ_TRAIL = FabricParticleTypes.simple(true);
	/** Veritas ATK_3 authored thunder flash. */
	public static final SimpleParticleType THUNDER = FabricParticleTypes.simple(true);
	/** Veritas ATK_hold_over final-hit authored thunder bloom. */
	public static final SimpleParticleType THUNDER_BIG = FabricParticleTypes.simple(true);
	/** Legacy hammer-locator thunder sequence used while GH-EX charges. */
	public static final SimpleParticleType THUNDER_BIG_CHARGE =
			FabricParticleTypes.simple(true);
	/** Both slots intentionally reuse the proven thunder type. */
	public static final SimpleParticleType[] NORMAL_HAMMER_THUNDER_EFFECTS = {
			THUNDER, THUNDER
	};
	public static final SimpleParticleType[] EX_HAMMER_THUNDER_EFFECTS = {
			THUNDER_BIG, THUNDER_BIG
	};
	/** Veritas held-attack flash from the authored 48x288 strip. */
	public static final SimpleParticleType FLASH = FabricParticleTypes.simple(true);
	/** Molten golem convergence particle that follows its rendered locator bone. */
	public static final SimpleParticleType GOLEM_ENERGY_CONVERGE = FabricParticleTypes.simple(true);
	/** Second-stage convergence authored as a distinct six-frame texture strip. */
	public static final SimpleParticleType GOLEM_ENERGY_CONVERGE_2 = FabricParticleTypes.simple(true);
	/** Rising light motes inside the deployed war banner's aura. */
	public static final SimpleParticleType WAR_BANNER_SPARK = FabricParticleTypes.simple(true);
	/** Veritas close-combat authored skill spark flipbook. */
	public static final SimpleParticleType SKILL_SPARK = FabricParticleTypes.simple(true);
	/** Fortress mortar shell mid-air cluster burst (6 frames from mortar.gif). */
	public static final SimpleParticleType MORTAR_AIRBURST = FabricParticleTypes.simple(true);
	/** Kinetic Sword EX-3 landing dust pillar tinted with the 3 EX pull colors. */
	public static final SimpleParticleType KINETIC_SWORD_EX3_DUST_PILLAR =
			FabricParticleTypes.simple(true);

	public static void register() {
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("heat_vent"), HEAT_VENT);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("energy_converge"), ENERGY_CONVERGE);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE,
				TkGun.id("ex_launch_converge"), EX_LAUNCH_CONVERGE);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("energy_xplo"), ENERGY_XPLO);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("explosive_bolt_impact"),
				EXPLOSIVE_BOLT_IMPACT);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("shell_boost"), SHELL_BOOST);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("muzzle_glow"), MUZZLE_GLOW);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("cutting_explo"), CUTTING_EXPLO);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("sonic_boom"), SONIC_BOOM);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("grapeshot_impact"), GRAPESHOT_IMPACT);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("slash_hit_1"), SLASH_HIT_1);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("slash_hit_2"), SLASH_HIT_2);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("slash_hit_3"), SLASH_HIT_3);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("kill_spark"), KILL_SPARK);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("rose_quartz_explo"), ROSE_QUARTZ_IMPACT);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("rose_quartz_trail"), ROSE_QUARTZ_TRAIL);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("thunder"), THUNDER);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("thunder_big"), THUNDER_BIG);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE,
				TkGun.id("thunder_big_charge"), THUNDER_BIG_CHARGE);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("flash"), FLASH);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("golem_energy_converge"),
				GOLEM_ENERGY_CONVERGE);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("golem_energy_converge_2"),
				GOLEM_ENERGY_CONVERGE_2);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("war_banner_spark"),
				WAR_BANNER_SPARK);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("skill_spark"),
				SKILL_SPARK);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE, TkGun.id("mortar_airburst"),
				MORTAR_AIRBURST);
		com.tk.gun.neoforge.RegistryBridge.register(Registries.PARTICLE_TYPE,
				TkGun.id("kinetic_sword_ex3_dust_pillar"),
				KINETIC_SWORD_EX3_DUST_PILLAR);
		TkGun.LOGGER.info("[mechaniciancombat] 粒子已注册: {} / {} / {} / {} / {} / {} / {} / {} / {} / {} / {}", TkGun.id("heat_vent"),
				TkGun.id("energy_converge"), TkGun.id("energy_xplo"), TkGun.id("shell_boost"),
				TkGun.id("muzzle_glow"), TkGun.id("sonic_boom"), TkGun.id("grapeshot_impact"),
				TkGun.id("rose_quartz_explo"), TkGun.id("rose_quartz_trail"),
				TkGun.id("thunder"), TkGun.id("flash"));
	}

	private TkGunParticles() {
	}
}
