package com.etherloom.modules.lantern.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import javax.annotation.Nullable;

import java.util.List;

/**
 * Crafting upgrade module that enables automatic inventory refueling on any attuned Domain Lantern.
 */
public class AutoRefuelCoreItem extends Item {

    public AutoRefuelCoreItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.auto_refuel_core.desc").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.etherloom.auto_refuel_core.usage").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
