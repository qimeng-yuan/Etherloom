package com.etherloom.core.compat;

import net.minecraft.world.item.ItemStack;

/**
 * Mutable handle to an equipped {@link ItemStack} in any supported equipment source
 * (Curios slot, Accessories slot, or vanilla mainhand/offhand).
 */
public interface EquippedSlot {

    ItemStack get();

    /**
     * Replaces the item stack stored inside this equipment slot.
     *
     * @return true if the slot successfully stored the new stack
     */
    boolean set(ItemStack stack);
}
