package com.etherloom.mixin;

import com.etherloom.modules.weaving.CounterfeitEmeraldTradeHandler;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Detects completed merchant trades paid using Fake Emeralds and delegates the 3% discovery
 * roll and immediate price-doubling refresh to {@link CounterfeitEmeraldTradeHandler}.
 */
@Mixin(MerchantResultSlot.class)
public abstract class CounterfeitEmeraldMerchantResultSlotMixin {

    @Shadow
    @Final
    private MerchantContainer slots;

    @Shadow
    @Final
    private Merchant merchant;

    @Unique
    private boolean etherloom$pendingFakeEmerald;

    @Unique
    private boolean etherloom$tradeCompleted;

    @Unique
    private MerchantOffer etherloom$activeOffer;

    @Inject(method = "onTake", at = @At("HEAD"))
    private void etherloom$captureFakeEmeraldBeforeTrade(Player player, ItemStack stack, CallbackInfo ci) {
        this.etherloom$pendingFakeEmerald = false;
        this.etherloom$tradeCompleted = false;
        this.etherloom$activeOffer = null;

        MerchantOffer offer = this.slots.getActiveOffer();
        if (offer != null && !this.merchant.isClientSide()) {
            ItemStack slot0 = this.slots.getItem(0);
            ItemStack slot1 = this.slots.getItem(1);
            if (slot0.is(WeavingItems.FAKE_EMERALD.get()) || slot1.is(WeavingItems.FAKE_EMERALD.get())) {
                this.etherloom$pendingFakeEmerald = true;
                this.etherloom$activeOffer = offer;
            }
        }
    }

    @Inject(
            method = "onTake",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/trading/Merchant;notifyTrade(Lnet/minecraft/world/item/trading/MerchantOffer;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void etherloom$markTradeCompleted(Player player, ItemStack stack, CallbackInfo ci) {
        this.etherloom$tradeCompleted = true;
    }

    @Inject(method = "onTake", at = @At("TAIL"))
    private void etherloom$checkFakeEmeraldDetection(Player player, ItemStack stack, CallbackInfo ci) {
        boolean shouldTrigger = this.etherloom$pendingFakeEmerald && this.etherloom$tradeCompleted;
        MerchantOffer offer = this.etherloom$activeOffer;
        this.etherloom$pendingFakeEmerald = false;
        this.etherloom$tradeCompleted = false;
        this.etherloom$activeOffer = null;

        if (shouldTrigger && offer != null) {
            CounterfeitEmeraldTradeHandler.onTradeCompletedWithFakeEmerald(player, this.merchant, offer, this.slots);
        }
    }
}
