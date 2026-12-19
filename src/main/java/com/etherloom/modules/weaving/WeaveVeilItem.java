package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * Consumable mystical silk shroud applied onto a woven block to hide its Block Laws from
 * Jade tooltips, Weave Goggles, Law Shuttle Vision, and the Pointer HUD for all players
 * other than the player who applied it (and optionally OPs, controlled by
 * {@code config/etherloom-common.toml}).
 */
public class WeaveVeilItem extends Item {

    private static final DustParticleOptions VEIL_DUST =
            new DustParticleOptions(new Vector3f(0.55f, 0.36f, 0.96f), 0.9f);

    public WeaveVeilItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        ServerLevel serverLevel = (ServerLevel) level;
        BlockPos pos = context.getClickedPos();
        int mask = LawWeaveManager.getServerMaskFast(serverLevel, pos);
        if (mask == 0) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.veil_no_traits")
                            .withStyle(ChatFormatting.GRAY),
                    true
            );
            return InteractionResult.FAIL;
        }

        UUID existingOwner = LawWeaveManager.getServerVeilOwner(serverLevel, pos);
        if (existingOwner != null) {
            // Never leak the existence of a hidden block to unauthorized players!
            if (LawWeaveManager.isConcealedFrom(player, existingOwner)) {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.veil_no_traits")
                                .withStyle(ChatFormatting.GRAY),
                        true
                );
                return InteractionResult.FAIL;
            }

            // Authorized viewer (owner or bypassing OP): Sneak + Right-click lifts the veil and refunds the item
            if (player.isShiftKeyDown()) {
                LawWeaveManager.setVeilOwner(serverLevel, pos, null);
                if (!player.isCreative()) {
                    ItemStack refund = new ItemStack(WeavingItems.WEAVE_VEIL.get());
                    if (!player.getInventory().add(refund)) {
                        player.drop(refund, false);
                    }
                }
                serverLevel.playSound(null, pos, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.72F, 1.25F);
                spawnVeilParticles(serverLevel, pos, 8);
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.veil_removed")
                                .withStyle(ChatFormatting.AQUA),
                        true
                );
                return InteractionResult.CONSUME;
            }

            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.veil_already")
                            .withStyle(ChatFormatting.LIGHT_PURPLE),
                    true
            );
            return InteractionResult.FAIL;
        }

        // Apply concealment bound to this player's UUID
        if (!LawWeaveManager.setVeilOwner(serverLevel, pos, player.getUUID())) {
            return InteractionResult.FAIL;
        }
        if (!player.isCreative()) {
            context.getItemInHand().shrink(1);
        }
        serverLevel.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.85F, 1.35F);
        spawnVeilParticles(serverLevel, pos, 14);
        player.displayClientMessage(
                Component.translatable("message.etherloom.weaving.veil_applied")
                        .withStyle(ChatFormatting.LIGHT_PURPLE),
                true
        );
        return InteractionResult.CONSUME;
    }

    private static void spawnVeilParticles(ServerLevel level, BlockPos pos, int count) {
        level.sendParticles(
                VEIL_DUST,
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

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.weave_veil.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.weave_veil.owner_hint").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.etherloom.weave_veil.op_hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
