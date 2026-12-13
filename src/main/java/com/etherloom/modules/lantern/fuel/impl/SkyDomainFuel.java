package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Feather fuel for Sky Flight ({@code sky_domain_lantern} and Sky-fused {@code omni_domain_lantern}):
 * <ul>
 *   <li>Normal Feather: 5s interval, +10s flight charge</li>
 *   <li>Compressed Feather (2x2 Feathers): 2.5s interval, +20s flight charge</li>
 *   <li>Flight works at any charge &gt; 0, while auto-charging pauses whenever actively flying</li>
 *   <li>Flight time cap scales by tier: Lv.0 = 20s, Lv.1 = 60s, Lv.2 = 240s, Lv.3 = Permanent</li>
 * </ul>
 */
public final class SkyDomainFuel implements LanternFuelType {

    public static final int AUTO_REFUEL_INTERVAL_TICKS = 100;        // 5 seconds (normal Feather)
    public static final int TICKS_PER_FEATHER = 200;                 // 10 seconds per Feather
    public static final int COMPRESSED_REFUEL_INTERVAL_TICKS = 50;   // 2.5 seconds (Compressed Feather)
    public static final int TICKS_PER_COMPRESSED_FEATHER = 400;      // 20 seconds per Compressed Feather (2x)
    public static final int BASE_MAX_TICKS = 400;                    // 20 seconds at Lv.0

    @Override
    public String id() {
        return "sky";
    }

    @Override
    public int modelIndex() {
        return 6;
    }

    @Override
    public int colorRgb() {
        return 0x38BDF8;
    }

    @Override
    public int maxFuelTicks() {
        return BASE_MAX_TICKS;
    }

    @Override
    public int ticksPerIngredient() {
        return TICKS_PER_FEATHER;
    }

    @Override
    public double domainRadius() {
        return 0.0;
    }

    @Override
    public boolean isSpecialStandalone() {
        return true;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.FEATHER) || stack.is(LanternItems.COMPRESSED_FEATHER.get());
    }

    @Override
    public ItemStack createRefundItem() {
        return ItemStack.EMPTY; // Manual extraction / refund is disabled for Sky Lantern
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        // Handled at 1-tick precision by LanternDomainTicker#tickSkyLantern
    }
}
