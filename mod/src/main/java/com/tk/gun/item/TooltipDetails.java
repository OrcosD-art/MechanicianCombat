package com.tk.gun.item;

import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Shared formatting and Shift-expansion helpers for item tooltips. */
public final class TooltipDetails {
	private static volatile BooleanSupplier shiftChecker = () -> false;

	private TooltipDetails() {
	}

	public static void setShiftChecker(BooleanSupplier checker) {
		shiftChecker = checker == null ? () -> false : checker;
	}

	public static boolean isExpanded() {
		return shiftChecker.getAsBoolean();
	}

	public static void addShiftControlsHint(List<Text> tooltip) {
		addShiftHint(tooltip, "tooltip.mechaniciancombat.shift_controls");
	}

	public static void addShiftDetailsHint(List<Text> tooltip) {
		addShiftHint(tooltip, "tooltip.mechaniciancombat.shift_details");
	}

	private static void addShiftHint(List<Text> tooltip, String key) {
		tooltip.add(Text.translatable(
				key, Text.literal("Shift").formatted(Formatting.GOLD))
				.formatted(Formatting.DARK_GRAY));
	}

	public static void addSlot(List<Text> tooltip, String key) {
		tooltip.add(Text.translatable(key).formatted(Formatting.DARK_AQUA));
	}

	public static void addSummary(List<Text> tooltip, String key) {
		tooltip.add(Text.translatable(key).formatted(Formatting.GRAY));
	}

	public static void addBullet(List<Text> tooltip, String key) {
		tooltip.add(Text.literal("• ")
				.formatted(Formatting.DARK_GRAY)
				.append(Text.translatable(key).formatted(Formatting.GRAY)));
	}
}
