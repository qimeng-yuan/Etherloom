package com.etherloom.mixin;

import com.etherloom.modules.weaving.MerchantOfferMaxUsesBridge;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes a controlled setter for {@link MerchantOffer#maxUses} so "Money? Money!" can
 * persistently reduce a merchant's daily trade capacity by 30% without losing offer state.
 */
@Mixin(MerchantOffer.class)
public abstract class CounterfeitEmeraldMerchantOfferMixin implements MerchantOfferMaxUsesBridge {

    @Mutable
    @Shadow
    @Final
    private int maxUses;

    @Override
    public void etherloom$setMaxUses(int maxUses) {
        this.maxUses = Math.max(1, maxUses);
    }
}
