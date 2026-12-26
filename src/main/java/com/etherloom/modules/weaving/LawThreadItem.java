package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A spool of either blank or law-infused thread.
 * Threads cannot be woven onto blocks directly; they are consumed by the {@link LawShuttleItem}.
 */
public class LawThreadItem extends Item {

    @Nullable
    private final LawTrait trait;

    public LawThreadItem(@Nullable LawTrait trait, Properties properties) {
        super(properties);
        this.trait = trait;
    }

    @Nullable
    public LawTrait trait() {
        return trait;
    }

    public boolean isBlank() {
        return trait == null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player != null && !level.isClientSide()) {
            String key = trait == null
                    ? "message.etherloom.weaving.use_shuttle_extract"
                    : "message.etherloom.weaving.thread_use_shuttle";
            player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY), true);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (trait == null) {
            tooltip.add(Component.translatable("tooltip.etherloom.blank_law_thread").withStyle(ChatFormatting.GRAY));
        } else if (trait == LawTrait.EMERALD) {
            tooltip.add(trait.description().copy().withStyle(Style.EMPTY.withColor(trait.colorRgb())));
            tooltip.add(Component.translatable("tooltip.etherloom.emerald_law_thread_craft").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(trait.description().copy().withStyle(Style.EMPTY.withColor(trait.colorRgb())));
            tooltip.add(Component.translatable("tooltip.etherloom.law_thread_use").withStyle(ChatFormatting.GRAY));
        }
    }

    public static void spawnTraitParticles(ServerLevel level, BlockPos pos, LawTrait trait, int count) {
        int rgb = trait.colorRgb();
        Vector3f color = new Vector3f(
                ((rgb >> 16) & 0xFF) / 255.0F,
                ((rgb >> 8) & 0xFF) / 255.0F,
                (rgb & 0xFF) / 255.0F
        );
        DustParticleOptions dust = new DustParticleOptions(color, 1.05F);
        level.sendParticles(
                dust,
                pos.getX() + 0.5,
                pos.getY() + 0.5,
                pos.getZ() + 0.5,
                count,
                0.38,
                0.38,
                0.38,
                0.02
        );
    }
}
