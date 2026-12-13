package com.etherloom.modules.lantern.fuel;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility helpers for inspecting and validating vanilla &amp; modded potion items
 * via Minecraft 1.21.1's {@link DataComponents#POTION_CONTENTS}.
 */
public final class PotionDomainHelper {

    private static final String[] ROMAN = {"", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    public enum ValidationResult {
        VALID,
        NOT_A_POTION,
        EMPTY_EFFECTS,
        INSTANT_FORBIDDEN
    }

    private PotionDomainHelper() {
    }

    /**
     * Matches any vanilla or modded potion bottle/flask/elixir carrying {@link DataComponents#POTION_CONTENTS}
     * while excluding tipped arrows.
     */
    public static boolean isPotionContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getItem() instanceof TippedArrowItem) {
            return false;
        }
        return stack.has(DataComponents.POTION_CONTENTS);
    }

    public static List<MobEffectInstance> getPotionEffects(ItemStack stack) {
        if (!isPotionContainer(stack)) {
            return List.of();
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null || !contents.hasEffects()) {
            return List.of();
        }
        List<MobEffectInstance> result = new ArrayList<>();
        for (MobEffectInstance inst : contents.getAllEffects()) {
            if (inst != null) {
                result.add(inst);
            }
        }
        return result;
    }

    public static boolean hasInstantEffect(ItemStack stack) {
        for (MobEffectInstance inst : getPotionEffects(stack)) {
            if (inst.getEffect().value().isInstantenous()) {
                return true;
            }
        }
        return false;
    }

    public static ValidationResult validateForLantern(ItemStack stack) {
        if (!isPotionContainer(stack)) {
            return ValidationResult.NOT_A_POTION;
        }
        List<MobEffectInstance> effects = getPotionEffects(stack);
        if (effects.isEmpty()) {
            return ValidationResult.EMPTY_EFFECTS;
        }
        for (MobEffectInstance inst : effects) {
            if (inst.getEffect().value().isInstantenous()) {
                return ValidationResult.INSTANT_FORBIDDEN;
            }
        }
        return ValidationResult.VALID;
    }

    /**
     * Computes the enemy aura effect duration: exactly 10% of the potion's own effect duration
     * (respecting vanilla's 0.25x duration scale on Lingering Potions; minimum 1s = 20 ticks).
     */
    public static int computeEnemyDurationTicks(ItemStack potionStack, MobEffectInstance raw) {
        int base = raw.getDuration();
        if (base == MobEffectInstance.INFINITE_DURATION) {
            return 200; // 10s fallback for infinite-duration modded potions
        }
        if (potionStack.getItem() instanceof LingeringPotionItem) {
            base = Math.max(1, Math.round(base * 0.25f));
        }
        return Math.max(20, Math.round(base * 0.10f));
    }

    public static int getPotionColorRgb(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents != null) {
            return contents.getColor() & 0xFFFFFF;
        }
        return 0xD946EF;
    }

    public static String formatShortEffectSummary(ItemStack stack) {
        List<MobEffectInstance> effects = getPotionEffects(stack);
        if (effects.isEmpty()) {
            return stack.getHoverName().getString();
        }
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(effects.size(), 2);
        for (int i = 0; i < shown; i++) {
            MobEffectInstance inst = effects.get(i);
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(Component.translatable(inst.getDescriptionId()).getString());
            int amp = inst.getAmplifier();
            if (amp > 0) {
                sb.append(' ').append(amp < ROMAN.length ? ROMAN[amp] : (amp + 1));
            }
        }
        if (effects.size() > 2) {
            sb.append(" +").append(effects.size() - 2);
        }
        return sb.toString();
    }
}
