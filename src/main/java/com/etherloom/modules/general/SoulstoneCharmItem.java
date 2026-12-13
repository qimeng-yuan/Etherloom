package com.etherloom.modules.general;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Soulstone Charm ({@code etherloom:soulstone_charm}):
 * Equippable in the Curios/Accessories {@code charm} slot (or held in mainhand/offhand).
 * <p>
 * Accumulates up to {@value #MAX_CHARGE} soul charge from slaying hostile enemies across 6 tiers:
 * 50 / 75 / 100 / 150 / 200 / 400 &rarr; restores 20% / 30% / 40% / 50% / 60% / 70% max HP.
 * Once at least {@value #MIN_TRIGGER_CHARGE} charge is stored, fatal damage consumes ALL charge
 * to execute a high-priority, reusable enhanced Totem of Undying rescue.
 */
public class SoulstoneCharmItem extends Item {

    public static final int[] TIER_THRESHOLDS = {50, 75, 100, 150, 200, 400};
    public static final int[] TIER_HEAL_PERCENTS = {20, 30, 40, 50, 60, 70};

    public static final int MIN_TRIGGER_CHARGE = TIER_THRESHOLDS[0];
    public static final int MAX_CHARGE = TIER_THRESHOLDS[TIER_THRESHOLDS.length - 1];

    private static final int BAR_COLOR_CHARGING = 0x2D8E9E;
    private static final int BAR_COLOR_ARMED = 0x38D9D9;
    private static final int BAR_COLOR_HIGH = 0xFBBF24;

    public SoulstoneCharmItem(Properties properties) {
        super(properties);
    }

    public static int getCharge(ItemStack stack) {
        Integer val = stack.get(GeneralComponents.SOULSTONE_CHARM_CHARGE.get());
        return val == null ? 0 : Mth.clamp(val, 0, MAX_CHARGE);
    }

    public static void setCharge(ItemStack stack, int charge) {
        stack.set(GeneralComponents.SOULSTONE_CHARM_CHARGE.get(), Mth.clamp(charge, 0, MAX_CHARGE));
    }

    /**
     * Returns the 0-based active tier index (0..5), or {@code -1} if below {@value #MIN_TRIGGER_CHARGE}.
     */
    public static int resolveTierIndex(int charge) {
        int tier = -1;
        for (int i = 0; i < TIER_THRESHOLDS.length; i++) {
            if (charge >= TIER_THRESHOLDS[i]) {
                tier = i;
            } else {
                break;
            }
        }
        return tier;
    }

    /**
     * Returns the heal percentage (20..70) for the given charge, or 0 if not yet armed.
     */
    public static int resolveHealPercent(int charge) {
        int idx = resolveTierIndex(charge);
        return idx < 0 ? 0 : TIER_HEAL_PERCENTS[idx];
    }

    /**
     * Returns {@code true} once the charm reaches at least the minimum trigger threshold (50 charge).
     */
    public static boolean isCharged(ItemStack stack) {
        return getCharge(stack) >= MIN_TRIGGER_CHARGE;
    }

    public static ItemStack createChargedStack() {
        ItemStack stack = new ItemStack(GeneralItems.SOULSTONE_CHARM.get());
        setCharge(stack, MAX_CHARGE);
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isCharged(stack);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        int charge = getCharge(stack);
        return charge > 0 && charge < MAX_CHARGE;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0f * (getCharge(stack) / (float) MAX_CHARGE));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        int charge = getCharge(stack);
        if (charge >= 200) {
            return BAR_COLOR_HIGH;
        }
        if (charge >= MIN_TRIGGER_CHARGE) {
            return BAR_COLOR_ARMED;
        }
        return BAR_COLOR_CHARGING;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int charge = getCharge(stack);
        int tierIdx = resolveTierIndex(charge);
        if (tierIdx >= 0) {
            int healPct = TIER_HEAL_PERCENTS[tierIdx];
            tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.ready_tier", charge, MAX_CHARGE, healPct)
                    .withStyle(charge >= MAX_CHARGE ? ChatFormatting.GOLD : ChatFormatting.AQUA));
            if (tierIdx + 1 < TIER_THRESHOLDS.length) {
                tooltip.add(Component.translatable(
                        "tooltip.etherloom.soulstone_charm.next_tier",
                        TIER_THRESHOLDS[tierIdx + 1],
                        TIER_HEAL_PERCENTS[tierIdx + 1]
                ).withStyle(ChatFormatting.GRAY));
            }
        } else {
            tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.charge", charge, MAX_CHARGE)
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.need_min", MIN_TRIGGER_CHARGE, TIER_HEAL_PERCENTS[0])
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.tiers_overview")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.desc_totem")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.slot_hint")
                .withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
