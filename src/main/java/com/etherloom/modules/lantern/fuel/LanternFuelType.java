package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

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
     * Returns true if this fuel is reserved for the special Omni-Domain Lantern.
     */
    default boolean isOmniOnly() {
        return false;
    }

    /**
     * Concise name used for dynamic lantern titles (e.g. "光域提灯·魂火").
     */
    default Text shortName() {
        return Text.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".short");
    }

    /**
     * Full localized fuel name shown in tooltips and messages.
     */
    default Text displayName() {
        return Text.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".name");
    }

    /**
     * Localized summary of the light domain aura shown in tooltips.
     */
    default Text effectSummary() {
        return Text.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".effect");
    }

    /**
     * Executes this fuel's active domain behavior on the server.
     * Called every 5 server ticks while the lantern is active and equipped.
     */
    void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick);
}
