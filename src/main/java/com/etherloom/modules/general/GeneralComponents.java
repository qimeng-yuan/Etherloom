package com.etherloom.modules.general;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Forge 1.20.1 ItemStack NBT helper for the General / Core module.
 */
public final class GeneralComponents {

    private static final String KEY_SOULSTONE_CHARGE = "EtherloomSoulCharge";

    private GeneralComponents() {
    }

    public static void register(IEventBus modEventBus) {
        // 1.20.1 uses ItemStack NBT directly.
    }

    public static int getSoulstoneCharge(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null ? tag.getInt(KEY_SOULSTONE_CHARGE) : 0;
    }

    public static void setSoulstoneCharge(ItemStack stack, int charge) {
        if (charge <= 0) {
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                tag.remove(KEY_SOULSTONE_CHARGE);
                if (tag.isEmpty()) {
                    stack.setTag(null);
                }
            }
        } else {
            stack.getOrCreateTag().putInt(KEY_SOULSTONE_CHARGE, charge);
        }
    }
}
