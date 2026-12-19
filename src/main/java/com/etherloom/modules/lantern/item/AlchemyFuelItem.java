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
 * Alchemical fuel crafted from Nether Wart and Glowstone Dust.
 * Powers {@code potion_domain_lantern} for 1.5 minutes (1,800 ticks) per unit.
 */
public class AlchemyFuelItem extends Item {

    public AlchemyFuelItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.alchemy_fuel.desc").withStyle(ChatFormatting.LIGHT_PURPLE));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
