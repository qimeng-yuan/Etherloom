package com.etherloom.modules.lantern.item;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;

/**
 * Unattuned blank Domain Lantern frame.
 * Cannot be fueled or lit directly; must first be crafted into an attuned
 * Domain Lantern (Soul, Amethyst, Blaze, or Omni) on a crafting table.
 */
public class BaseLanternItem extends Item {

    public BaseLanternItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!world.isClient()) {
            user.sendMessage(
                    Text.translatable("message.etherloom.base_lantern.unattuned").formatted(Formatting.GRAY),
                    true
            );
        }
        return TypedActionResult.fail(stack);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.etherloom.base_lantern.desc").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("tooltip.etherloom.base_lantern.hint").formatted(Formatting.DARK_GRAY));
        super.appendTooltip(stack, context, tooltip, type);
    }
}
