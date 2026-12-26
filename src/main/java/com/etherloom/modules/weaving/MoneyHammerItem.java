package com.etherloom.modules.weaving;

import com.etherloom.core.config.EtherloomConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.List;

/**
 * "Money? Money!" — a single-use counterfeit-emerald mallet.
 * Landing a critical hit on a merchant whose prices were doubled by Fake Emeralds consumes
 * the mallet, reduces that merchant's daily trade stock by 30%, and flips a 50/50 coin:
 * either slashing prices down to 50% of their original cost, or raising them by another 1.5x.
 * Usable at most once per merchant.
 */
public class MoneyHammerItem extends Item {

    public MoneyHammerItem(Properties properties) {
        super(properties);
    }

    public static ItemAttributeModifiers createAttributes() {
        return ItemAttributeModifiers.builder()
                .add(
                        Attributes.ATTACK_DAMAGE,
                        new AttributeModifier(BASE_ATTACK_DAMAGE_ID, 6.0, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND
                )
                .add(
                        Attributes.ATTACK_SPEED,
                        new AttributeModifier(BASE_ATTACK_SPEED_ID, -2.8, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND
                )
                .build();
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String discountPct = EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerDiscountChancePercent());
        String surgePct = EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerSurgeChancePercent());
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.desc").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.gamble", discountPct, surgePct).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.etherloom.money_hammer.limit").withStyle(ChatFormatting.GRAY));
    }
}
