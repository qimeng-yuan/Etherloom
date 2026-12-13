package com.etherloom.modules.weaving;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The Law Shuttle: extracts physical laws from world blocks into Blank Law Threads,
 * weaves Law Threads onto single blocks or 3x3 planes, and strips woven traits cleanly back into threads.
 */
public class LawShuttleItem extends Item {

    public LawShuttleItem(Properties properties) {
        super(properties);
    }

    public static ShuttleConfig getConfig(ItemStack stack) {
        ShuttleConfig cfg = stack.get(WeavingComponents.SHUTTLE_CONFIG.get());
        return cfg != null ? cfg : ShuttleConfig.DEFAULT;
    }

    public static void setConfig(ItemStack stack, ShuttleConfig config) {
        stack.set(WeavingComponents.SHUTTLE_CONFIG.get(), config);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            LanternClientHandlers.openLawShuttleScreen(hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();

        // Sneak + Right-Click opens the shuttle configuration panel from anywhere
        if (player.isShiftKeyDown()) {
            if (level.isClientSide()) {
                LanternClientHandlers.openLawShuttleScreen(context.getHand());
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        ShuttleConfig cfg = getConfig(stack);
        return switch (cfg.mode()) {
            case ShuttleConfig.MODE_EXTRACT -> handleExtract(serverLevel, player, stack, cfg, context.getClickedPos());
            case ShuttleConfig.MODE_STRIP -> handleStrip(serverLevel, player, cfg, context.getClickedPos(), context.getClickedFace());
            default -> handleWeave(serverLevel, player, cfg, context.getClickedPos(), context.getClickedFace());
        };
    }

    private InteractionResult handleExtract(ServerLevel level, Player player, ItemStack shuttleStack, ShuttleConfig cfg, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        LawTrait extracted = LawTrait.fromSourceBlock(state);
        if (extracted == null) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.no_extractable_law")
                            .withStyle(ChatFormatting.GRAY),
                    true
            );
            return InteractionResult.FAIL;
        }

        Item blankItem = WeavingItems.BLANK_LAW_THREAD.get();
        if (!player.isCreative() && !consumeOneItem(player, blankItem)) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.need_blank_thread")
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
            return InteractionResult.FAIL;
        }

        ItemStack resultThread = new ItemStack(extracted.threadItem());
        player.getInventory().placeItemBackInInventory(resultThread);
        // Conveniently pre-select the newly extracted trait for immediate weaving
        setConfig(shuttleStack, cfg.withSelectedTrait(extracted.id()));

        LawThreadItem.spawnTraitParticles(level, pos, extracted, 18);
        level.playSound(null, pos, EtherloomSounds.LANTERN_TYPE_SWITCH.get(), SoundSource.BLOCKS, 0.85F, 1.2F);
        player.displayClientMessage(
                Component.translatable("message.etherloom.weaving.extracted", extracted.displayName())
                        .withStyle(Style.EMPTY.withColor(extracted.colorRgb())),
                true
        );
        return InteractionResult.CONSUME;
    }

    private InteractionResult handleWeave(ServerLevel level, Player player, ShuttleConfig cfg, BlockPos clickedPos, Direction face) {
        LawTrait trait = cfg.selectedTrait();
        Item threadItem = trait.threadItem();
        List<BlockPos> targets = collectBrushTargets(level, clickedPos, face, cfg.areaBrush3x3());

        int wovenCount = 0;
        int alreadyCount = 0;
        int fullCount = 0;
        boolean ranOut = false;

        for (BlockPos targetPos : targets) {
            if (!player.isCreative() && countItemInInventory(player, threadItem) <= 0) {
                ranOut = true;
                break;
            }
            LawWeaveManager.WeaveResult res = LawWeaveManager.addTrait(level, targetPos, trait);
            switch (res) {
                case SUCCESS -> {
                    if (!player.isCreative()) {
                        consumeOneItem(player, threadItem);
                    }
                    wovenCount++;
                    LawThreadItem.spawnTraitParticles(level, targetPos, trait, targets.size() > 1 ? 6 : 14);
                }
                case ALREADY_PRESENT -> alreadyCount++;
                case MAX_TRAITS_REACHED -> fullCount++;
                default -> {
                }
            }
        }

        if (wovenCount > 0) {
            level.playSound(null, clickedPos, EtherloomSounds.LANTERN_UPGRADE.get(), SoundSource.BLOCKS, 0.8F, 1.12F);
            if (wovenCount == 1) {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.woven_single", trait.displayName())
                                .withStyle(Style.EMPTY.withColor(trait.colorRgb())),
                        true
                );
            } else {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.woven_batch", wovenCount, trait.displayName())
                                .withStyle(Style.EMPTY.withColor(trait.colorRgb())),
                        true
                );
            }
            return InteractionResult.CONSUME;
        }

        if (ranOut) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.need_law_thread", trait.displayName())
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
        } else if (fullCount > 0 && alreadyCount == 0) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.max_traits", LawTrait.MAX_TRAITS_PER_BLOCK)
                            .withStyle(ChatFormatting.RED),
                    true
            );
        } else {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.already_woven", trait.displayName())
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
        }
        return InteractionResult.FAIL;
    }

    private InteractionResult handleStrip(ServerLevel level, Player player, ShuttleConfig cfg, BlockPos clickedPos, Direction face) {
        List<BlockPos> targets = collectBrushTargets(level, clickedPos, face, cfg.areaBrush3x3());
        int totalThreads = 0;
        int blocksStripped = 0;

        for (BlockPos targetPos : targets) {
            List<LawTrait> removed = LawWeaveManager.clearAllTraits(level, targetPos);
            if (!removed.isEmpty()) {
                blocksStripped++;
                totalThreads += removed.size();
                if (!player.isCreative()) {
                    for (LawTrait t : removed) {
                        player.getInventory().placeItemBackInInventory(new ItemStack(t.threadItem()));
                    }
                }
                level.sendParticles(
                        ParticleTypes.ENCHANTED_HIT,
                        targetPos.getX() + 0.5,
                        targetPos.getY() + 0.5,
                        targetPos.getZ() + 0.5,
                        8,
                        0.32,
                        0.32,
                        0.32,
                        0.04
                );
            }
        }

        if (totalThreads > 0) {
            level.playSound(null, clickedPos, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.85F, 1.15F);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.stripped", totalThreads, blocksStripped)
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
            return InteractionResult.CONSUME;
        }

        player.displayClientMessage(
                Component.translatable("message.etherloom.weaving.nothing_to_strip")
                        .withStyle(ChatFormatting.GRAY),
                true
        );
        return InteractionResult.FAIL;
    }

    /**
     * Computes either the single target block or a 3x3 planar grid perpendicular to the clicked face.
     * Shared between server execution and client 3D wireframe preview.
     */
    public static List<BlockPos> collectBrushTargets(Level level, BlockPos center, Direction face, boolean brush3x3) {
        List<BlockPos> result = new ArrayList<>(brush3x3 ? 9 : 1);
        if (!brush3x3) {
            if (!level.getBlockState(center).isAir()) {
                result.add(center);
            }
            return result;
        }
        Direction.Axis axis = face.getAxis();
        for (int u = -1; u <= 1; u++) {
            for (int v = -1; v <= 1; v++) {
                BlockPos pos = switch (axis) {
                    case Y -> center.offset(u, 0, v);
                    case Z -> center.offset(u, v, 0);
                    case X -> center.offset(0, v, u);
                };
                if (!level.getBlockState(pos).isAir()) {
                    result.add(pos);
                }
            }
        }
        return result;
    }

    public static int countItemInInventory(Player player, Item item) {
        int count = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(item)) {
                count += st.getCount();
            }
        }
        return count;
    }

    public static boolean consumeOneItem(Player player, Item item) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(item)) {
                st.shrink(1);
                return true;
            }
        }
        return false;
    }

    public static Component modeDisplayName(int mode) {
        return switch (mode) {
            case ShuttleConfig.MODE_EXTRACT -> Component.translatable("gui.etherloom.weaving.mode.extract");
            case ShuttleConfig.MODE_STRIP -> Component.translatable("gui.etherloom.weaving.mode.strip");
            default -> Component.translatable("gui.etherloom.weaving.mode.weave");
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ShuttleConfig cfg = getConfig(stack);
        LawTrait trait = cfg.selectedTrait();
        tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_mode", modeDisplayName(cfg.mode()))
                .withStyle(ChatFormatting.AQUA));
        if (cfg.mode() == ShuttleConfig.MODE_WEAVE) {
            tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_trait",
                    trait.displayName().copy().withStyle(Style.EMPTY.withColor(trait.colorRgb())))
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
