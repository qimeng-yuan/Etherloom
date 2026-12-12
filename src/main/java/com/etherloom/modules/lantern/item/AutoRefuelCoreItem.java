package com.etherloom.modules.lantern.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Crafting upgrade module that enables automatic inventory refueling on any Domain Lantern.
 */
public class AutoRefuelCoreItem extends Item {

    public AutoRefuelCoreItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.etherloom.auto_refuel_core.desc").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("tooltip.etherloom.auto_refuel_core.usage").formatted(Formatting.GRAY));
        super.appendTooltip(stack, context, tooltip, type);
    }
}
