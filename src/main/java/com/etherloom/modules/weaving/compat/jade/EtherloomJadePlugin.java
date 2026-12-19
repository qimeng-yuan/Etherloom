package com.etherloom.modules.weaving.compat.jade;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.block.LanternPedestalBlock;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.List;

/**
 * Optional Jade integration plugin for NeoForge 1.21.1.
 * Discovered by Jade via {@link WailaPlugin}; never class-loaded unless Jade is installed.
 * <p>
 * Displays color-coded woven Block Laws on any woven block (with full effect breakdown while
 * sneaking) and live lantern/core/fuel status on {@link LanternPedestalBlock}.
 */
@WailaPlugin
public final class EtherloomJadePlugin implements IWailaPlugin {

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(LawWeaveProvider.INSTANCE, Block.class);
        registration.registerBlockComponent(PedestalProvider.INSTANCE, LanternPedestalBlock.class);
    }

    private enum LawWeaveProvider implements IBlockComponentProvider {
        INSTANCE;

        private static final ResourceLocation UID = ModConstants.id("law_weaving");

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            List<LawTrait> traits = LawWeaveManager.getClientInspectableTraits(accessor.getLevel(), accessor.getPosition());
            if (traits.isEmpty()) {
                return;
            }
            boolean veiledVisible = LawWeaveManager.isClientVeiledVisible(accessor.getPosition());

            if (accessor.showDetails()) {
                MutableComponent header = Component.translatable(
                        "jade.etherloom.weaving.header",
                        traits.size(),
                        LawTrait.MAX_TRAITS_PER_BLOCK
                ).withStyle(ChatFormatting.AQUA);
                if (veiledVisible) {
                    header.append(Component.literal("  "))
                            .append(Component.translatable("jade.etherloom.weaving.veiled_badge")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                tooltip.add(header);
                for (LawTrait trait : traits) {
                    MutableComponent line = Component.literal("● ")
                            .withStyle(Style.EMPTY.withColor(trait.colorRgb()))
                            .append(trait.displayName().copy().withStyle(Style.EMPTY.withColor(trait.colorRgb())))
                            .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                            .append(trait.shortName().copy().withStyle(ChatFormatting.GRAY));
                    tooltip.add(line);
                }
            } else {
                MutableComponent inline = Component.translatable("jade.etherloom.weaving.inline_prefix")
                        .withStyle(ChatFormatting.GRAY);
                for (int i = 0; i < traits.size(); i++) {
                    LawTrait trait = traits.get(i);
                    if (i > 0) {
                        inline.append(Component.literal("  "));
                    }
                    inline.append(Component.literal("● ").withStyle(Style.EMPTY.withColor(trait.colorRgb())));
                    inline.append(trait.displayName().copy().withStyle(Style.EMPTY.withColor(trait.colorRgb())));
                }
                if (veiledVisible) {
                    inline.append(Component.literal("  "))
                            .append(Component.translatable("jade.etherloom.weaving.veiled_badge")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                tooltip.add(inline);
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }
    }

    private enum PedestalProvider implements IBlockComponentProvider {
        INSTANCE;

        private static final ResourceLocation UID = ModConstants.id("lantern_pedestal");

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof LanternPedestalBlockEntity be)) {
                return;
            }
            ItemStack lantern = be.getLantern();
            if (lantern.isEmpty()) {
                tooltip.add(Component.translatable("gui.etherloom.pedestal.lantern_empty")
                        .withStyle(ChatFormatting.GRAY));
                return;
            }

            tooltip.add(Component.translatable("jade.etherloom.pedestal.lantern", lantern.getHoverName())
                    .withStyle(ChatFormatting.AQUA));

            if (be.isRedstonePaused()) {
                tooltip.add(Component.translatable("gui.etherloom.pedestal.status.redstone")
                        .withStyle(ChatFormatting.GOLD));
            } else if (be.hasMatchingPermanentCore()) {
                tooltip.add(Component.translatable("gui.etherloom.pedestal.status.permanent")
                        .withStyle(ChatFormatting.GREEN));
            } else if (lantern.getItem() instanceof DomainLanternItem) {
                LanternFuelComponent fuel = DomainLanternItem.getFuelData(lantern);
                if (fuel.hasFuel()) {
                    tooltip.add(Component.translatable(
                            "gui.etherloom.pedestal.fuel_remaining",
                            DomainLanternItem.formatTicks(fuel.fuelTicks())
                    ).withStyle(ChatFormatting.GRAY));
                } else {
                    tooltip.add(Component.translatable("gui.etherloom.pedestal.fuel_empty")
                            .withStyle(ChatFormatting.GOLD));
                }
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }
    }
}
