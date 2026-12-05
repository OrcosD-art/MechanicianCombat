package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** 服务端向客户端同步的武器状态、弹药、热量与瞄准输入锁。 */
public record GunStatePayload(int playerId, byte state, int ticks, int heat, int shotIndex, int mag,
							  boolean reloading, boolean focus, int shotSeq, boolean dashing,
							  int dashTicks, int aimLockTicks, int heatLockTicks, String magAmmo,
							  int rollCooldownTicks, int hipMagazineCapacity,
							  int focusMagazineCapacity, int maxShotIndex,
							  boolean airborneIdle, boolean dashMelee,
							  boolean meleeReturning, boolean dashMeleeReturn,
							  boolean dashMeleeReturnRun, boolean meleeHoldOver,
							  boolean fortressCrouchedLoad, boolean fortressSlideLoad,
							  boolean skillJumpHovering, boolean fallAttackTailPose,
							  boolean kineticSwordBoost, boolean kineticSwordDraft,
							  boolean kineticSwordAccelerationAttack,
							  boolean kineticSwordRunJump,
							  int kineticSwordSpecial,
							  boolean kineticSwordExLanded,
							  boolean thunderHammerExHolding,
							  boolean thunderHammerExAttack,
							  boolean thunderHammerExReturning,
							  int thunderHammerExStage)
		implements CustomPayload {
	public static final CustomPayload.Id<GunStatePayload> ID =
			new CustomPayload.Id<>(TkGun.id("state"));

	private static final int FLAG_RELOADING = 1 << 0;
	private static final int FLAG_FOCUS = 1 << 1;
	private static final int FLAG_DASHING = 1 << 2;
	private static final int FLAG_AIRBORNE_IDLE = 1 << 3;
	private static final int FLAG_DASH_MELEE = 1 << 4;
	private static final int FLAG_MELEE_RETURNING = 1 << 5;
	private static final int FLAG_DASH_MELEE_RETURN = 1 << 6;
	private static final int FLAG_DASH_MELEE_RETURN_RUN = 1 << 7;
	private static final int FLAG_MELEE_HOLD_OVER = 1 << 8;
	private static final int FLAG_FORTRESS_CROUCHED_LOAD = 1 << 9;
	private static final int FLAG_FORTRESS_SLIDE_LOAD = 1 << 10;
	private static final int FLAG_SKILL_JUMP_HOVERING = 1 << 11;
	private static final int FLAG_FALL_ATTACK_TAIL_POSE = 1 << 12;
	private static final int FLAG_KINETIC_SWORD_BOOST = 1 << 13;
	private static final int FLAG_KINETIC_SWORD_DRAFT = 1 << 14;
	private static final int FLAG_KINETIC_SWORD_ACCEL_ATTACK = 1 << 15;
	private static final int FLAG_KINETIC_SWORD_RUN_JUMP = 1 << 16;
	private static final int FLAG_KINETIC_SWORD_EX_LANDED = 1 << 17;
	private static final int FLAG_THUNDER_HAMMER_EX_HOLDING = 1 << 18;
	private static final int FLAG_THUNDER_HAMMER_EX_ATTACK = 1 << 19;
	private static final int FLAG_THUNDER_HAMMER_EX_RETURNING = 1 << 20;

	public static final PacketCodec<RegistryByteBuf, GunStatePayload> CODEC = PacketCodec.of(
			(value, buf) -> {
				int flags = 0;
				if (value.reloading()) flags |= FLAG_RELOADING;
				if (value.focus()) flags |= FLAG_FOCUS;
				if (value.dashing()) flags |= FLAG_DASHING;
				if (value.airborneIdle()) flags |= FLAG_AIRBORNE_IDLE;
				if (value.dashMelee()) flags |= FLAG_DASH_MELEE;
				if (value.meleeReturning()) flags |= FLAG_MELEE_RETURNING;
				if (value.dashMeleeReturn()) flags |= FLAG_DASH_MELEE_RETURN;
				if (value.dashMeleeReturnRun()) flags |= FLAG_DASH_MELEE_RETURN_RUN;
				if (value.meleeHoldOver()) flags |= FLAG_MELEE_HOLD_OVER;
				if (value.fortressCrouchedLoad()) flags |= FLAG_FORTRESS_CROUCHED_LOAD;
				if (value.fortressSlideLoad()) flags |= FLAG_FORTRESS_SLIDE_LOAD;
				if (value.skillJumpHovering()) flags |= FLAG_SKILL_JUMP_HOVERING;
				if (value.fallAttackTailPose()) flags |= FLAG_FALL_ATTACK_TAIL_POSE;
				if (value.kineticSwordBoost()) flags |= FLAG_KINETIC_SWORD_BOOST;
				if (value.kineticSwordDraft()) flags |= FLAG_KINETIC_SWORD_DRAFT;
				if (value.kineticSwordAccelerationAttack()) flags |= FLAG_KINETIC_SWORD_ACCEL_ATTACK;
				if (value.kineticSwordRunJump()) flags |= FLAG_KINETIC_SWORD_RUN_JUMP;
				if (value.kineticSwordExLanded()) flags |= FLAG_KINETIC_SWORD_EX_LANDED;
				if (value.thunderHammerExHolding()) flags |= FLAG_THUNDER_HAMMER_EX_HOLDING;
				if (value.thunderHammerExAttack()) flags |= FLAG_THUNDER_HAMMER_EX_ATTACK;
				if (value.thunderHammerExReturning()) flags |= FLAG_THUNDER_HAMMER_EX_RETURNING;

				buf.writeVarInt(value.playerId());
				buf.writeByte(value.state());
				buf.writeVarInt(value.ticks());
				buf.writeVarInt(value.heat());
				buf.writeVarInt(value.shotIndex());
				buf.writeVarInt(value.mag());
				buf.writeVarInt(value.shotSeq());
				buf.writeVarInt(flags);
				buf.writeVarInt(value.dashTicks());
				buf.writeVarInt(value.aimLockTicks());
				buf.writeVarInt(value.heatLockTicks());
				buf.writeString(value.magAmmo());
				buf.writeVarInt(value.rollCooldownTicks());
				buf.writeVarInt(value.hipMagazineCapacity());
				buf.writeVarInt(value.focusMagazineCapacity());
				buf.writeVarInt(value.maxShotIndex());
				buf.writeVarInt(value.kineticSwordSpecial());
				buf.writeVarInt(value.thunderHammerExStage());
			},
			buf -> {
				int playerId = buf.readVarInt();
				byte state = buf.readByte();
				int ticks = buf.readVarInt();
				int heat = buf.readVarInt();
				int shotIndex = buf.readVarInt();
				int mag = buf.readVarInt();
				int shotSeq = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int flags = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int dashTicks = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int aimLockTicks = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int heatLockTicks = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				String magAmmo = buf.readableBytes() > 0 ? buf.readString() : "";
				int rollCooldownTicks = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int hipCapacity = buf.readableBytes() > 0 ? buf.readVarInt() : TkGun.MAG_CAPACITY_HIP;
				int focusCapacity = buf.readableBytes() > 0 ? buf.readVarInt() : TkGun.MAG_CAPACITY_FOCUS;
				int maxShotIndex = buf.readableBytes() > 0 ? buf.readVarInt() : TkGun.SHOT_ANIM_MAX;
				int kineticSwordSpecial = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				int thunderHammerExStage = buf.readableBytes() > 0 ? buf.readVarInt() : 0;
				return new GunStatePayload(
						playerId, state, ticks, heat, shotIndex, mag,
						(flags & FLAG_RELOADING) != 0,
						(flags & FLAG_FOCUS) != 0,
						shotSeq,
						(flags & FLAG_DASHING) != 0,
						dashTicks, aimLockTicks, heatLockTicks, magAmmo,
						rollCooldownTicks, hipCapacity, focusCapacity, maxShotIndex,
						(flags & FLAG_AIRBORNE_IDLE) != 0,
						(flags & FLAG_DASH_MELEE) != 0,
						(flags & FLAG_MELEE_RETURNING) != 0,
						(flags & FLAG_DASH_MELEE_RETURN) != 0,
						(flags & FLAG_DASH_MELEE_RETURN_RUN) != 0,
						(flags & FLAG_MELEE_HOLD_OVER) != 0,
						(flags & FLAG_FORTRESS_CROUCHED_LOAD) != 0,
						(flags & FLAG_FORTRESS_SLIDE_LOAD) != 0,
						(flags & FLAG_SKILL_JUMP_HOVERING) != 0,
						(flags & FLAG_FALL_ATTACK_TAIL_POSE) != 0,
						(flags & FLAG_KINETIC_SWORD_BOOST) != 0,
						(flags & FLAG_KINETIC_SWORD_DRAFT) != 0,
						(flags & FLAG_KINETIC_SWORD_ACCEL_ATTACK) != 0,
						(flags & FLAG_KINETIC_SWORD_RUN_JUMP) != 0,
						kineticSwordSpecial,
						(flags & FLAG_KINETIC_SWORD_EX_LANDED) != 0,
						(flags & FLAG_THUNDER_HAMMER_EX_HOLDING) != 0,
						(flags & FLAG_THUNDER_HAMMER_EX_ATTACK) != 0,
						(flags & FLAG_THUNDER_HAMMER_EX_RETURNING) != 0,
						thunderHammerExStage);
			});

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
