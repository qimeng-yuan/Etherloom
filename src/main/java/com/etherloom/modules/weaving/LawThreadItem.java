package com.etherloom.modules.weaving;

import com.etherloom.core.registry.EtherloomSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
 * Infused threads can be woven onto blocks directly via right-click or consumed in bulk
 * by the {@link LawShuttleItem}.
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
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (trait == null) {
            if (!level.isClientSide()) {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.use_shuttle_extract")
                                .withStyle(ChatFormatting.GRAY),
                        true
                );
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        BlockPos pos = context.getClickedPos();
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        LawWeaveManager.WeaveResult result = LawWeaveManager.addTrait(serverLevel, pos, trait);
        switch (result) {
            case SUCCESS -> {
                if (!player.isCreative()) {
                    context.getItemInHand().shrink(1);
                }
                spawnTraitParticles(serverLevel, pos, trait, 14);
                serverLevel.playSound(null, pos, EtherloomSounds.LANTERN_UPGRADE.get(), SoundSource.BLOCKS, 0.75F, 1.15F);
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.woven_single", trait.displayName())
                                .withStyle(Style.EMPTY.withColor(trait.colorRgb())),
                        true
                );
                return InteractionResult.CONSUME;
            }
            case ALREADY_PRESENT -> {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.already_woven", trait.displayName())
                                .withStyle(ChatFormatting.GOLD),
                        true
                );
                return InteractionResult.FAIL;
            }
            case MAX_TRAITS_REACHED -> {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.max_traits", LawTrait.MAX_TRAITS_PER_BLOCK)
                                .withStyle(ChatFormatting.RED),
                        true
                );
                return InteractionResult.FAIL;
            }
            default -> {
                return InteractionResult.PASS;
            }
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (trait == null) {
            tooltip.add(Component.translatable("tooltip.etherloom.blank_law_thread").withStyle(ChatFormatting.GRAY));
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
