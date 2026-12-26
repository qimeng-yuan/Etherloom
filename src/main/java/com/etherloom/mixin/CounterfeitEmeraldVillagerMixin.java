package com.etherloom.mixin;

import com.etherloom.modules.weaving.CounterfeitEmeraldTradeHandler;
import com.etherloom.modules.weaving.VillagerPriceRefreshBridge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reapplies persistent counterfeit-emerald price penalties whenever a villager computes
 * per-player special prices, and exposes a live refresh helper for mid-trade discovery.
 */
@Mixin(Villager.class)
public abstract class CounterfeitEmeraldVillagerMixin implements VillagerPriceRefreshBridge {

    @Shadow
    private void resetSpecialPrices() {
    }

    @Shadow
    private void updateSpecialPrices(Player player) {
    }

    @Shadow
    private void resendOffersToTradingPlayer() {
    }

    @Inject(method = "updateSpecialPrices", at = @At("TAIL"))
    private void etherloom$applyFakeEmeraldPricePenalty(Player player, CallbackInfo ci) {
        CounterfeitEmeraldTradeHandler.applyPersistentPricePenalty((Villager) (Object) this, player);
    }

    @Inject(method = "updateTrades", at = @At("TAIL"))
    private void etherloom$applyMoneyHammerStockLimitOnLevelUp(CallbackInfo ci) {
        CounterfeitEmeraldTradeHandler.onVillagerTradesUpdated((Villager) (Object) this);
    }

    @Override
    public void etherloom$refreshPricesAndSync(ServerPlayer player) {
        this.resetSpecialPrices();
        this.updateSpecialPrices(player);
        this.resendOffersToTradingPlayer();
    }
}
