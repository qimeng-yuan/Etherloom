package com.etherloom.core.compat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

import java.util.List;
import java.util.function.Predicate;

/**
 * Abstraction over equipment slot sources (vanilla hands, Curios API, Trinkets, etc.).
 * Any future module (charms, rings, lanterns, backpacks) can query equipped items
 * without directly depending on a specific accessory mod.
 */
public interface AccessoryProvider {

    /**
     * Human-readable provider identifier for logging (e.g. "hands", "curios", "trinkets").
     */
    String id();

    /**
     * Collects all equipped stacks on {@code entity} matching {@code predicate}.
     */
    List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate);
}
