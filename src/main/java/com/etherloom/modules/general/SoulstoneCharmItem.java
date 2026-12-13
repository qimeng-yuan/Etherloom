package com.etherloom.modules.general;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Soulstone Charm ({@code etherloom:soulstone_charm}):
 * Equippable in the Curios/Accessories {@code charm} slot (or held in mainhand/offhand).
 * Gains +1 charge per hostile enemy slain (up to {@value #MAX_CHARGE}). Once fully charged,
 * fatal damage consumes all 30 charges to trigger a reusable, enhanced Totem of Undying rescue.
 */
public class SoulstoneCharmItem extends Item {

    public static final int MAX_CHARGE = 30;
    private static final int CHARGE_BAR_COLOR = 0x38D9D9;

    public SoulstoneCharmItem(Properties properties) {
        super(properties);
    }

    public static int getCharge(ItemStack stack) {
        Integer val = stack.get(GeneralComponents.SOULSTONE_CHARM_CHARGE.get());
        return val == null ? 0 : Mth.clamp(val, 0, MAX_CHARGE);
    }

    public static void setCharge(ItemStack stack, int charge) {
        stack.set(GeneralComponents.SOULSTONE_CHARM_CHARGE.get(), Mth.clamp(charge, 0, MAX_CHARGE));
    }

    public static boolean isCharged(ItemStack stack) {
        return getCharge(stack) >= MAX_CHARGE;
    }

    public static ItemStack createChargedStack() {
        ItemStack stack = new ItemStack(GeneralItems.SOULSTONE_CHARM.get());
        setCharge(stack, MAX_CHARGE);
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isCharged(stack);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        int charge = getCharge(stack);
        return charge > 0 && charge < MAX_CHARGE;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0f * (getCharge(stack) / (float) MAX_CHARGE));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return CHARGE_BAR_COLOR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int charge = getCharge(stack);
        if (charge >= MAX_CHARGE) {
            tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.ready", charge, MAX_CHARGE)
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.charge", charge, MAX_CHARGE)
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.desc_charge", MAX_CHARGE)
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.desc_totem")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("tooltip.etherloom.soulstone_charm.slot_hint")
                .withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
