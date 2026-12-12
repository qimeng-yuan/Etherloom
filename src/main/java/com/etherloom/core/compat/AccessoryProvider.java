package com.etherloom.core.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Predicate;

/**
 * Abstraction over equipment slot sources (Curios API, Accessories, vanilla hands).
 */
public interface AccessoryProvider {

    String id();

    List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate);
}
