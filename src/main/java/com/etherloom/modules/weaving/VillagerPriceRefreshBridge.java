package com.etherloom.modules.weaving;

import net.minecraft.server.level.ServerPlayer;

/**
 * Bridge implemented by {@code CounterfeitEmeraldVillagerMixin} so server trade logic can
 * cleanly recompute and re-sync a villager's special prices immediately mid-trade.
 */
public interface VillagerPriceRefreshBridge {

    void etherloom$refreshPricesAndSync(ServerPlayer player);
}
