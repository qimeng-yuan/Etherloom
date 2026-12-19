package com.etherloom.modules.lantern.item;

import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import javax.annotation.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Pedestal-exclusive permanent supply core bound to one pedestal-compatible lantern fuel type.
 * Can ONLY be inserted into a {@code lantern_pedestal} block — never installed directly onto a handheld lantern.
 */
public class PedestalPowerCoreItem extends Item {

    private final String targetFuelId;
    private final int colorRgb;

    public PedestalPowerCoreItem(String targetFuelId, int colorRgb, Properties properties) {
        super(properties);
        this.targetFuelId = targetFuelId;
        this.colorRgb = colorRgb;
    }

    public String getTargetFuelId() {
        return targetFuelId;
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public boolean matchesLantern(ItemStack lanternStack) {
        return lanternStack.getItem() instanceof DomainLanternItem dl
                && targetFuelId.equals(dl.getBoundFuelId());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findById(targetFuelId);
        Component targetName = fuelOpt
                .map(ft -> ft.shortName().copy().withStyle(Style.EMPTY.withColor(colorRgb)))
                .orElse(Component.literal(targetFuelId).withStyle(Style.EMPTY.withColor(colorRgb)));
        tooltip.add(Component.translatable("tooltip.etherloom.pedestal_core.target", targetName).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.pedestal_core.pedestal_only").withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
