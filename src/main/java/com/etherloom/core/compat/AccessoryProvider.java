package com.etherloom.core.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Abstraction over equipment slot sources (Curios API, Accessories, vanilla hands).
 */
public interface AccessoryProvider {

    String id();

    List<EquippedSlot> findEquippedSlots(LivingEntity entity, Predicate<ItemStack> predicate);

    default List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<EquippedSlot> slots = findEquippedSlots(entity, predicate);
        List<ItemStack> stacks = new ArrayList<>(slots.size());
        for (EquippedSlot slot : slots) {
            ItemStack stack = slot.get();
            if (!stack.isEmpty()) {
                stacks.add(stack);
            }
        }
        return stacks;
    }
}
