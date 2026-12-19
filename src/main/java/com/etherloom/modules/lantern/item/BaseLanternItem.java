package com.etherloom.modules.lantern.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import javax.annotation.Nullable;

import java.util.List;

/**
 * Unattuned blank Domain Lantern frame.
 * Cannot be fueled or lit directly; must first be crafted into an attuned
 * Domain Lantern (Soul, Amethyst, Blaze, or Omni) on a crafting table.
 */
public class BaseLanternItem extends Item {

    public BaseLanternItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.base_lantern.unattuned").withStyle(ChatFormatting.GRAY),
                    true
            );
        }
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.base_lantern.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.base_lantern.hint").withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
