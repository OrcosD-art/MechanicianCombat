package com.tk.gun.api;

import com.tk.gun.TkGun;

/** Definition of the Thunder Hammer's basic four-step combat kit. */
public final class ThunderHammerGun {
	public static final GunDefinition DEFINITION = GunDefinition.builder(
					TkGun.id("thunder_hammer"))
			.magazines(1, 1)
			.shotAnimationMax(5)
			.timing(1, 1, 0, 1)
			.baseDamage(TkGun.THUNDER_HAMMER_DAMAGE)
			.assets(
					TkGun.id("thunder_hammer_rig"),
					TkGun.id("thunder_hammer_rig"),
					TkGun.id("textures/entity/thunder_hammer.png"))
			.textureSize(48, 48)
			.meleeOnly()
			.translations(
					"item.mechaniciancombat.thunder_hammer",
					"tooltip.mechaniciancombat.thunder_hammer.description")
			.build();

	private ThunderHammerGun() {
	}
}
