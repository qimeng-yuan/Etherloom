package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * "Money? Money!" — a single-use counterfeit-emerald mallet.
 * Landing a critical hit on a merchant whose prices were doubled by Fake Emeralds consumes
 * the mallet, reduces that merchant's daily trade stock by 30%, and flips a 50/50 coin:
 * either slashing prices down to 50% of their original cost, or raising them by another 1.5x.
 * Usable at most once per merchant.
 */
public class MoneyHammerItem extends Item {

    public MoneyHammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.desc").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.gamble").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.limit").withStyle(ChatFormatting.GRAY));
    }
}
