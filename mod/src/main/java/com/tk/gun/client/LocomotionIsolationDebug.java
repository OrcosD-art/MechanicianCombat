package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Temporary visual isolation harness for weapon locomotion poses.
 *
 * <p>Press F8 to enable and cycle through progressively smaller contributions.
 * Shift+F8 cycles backwards. The launch property
 * {@code -Dmechaniciancombat.locomotionIsolation=true} still starts in the
 * full isolation mode.</p>
 */
public final class LocomotionIsolationDebug {
	private static boolean enabled = truthy(
			System.getProperty("mechaniciancombat.locomotionIsolation"));
	private static final String[] LABELS = {
			"完整实现",
			"无附加摆动",
			"仅禁用直接手部附加",
			"仅禁用胸/身父级附加",
			"仅禁用姿态插值",
			"无附加摆动 + 无姿态插值",
			"纯资源循环",
			"移除手臂桥接父级旋转",
			"仅移除胸腔桥接旋转",
			"仅移除身体桥接旋转",
			"移除桥接父级位移",
			"手臂仅保留局部变换",
			"Great_sword行走固定首帧",
			"禁用姿态快照合并",
			"平滑器每tick仅推进一次",
			"禁用快照合并 + 每tick单次平滑"
	};
	private static int mode;
	private static boolean f8WasDown;
	private static boolean announced;

	public static void tick(MinecraftClient client) {
		boolean f8Down = client.currentScreen == null
				&& InputUtil.isKeyPressed(client.getWindow().getHandle(),
						GLFW.GLFW_KEY_F8);
		if (f8Down && !f8WasDown) {
			if (!enabled) {
				enabled = true;
				mode = 0;
			} else {
				boolean reverse = InputUtil.isKeyPressed(
						client.getWindow().getHandle(),
						GLFW.GLFW_KEY_LEFT_SHIFT)
						|| InputUtil.isKeyPressed(
								client.getWindow().getHandle(),
								GLFW.GLFW_KEY_RIGHT_SHIFT);
				mode = Math.floorMod(mode + (reverse ? -1 : 1),
						LABELS.length);
			}
			resetPoseState();
			announced = true;
			announce(client);
		}
		if (enabled && !announced) {
			announced = true;
			announce(client);
		}
		f8WasDown = f8Down;
	}

	public static boolean secondaryMotionEnabled() {
		return !enabled || mode != 1 && mode != 5 && mode != 6;
	}

	public static boolean directArmSecondaryEnabled() {
		return !enabled || mode != 1 && mode != 2
				&& mode != 5 && mode != 6;
	}

	public static boolean parentSecondaryEnabled() {
		return !enabled || mode != 1 && mode != 3
				&& mode != 5 && mode != 6;
	}

	public static boolean poseSmoothingEnabled() {
		return !enabled || mode != 4 && mode != 5 && mode != 6;
	}

	public static boolean manualChestBobEnabled() {
		return !enabled || mode != 6;
	}

	public static boolean snapshotMergeEnabled() {
		return !enabled || mode != 13 && mode != 15;
	}

	public static boolean smoothingPerRenderEnabled() {
		return !enabled || mode != 14 && mode != 15;
	}

	/** Parent rotations emulated while flattening Gecko's chest hierarchy onto vanilla arms. */
	public static boolean armBridgeRotationEnabled(String bone) {
		if (!enabled) {
			return true;
		}
		if (mode == 7 || mode == 11) {
			return false;
		}
		if (mode == 8 && "chest".equals(bone)) {
			return false;
		}
		return mode != 9 || !"body".equals(bone);
	}

	public static boolean armBridgeParentPositionEnabled() {
		return !enabled || mode != 10 && mode != 11;
	}

	public static boolean freezeGreatSwordWalk() {
		return enabled && mode == 12;
	}

	private static void announce(MinecraftClient client) {
		String message = "[隔离 " + mode + "] " + LABELS[mode];
		TkGun.LOGGER.info(
				"[mechaniciancombat-isolation] {}（F8 前进 / Shift+F8 后退）",
				message);
		if (client.player != null) {
			client.player.sendMessage(Text.literal(message), true);
		}
	}

	private static void resetPoseState() {
		com.tk.gun.client.rig.PlayerLocomotionSmoother.clear();
		com.tk.gun.client.rig.BowgunPlayerAnimatorPose.clear();
	}

	private static boolean truthy(String value) {
		return value != null && (value.equals("1")
				|| value.equalsIgnoreCase("true")
				|| value.equalsIgnoreCase("yes"));
	}

	private LocomotionIsolationDebug() {
	}
}
