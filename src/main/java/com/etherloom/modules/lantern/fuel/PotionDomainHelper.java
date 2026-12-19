package com.etherloom.modules.lantern.fuel;

import com.etherloom.modules.lantern.component.LanternPotionComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility helpers for inspecting and validating vanilla &amp; modded potion items on Minecraft 1.20.1.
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

    public static boolean isPotionContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getItem() instanceof TippedArrowItem) {
            return false;
        }
        if (stack.getItem() instanceof PotionItem) {
            return true;
        }
        CompoundTag tag = stack.getTag();
        return tag != null && (tag.contains("Potion") || tag.contains("CustomPotionEffects"));
    }

    public static List<MobEffectInstance> getPotionEffects(ItemStack stack) {
        if (!isPotionContainer(stack)) {
            return List.of();
        }
        List<MobEffectInstance> raw = PotionUtils.getMobEffects(stack);
        if (raw.isEmpty()) {
            return List.of();
        }
        List<MobEffectInstance> result = new ArrayList<>(raw.size());
        for (MobEffectInstance inst : raw) {
            if (inst != null) {
                result.add(inst);
            }
        }
        return result;
    }

    public static boolean hasInstantEffect(ItemStack stack) {
        for (MobEffectInstance inst : getPotionEffects(stack)) {
            if (inst.getEffect().isInstantenous()) {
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
            if (inst.getEffect().isInstantenous()) {
                return ValidationResult.INSTANT_FORBIDDEN;
            }
        }
        return ValidationResult.VALID;
    }

    public static int computeEnemyDurationTicks(ItemStack potionStack, MobEffectInstance raw) {
        return computeEnemyDurationTicks(potionStack, raw, 1);
    }

    public static int computeEnemyDurationTicks(ItemStack potionStack, MobEffectInstance raw, int stackCount) {
        int percent = LanternPotionComponent.enemyDurationPercent(stackCount);
        int base = raw.getDuration();
        if (base == MobEffectInstance.INFINITE_DURATION) {
            return Math.max(20, Math.round(200 * (percent / 10.0f)));
        }
        if (potionStack.getItem() instanceof LingeringPotionItem) {
            base = Math.max(1, Math.round(base * 0.25f));
        }
        return Math.max(20, Math.round(base * (percent / 100.0f)));
    }

    public static int getPotionColorRgb(ItemStack stack) {
        if (isPotionContainer(stack)) {
            return PotionUtils.getColor(stack) & 0xFFFFFF;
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
