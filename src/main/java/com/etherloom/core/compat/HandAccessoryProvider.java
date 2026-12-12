package com.etherloom.core.compat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Built-in provider that checks the entity's offhand and mainhand.
 * Guarantees all accessory-compatible items work cleanly even when no
 * external accessory mod is installed.
 */
public final class HandAccessoryProvider implements AccessoryProvider {

    @Override
    public String id() {
        return "vanilla_hands";
    }

    @Override
    public List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<ItemStack> matches = new ArrayList<>(2);
        ItemStack offHand = entity.getOffHandStack();
        if (!offHand.isEmpty() && predicate.test(offHand)) {
            matches.add(offHand);
        }
        ItemStack mainHand = entity.getMainHandStack();
        if (!mainHand.isEmpty() && predicate.test(mainHand)) {
            matches.add(mainHand);
        }
        return matches;
    }
}
