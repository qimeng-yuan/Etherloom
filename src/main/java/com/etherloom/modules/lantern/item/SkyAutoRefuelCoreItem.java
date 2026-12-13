package com.etherloom.modules.lantern.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Specialized automatic refueling core exclusively required by {@link LanternItems#SKY_DOMAIN_LANTERN}.
 * Automatically consumes Feathers every 5 seconds (+10s flight time per Feather) when not flying.
 */
public class SkyAutoRefuelCoreItem extends Item {

    public SkyAutoRefuelCoreItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.sky_auto_refuel_core.desc").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.etherloom.sky_auto_refuel_core.usage").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
