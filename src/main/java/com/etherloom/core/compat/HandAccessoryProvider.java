package com.etherloom.core.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Built-in provider that checks offhand and mainhand so items always work
 * even when no external accessory mod is installed.
 */
public final class HandAccessoryProvider implements AccessoryProvider {

    @Override
    public String id() {
        return "vanilla_hands";
    }

    @Override
    public List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<ItemStack> matches = new ArrayList<>(2);
        ItemStack offHand = entity.getOffhandItem();
        if (!offHand.isEmpty() && predicate.test(offHand)) {
            matches.add(offHand);
        }
        ItemStack mainHand = entity.getMainHandItem();
        if (!mainHand.isEmpty() && predicate.test(mainHand)) {
            matches.add(mainHand);
        }
        return matches;
    }
}
