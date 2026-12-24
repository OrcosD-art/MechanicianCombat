package com.tk.gun.projectile;

import com.tk.gun.TkGun;
import com.tk.gun.entity.BulletEntity;
import net.minecraft.util.Identifier;

/**
 * Immutable per-shot configuration. Delayed impact effects must not re-read
 * mutable ammo, weapon or player stats from a later tick.
 */
public record ProjectileShotProfile(String ammoPath, Kind kind,
		int visualStyle, double speed, double range, float damage,
		float knockback, double guidanceRadius, double entityHitRadius) {
	public enum Kind {
		MOLTEN_TRIDENT,
		GRAPESHOT,
		ROSE_QUARTZ,
		SCULK,
		EXPLOSIVE,
		CUTTING,
		STANDARD
	}

	public static ProjectileShotProfile create(String ammoId,
			float rangedDamage, float damageMultiplier) {
		String path = "";
		try {
			Identifier id = Identifier.tryParse(ammoId);
			if (id != null) {
				path = id.getPath();
			}
		} catch (RuntimeException ignored) {
		}
		float damage = rangedDamage * damageMultiplier;
		return switch (path) {
			case "bolt" -> new ProjectileShotProfile(path,
					Kind.MOLTEN_TRIDENT, BulletEntity.STYLE_EXPLOSIVE,
					5.0D, TkGun.HITSCAN_RANGE, damage, 0.0F, 0.0D,
					1.0D);
			case "armor_piercing_bolt" -> new ProjectileShotProfile(path,
					Kind.GRAPESHOT, BulletEntity.STYLE_GRAPESHOT,
					TkGun.GRAPESHOT_SPEED, TkGun.GRAPESHOT_RANGE,
					TkGun.PLASMA_BASE_DAMAGE * damageMultiplier,
					0.35F, 0.0D, 1.5D);
			case "rose_quartz_bolt" -> new ProjectileShotProfile(path,
					Kind.ROSE_QUARTZ, BulletEntity.STYLE_ROSE_QUARTZ,
					TkGun.ROSE_QUARTZ_SPEED, TkGun.HITSCAN_RANGE,
					TkGun.ROSE_QUARTZ_DAMAGE, 0.0F,
					TkGun.ROSE_QUARTZ_GUIDANCE_RADIUS, 1.0D);
			case "sculk_bolt" -> new ProjectileShotProfile(path,
					Kind.SCULK, BulletEntity.STYLE_SCULK,
					TkGun.BULLET_SPEED, TkGun.HITSCAN_RANGE, 7.2F,
					0.0F, 0.0D, 1.5D);
			case "explosive_bolt" -> new ProjectileShotProfile(path,
					Kind.EXPLOSIVE, BulletEntity.STYLE_EXPLOSIVE,
					TkGun.BULLET_SPEED, TkGun.HITSCAN_RANGE, damage,
					0.5F, 0.0D, 1.5D);
			case "cutting_bolt" -> new ProjectileShotProfile(path,
					Kind.CUTTING, BulletEntity.STYLE_CUTTING,
					TkGun.BULLET_SPEED, TkGun.HITSCAN_RANGE, damage,
					0.0F, 0.0D, 1.5D);
			default -> new ProjectileShotProfile(path, Kind.STANDARD,
					BulletEntity.STYLE_TRAIL, TkGun.BULLET_SPEED,
					TkGun.HITSCAN_RANGE, damage, 0.5F, 0.0D, 1.0D);
		};
	}

	public boolean is(Kind expected) {
		return kind == expected;
	}

	public ProjectileShotProfile withDamage(float newDamage) {
		return new ProjectileShotProfile(ammoPath, kind, visualStyle, speed,
				range, newDamage, knockback, guidanceRadius, entityHitRadius);
	}
}
