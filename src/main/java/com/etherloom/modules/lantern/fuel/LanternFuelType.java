package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Defines a loadable fuel type and its active light-domain behavior for Domain Lanterns.
 */
public interface LanternFuelType {

    String id();

    int modelIndex();

    int colorRgb();

    int maxFuelTicks();

    int ticksPerIngredient();

    double domainRadius();

    boolean matchesIngredient(ItemStack stack);

    /**
     * Returns a single representative fuel item for refunding/extracting unused fuel in the GUI.
     */
    ItemStack createRefundItem();

    default boolean isOmniOnly() {
        return false;
    }

    default Component shortName() {
        return Component.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".short");
    }

    default Component displayName() {
        return Component.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".name");
    }

    default Component effectSummary() {
        return Component.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".effect");
    }

    void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick);
}
