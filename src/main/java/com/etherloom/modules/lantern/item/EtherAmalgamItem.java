package com.etherloom.modules.lantern.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Composite fuel crafted from Soul Sand/Soil, Amethyst Shard, and Blaze Powder
 * for powering the Omni-Domain Lantern.
 */
public class EtherAmalgamItem extends Item {

    public EtherAmalgamItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.etherloom.ether_amalgam.desc").formatted(Formatting.AQUA));
        super.appendTooltip(stack, context, tooltip, type);
    }
}
