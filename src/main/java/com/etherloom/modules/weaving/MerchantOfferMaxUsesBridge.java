package com.etherloom.modules.weaving;

/**
 * Bridge implemented by {@code CounterfeitEmeraldMerchantOfferMixin} to adjust an offer's
 * {@code maxUses} when a merchant is hit by "Money? Money!".
 */
public interface MerchantOfferMaxUsesBridge {

    void etherloom$setMaxUses(int maxUses);
}
