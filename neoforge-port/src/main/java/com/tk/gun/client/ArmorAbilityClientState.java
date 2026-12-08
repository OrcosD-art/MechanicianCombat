package com.tk.gun.client;

import com.tk.gun.net.ArmorAbilityPayload;

/** Client mirror of armor-module charges and cooldowns. */
public final class ArmorAbilityClientState {
	private static final int CHANGE_EFFECT_TICKS = 12;
	private static boolean shieldInstalled;
	private static boolean totemInstalled;
	private static boolean soulChainInstalled;
	private static boolean bootSlowFallActive;
	private static boolean initialized;
	private static int shieldCharges;
	private static int shieldRechargeKills;
	private static int shieldRechargeWindowTicks;
	private static int shieldCooldownTicks;
	private static int totemCooldownTicks;
	private static int shieldEffectTicks;
	private static int shieldEffectCharges;
	private static int totemEffectTicks;

	public static void apply(ArmorAbilityPayload payload) {
		int previousShieldCharges = shieldCharges;
		boolean previousShieldInstalled = shieldInstalled;
		boolean previousTotemInstalled = totemInstalled;
		boolean previousTotemReady = totemInstalled && totemCooldownTicks <= 0;
		shieldInstalled = payload.shieldInstalled();
		totemInstalled = payload.totemInstalled();
		soulChainInstalled = payload.soulChainInstalled();
		bootSlowFallActive = payload.bootSlowFallActive();
		shieldCharges = payload.shieldCharges();
		shieldRechargeKills = payload.shieldRechargeKills();
		shieldRechargeWindowTicks = payload.shieldRechargeWindowTicks();
		shieldCooldownTicks = payload.shieldCooldownTicks();
		totemCooldownTicks = payload.totemCooldownTicks();
		boolean totemReady = totemInstalled && totemCooldownTicks <= 0;
		if (initialized) {
			if (previousShieldInstalled && shieldInstalled
					&& previousShieldCharges != shieldCharges) {
				shieldEffectTicks = CHANGE_EFFECT_TICKS;
				shieldEffectCharges = Math.max(previousShieldCharges,
						shieldCharges);
			}
			if (previousTotemInstalled && totemInstalled
					&& previousTotemReady != totemReady) {
				totemEffectTicks = CHANGE_EFFECT_TICKS;
			}
		}
		initialized = true;
	}

	public static void tick() {
		shieldCooldownTicks = Math.max(0, shieldCooldownTicks - 1);
		shieldRechargeWindowTicks = Math.max(0, shieldRechargeWindowTicks - 1);
		totemCooldownTicks = Math.max(0, totemCooldownTicks - 1);
		shieldEffectTicks = Math.max(0, shieldEffectTicks - 1);
		totemEffectTicks = Math.max(0, totemEffectTicks - 1);
	}

	public static void reset() {
		shieldInstalled = false;
		totemInstalled = false;
		soulChainInstalled = false;
		bootSlowFallActive = false;
		initialized = false;
		shieldCharges = 0;
		shieldRechargeKills = 0;
		shieldRechargeWindowTicks = 0;
		shieldCooldownTicks = 0;
		totemCooldownTicks = 0;
		shieldEffectTicks = 0;
		shieldEffectCharges = 0;
		totemEffectTicks = 0;
	}

	public static boolean shieldInstalled() {
		return shieldInstalled;
	}

	public static boolean totemInstalled() {
		return totemInstalled;
	}

	public static boolean soulChainInstalled() {
		return soulChainInstalled;
	}

	public static boolean bootSlowFallActive() {
		return bootSlowFallActive;
	}

	public static int shieldCharges() {
		return shieldCharges;
	}

	public static int shieldCooldownTicks() {
		return shieldCooldownTicks;
	}

	public static int shieldRechargeKills() {
		return shieldRechargeKills;
	}

	public static int shieldRechargeWindowTicks() {
		return shieldRechargeWindowTicks;
	}

	public static int totemCooldownTicks() {
		return totemCooldownTicks;
	}

	public static int shieldEffectTicks() {
		return shieldEffectTicks;
	}

	public static int shieldEffectCharges() {
		return shieldEffectCharges;
	}

	public static int totemEffectTicks() {
		return totemEffectTicks;
	}

	private ArmorAbilityClientState() {
	}
}
