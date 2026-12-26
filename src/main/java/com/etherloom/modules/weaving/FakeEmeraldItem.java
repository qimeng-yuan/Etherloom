package com.etherloom.modules.weaving;

import com.etherloom.core.config.EtherloomConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Counterfeit emerald woven from an Emerald Law Thread, a Law Shuttle, and any sacrifice item.
 * Accepted as payment in Villager / Wandering Trader emerald trades, with a 3% chance per trade
 * of being discovered and doubling that merchant's prices.
 */
public class FakeEmeraldItem extends Item {

    public FakeEmeraldItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String detectPct = EtherloomConfig.formatPercent(EtherloomConfig.getFakeEmeraldDetectionChancePercent());
        tooltip.add(Component.translatable("tooltip.etherloom.fake_emerald.desc").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("tooltip.etherloom.fake_emerald.risk", detectPct).withStyle(ChatFormatting.GOLD));
    }
}
