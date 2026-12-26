package com.etherloom.mixin;

import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows Fake Emeralds to satisfy any plain Emerald trading cost in Villagers,
 * Wandering Traders, and trading-menu quick-fill slots.
 */
@Mixin(ItemCost.class)
public abstract class CounterfeitEmeraldItemCostMixin {

    @Shadow
    @Final
    private Holder<Item> item;

    @Shadow
    @Final
    private DataComponentPredicate components;

    @Inject(method = "test", at = @At("RETURN"), cancellable = true)
    private void etherloom$acceptFakeEmerald(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()
                && this.item.value() == Items.EMERALD
                && DataComponentPredicate.EMPTY.equals(this.components)
                && stack.is(WeavingItems.FAKE_EMERALD.get())) {
            cir.setReturnValue(true);
        }
    }
}
