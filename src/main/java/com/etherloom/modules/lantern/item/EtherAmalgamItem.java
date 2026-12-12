package com.etherloom.modules.lantern.item;

import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Optional;

/**
 * Dynamic composite fuel synthesized from any count and combination of base fuels
 * (Soul Sand/Soil, Amethyst Shard, Blaze Powder, Spider Eye) for powering the Omni-Domain Lantern.
 */
public class EtherAmalgamItem extends Item {

    public EtherAmalgamItem(Properties properties) {
        super(properties);
    }

    public static EtherAmalgamComponent getAmalgamData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.ETHER_AMALGAM.get(), EtherAmalgamComponent.EMPTY);
    }

    public static void setAmalgamData(ItemStack stack, EtherAmalgamComponent data) {
        stack.set(LanternComponents.ETHER_AMALGAM.get(), data);
    }

    public static ItemStack createStack(List<String> effects, int burnTicks) {
        ItemStack stack = new ItemStack(LanternItems.ETHER_AMALGAM.get());
        setAmalgamData(stack, new EtherAmalgamComponent(effects, burnTicks));
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return getAmalgamData(stack).isValid() || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        EtherAmalgamComponent data = getAmalgamData(stack);

        if (!data.isValid()) {
            tooltip.add(Component.translatable("tooltip.etherloom.ether_amalgam.empty").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            MutableComponent effectListText = Component.empty();
            for (int i = 0; i < data.effects().size(); i++) {
                String effectId = data.effects().get(i);
                Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findById(effectId);
                if (fuelOpt.isEmpty()) {
                    continue;
                }
                LanternFuelType fuel = fuelOpt.get();
                if (i > 0) {
                    effectListText.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                }
                effectListText.append(fuel.shortName().copy().withStyle(Style.EMPTY.withColor(fuel.colorRgb())));
            }

            tooltip.add(Component.translatable("tooltip.etherloom.ether_amalgam.effects", effectListText)
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.etherloom.ether_amalgam.duration", DomainLanternItem.formatTicks(data.burnTicks()))
                    .withStyle(ChatFormatting.GRAY));

            for (String effectId : data.effects()) {
                LanternFuelRegistry.findById(effectId)
                        .ifPresent(fuel -> tooltip.add(
                                Component.literal("• ").withStyle(Style.EMPTY.withColor(fuel.colorRgb()))
                                        .append(fuel.effectSummary().copy().withStyle(ChatFormatting.AQUA))
                        ));
            }
        }

        tooltip.add(Component.translatable("tooltip.etherloom.ether_amalgam.desc").withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
