package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Counterfeit emerald woven from an Emerald Law Thread, a Law Shuttle, and any sacrifice item.
 */
public class FakeEmeraldItem extends Item {

    public FakeEmeraldItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.fake_emerald.desc").withStyle(ChatFormatting.GREEN));
    }
}
