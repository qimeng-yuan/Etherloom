package com.etherloom.modules.weaving;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.network.LawShuttleBackpackSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Supports optional Sophisticated Backpacks linking via {@code BackpackFeedModuleItem}.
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
        } else if (player instanceof ServerPlayer sp && getConfig(stack).backpackLinked()) {
            LawShuttleBackpackSyncPayload.sendTo(sp);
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
            } else if (player instanceof ServerPlayer sp && getConfig(stack).backpackLinked()) {
                LawShuttleBackpackSyncPayload.sendTo(sp);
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
        InteractionResult result = switch (cfg.mode()) {
            case ShuttleConfig.MODE_EXTRACT -> handleExtract(serverLevel, player, stack, cfg, context.getClickedPos());
            case ShuttleConfig.MODE_STRIP -> handleStrip(serverLevel, player, cfg, context.getClickedPos(), context.getClickedFace());
            default -> handleWeave(serverLevel, player, cfg, context.getClickedPos(), context.getClickedFace());
        };
        if (cfg.backpackLinked() && player instanceof ServerPlayer sp) {
            LawShuttleBackpackSyncPayload.sendTo(sp);
        }
        return result;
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
        int blankCost = extracted.extractBlankCost();
        if (!player.isCreative()) {
            if (countAvailableThreads(player, blankItem, cfg.backpackLinked()) < blankCost) {
                player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.need_blank_thread_count", blankCost)
                                .withStyle(ChatFormatting.GOLD),
                        true
                );
                return InteractionResult.FAIL;
            }
            for (int c = 0; c < blankCost; c++) {
                consumeOneThread(player, blankItem, cfg.backpackLinked());
            }
        }

        giveThreadBack(player, new ItemStack(extracted.threadItem()), cfg.backpackLinked());
        setConfig(shuttleStack, cfg.withSelectedTrait(extracted.id()));

        LawThreadItem.spawnTraitParticles(level, pos, extracted, 18);
        level.playSound(null, pos, EtherloomSounds.LANTERN_TYPE_SWITCH.get(), SoundSource.BLOCKS, 0.85F, 1.2F);
        player.displayClientMessage(
                Component.translatable("message.etherloom.weaving.extracted", extracted.displayName())
                        .withStyle(Style.EMPTY.withColor(extracted.colorRgb())),
                true
        );
        EtherloomTriggers.award(player, EtherloomTriggers.LAW_EXTRACT);
        return InteractionResult.CONSUME;
    }

    private InteractionResult handleWeave(ServerLevel level, Player player, ShuttleConfig cfg, BlockPos clickedPos, Direction face) {
        LawTrait trait = cfg.selectedTrait();
        Item threadItem = trait.threadItem();
        boolean bpLink = cfg.backpackLinked();
        List<BlockPos> targets = collectBrushTargets(level, clickedPos, face, cfg.areaBrush3x3());

        int wovenCount = 0;
        int alreadyCount = 0;
        int fullCount = 0;
        boolean ranOut = false;

        for (BlockPos targetPos : targets) {
            if (!player.isCreative() && countAvailableThreads(player, threadItem, bpLink) <= 0) {
                ranOut = true;
                break;
            }
            LawWeaveManager.WeaveResult res = LawWeaveManager.addTrait(level, targetPos, trait);
            switch (res) {
                case SUCCESS -> {
                    if (!player.isCreative()) {
                        consumeOneThread(player, threadItem, bpLink);
                    }
                    wovenCount++;
                    LawThreadItem.spawnTraitParticles(level, targetPos, trait, targets.size() > 1 ? 6 : 14);
                    int updatedMask = LawWeaveManager.getServerMaskFast(level, targetPos);
                    if (Integer.bitCount(updatedMask) >= LawTrait.MAX_TRAITS_PER_BLOCK) {
                        EtherloomTriggers.award(player, EtherloomTriggers.LAW_TRINITY);
                    }
                    int chaosMask = LawTrait.BOUNCY.bitMask() | LawTrait.SLIPPERY.bitMask() | LawTrait.SPEEDY.bitMask();
                    if ((updatedMask & chaosMask) == chaosMask) {
                        EtherloomTriggers.award(player, EtherloomTriggers.PHYSICS_ENRAGED);
                    }
                }
                case ALREADY_PRESENT -> alreadyCount++;
                case MAX_TRAITS_REACHED -> fullCount++;
                default -> {
                }
            }
        }

        if (wovenCount > 0) {
            EtherloomTriggers.award(player, EtherloomTriggers.LAW_WEAVE);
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
            LawWeaveManager.ClearResult cleared = LawWeaveManager.clearAllWithVeil(level, targetPos);
            List<LawTrait> removed = cleared.traits();
            if (!removed.isEmpty()) {
                blocksStripped++;
                totalThreads += removed.size();
                if (!player.isCreative()) {
                    for (LawTrait t : removed) {
                        giveThreadBack(player, new ItemStack(t.threadItem()), cfg.backpackLinked());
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
            EtherloomTriggers.award(player, EtherloomTriggers.LAW_STRIP);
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

    private static void giveThreadBack(Player player, ItemStack stack, boolean backpackLinked) {
        if (player.getInventory().add(stack)) {
            return;
        }
        if (backpackLinked && SophisticatedBackpackCompat.isLoaded()) {
            ItemStack rem = SophisticatedBackpackCompat.insertItem(player, stack);
            if (rem.isEmpty()) {
                return;
            }
            stack = rem;
        }
        player.getInventory().placeItemBackInInventory(stack);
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

    /**
     * Counts available threads across player inventory and (when {@code backpackLinked})
     * Sophisticated Backpacks (authoritative on server, synced cache on client).
     */
    public static int countAvailableThreads(Player player, Item item, boolean backpackLinked) {
        int total = countItemInInventory(player, item);
        if (!backpackLinked || !SophisticatedBackpackCompat.isLoaded()) {
            return total;
        }
        if (player.level().isClientSide()) {
            return total + ShuttleBackpackStockCache.getItemCount(item);
        }
        return total + SophisticatedBackpackCompat.countMatching(player, s -> s.is(item));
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

    public static boolean consumeOneThread(Player player, Item item, boolean backpackLinked) {
        if (consumeOneItem(player, item)) {
            return true;
        }
        if (backpackLinked && SophisticatedBackpackCompat.isLoaded()) {
            return SophisticatedBackpackCompat.consumeOne(player, s -> s.is(item));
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
        if (cfg.backpackLinked()) {
            tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_backpack_linked")
                    .withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.law_shuttle_scroll_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
