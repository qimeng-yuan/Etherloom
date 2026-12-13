package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Feather fuel exclusively for {@code sky_domain_lantern} (光域提灯·苍穹):
 * <ul>
 *   <li>Cannot be manually loaded, extracted, switched, or combined into Ether Amalgam</li>
 *   <li>Requires {@code sky_auto_refuel_core}; consumes 1 Feather every 5s (+10s flight time)</li>
 *   <li>Flight time cap scales by upgrade tier: Lv.0 = 20s, Lv.1 = 60s, Lv.2 = 240s, Lv.3 = Permanent</li>
 *   <li>Flight activates in non-Creative modes only after flight charge reaches 100%</li>
 * </ul>
 */
public final class SkyDomainFuel implements LanternFuelType {

    public static final int AUTO_REFUEL_INTERVAL_TICKS = 100; // 5 seconds
    public static final int TICKS_PER_FEATHER = 200;          // 10 seconds per Feather
    public static final int BASE_MAX_TICKS = 400;             // 20 seconds at Lv.0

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
        return stack.is(Items.FEATHER);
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
