package com.etherloom.core.compat;

import net.minecraft.world.InteractionHand;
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
    public List<EquippedSlot> findEquippedSlots(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<EquippedSlot> matches = new ArrayList<>(2);
        ItemStack offHand = entity.getOffhandItem();
        if (!offHand.isEmpty() && predicate.test(offHand)) {
            matches.add(new HandSlot(entity, InteractionHand.OFF_HAND));
        }
        ItemStack mainHand = entity.getMainHandItem();
        if (!mainHand.isEmpty() && predicate.test(mainHand)) {
            matches.add(new HandSlot(entity, InteractionHand.MAIN_HAND));
        }
        return matches;
    }

    private record HandSlot(LivingEntity entity, InteractionHand hand) implements EquippedSlot {
        @Override
        public ItemStack get() {
            return entity.getItemInHand(hand);
        }

        @Override
        public boolean set(ItemStack stack) {
            entity.setItemInHand(hand, stack);
            return true;
        }
    }
}
