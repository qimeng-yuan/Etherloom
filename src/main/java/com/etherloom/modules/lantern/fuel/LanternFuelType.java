package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/**
 * Defines a loadable fuel type and its active light-domain behavior for {@code DomainLanternItem}.
 * <p>
 * To add a new fuel/domain effect, implement this interface and register it in
 * {@link LanternFuelRegistry}.
 */
public interface LanternFuelType {

    /**
     * Stable string key stored inside {@code LanternFuelComponent} (e.g. "soul", "amethyst", "blaze").
     */
    String id();

    /**
     * Numeric index exposed to client item model predicates for fuel-specific lantern textures.
     */
    int modelIndex();

    /**
     * RGB hex color used for the fuel bar and tooltip accents.
     */
    int colorRgb();

    /**
     * Maximum stored burn duration in ticks (20 ticks = 1 second).
     */
    int maxFuelTicks();

    /**
     * Burn duration added per single fuel ingredient item.
     */
    int ticksPerIngredient();

    /**
     * Effective radius of this fuel's light domain in blocks.
     */
    double domainRadius();

    /**
     * Returns true if {@code stack} can be consumed to refuel this fuel type.
     */
    boolean matchesIngredient(ItemStack stack);

    /**
     * Localized fuel display name.
     */
    default Text displayName() {
        return Text.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".name");
    }

    /**
     * Localized one-line summary of the light domain aura shown in tooltips.
     */
    default Text effectSummary() {
        return Text.translatable("lantern_fuel." + ModConstants.MOD_ID + "." + id() + ".effect");
    }

    /**
     * Executes this fuel's active domain behavior on the server.
     * Called every 10 server ticks while the lantern is active and equipped.
     */
    void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick);
}
