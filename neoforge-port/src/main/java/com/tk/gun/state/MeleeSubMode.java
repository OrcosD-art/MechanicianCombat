package com.tk.gun.state;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunServer;

/**
 * Explicit sub-state classification for {@link TkGun.State#MELEE}.
 *
 * <p>Replaces fragile ad-hoc boolean cascades across Veritas close combat,
 * Kinetic Sword (6-step + specials + EX), and Thunder Hammer (4-step + GH-EX)
 * with a single deterministic precedence order.
 */
public enum MeleeSubMode {
	NONE,
	THUNDER_HAMMER_EX_RETURN,
	THUNDER_HAMMER_EX_HOLD,
	THUNDER_HAMMER_EX_ATTACK,
	THUNDER_HAMMER_RETURN,
	THUNDER_HAMMER_ATTACK,
	KINETIC_SWORD_RETURN,
	KINETIC_SWORD_ACCEL_ATTACK,
	KINETIC_SWORD_EX,
	KINETIC_SWORD_ATTACK,
	VERITAS_DASH_ATTACK,
	VERITAS_RETURN,
	VERITAS_HOLD_OVER,
	VERITAS_COMBO;

	public static MeleeSubMode resolve(TkGunServer.PState st) {
		if (st == null || st.state != TkGun.State.MELEE) {
			return NONE;
		}
		if (st.thunderHammerExReturning) {
			return THUNDER_HAMMER_EX_RETURN;
		}
		if (st.thunderHammerExHolding) {
			return THUNDER_HAMMER_EX_HOLD;
		}
		if (st.thunderHammerExAttack) {
			return THUNDER_HAMMER_EX_ATTACK;
		}
		if (st.thunderHammerReturn) {
			return THUNDER_HAMMER_RETURN;
		}
		if (st.thunderHammerAttack) {
			return THUNDER_HAMMER_ATTACK;
		}
		if (st.kineticSwordReturn) {
			return KINETIC_SWORD_RETURN;
		}
		if (st.kineticSwordAttack) {
			if (st.kineticSwordAccelerationAttack) {
				return KINETIC_SWORD_ACCEL_ATTACK;
			}
			if (st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX) {
				return KINETIC_SWORD_EX;
			}
			return KINETIC_SWORD_ATTACK;
		}
		if (st.meleeDashAttack) {
			return VERITAS_DASH_ATTACK;
		}
		if (st.meleeReturning) {
			return VERITAS_RETURN;
		}
		if (st.meleeHoldOver) {
			return VERITAS_HOLD_OVER;
		}
		return VERITAS_COMBO;
	}

	public boolean isReturning() {
		return this == THUNDER_HAMMER_EX_RETURN
				|| this == THUNDER_HAMMER_RETURN
				|| this == KINETIC_SWORD_RETURN
				|| this == VERITAS_RETURN;
	}

	public boolean isThunderHammer() {
		return this == THUNDER_HAMMER_EX_RETURN
				|| this == THUNDER_HAMMER_EX_HOLD
				|| this == THUNDER_HAMMER_EX_ATTACK
				|| this == THUNDER_HAMMER_RETURN
				|| this == THUNDER_HAMMER_ATTACK;
	}

	public boolean isKineticSword() {
		return this == KINETIC_SWORD_RETURN
				|| this == KINETIC_SWORD_ACCEL_ATTACK
				|| this == KINETIC_SWORD_EX
				|| this == KINETIC_SWORD_ATTACK;
	}

	public boolean isVeritas() {
		return this == VERITAS_DASH_ATTACK
				|| this == VERITAS_RETURN
				|| this == VERITAS_HOLD_OVER
				|| this == VERITAS_COMBO;
	}
}
