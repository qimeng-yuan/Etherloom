package com.etherloom.modules.lantern.block;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.item.BaseLanternItem;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.PedestalPowerCoreItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Light-Domain Pedestal block ({@code lantern_pedestal}):
 * <ul>
 *   <li>Mounts stationary area-compatible Domain Lanterns (Soul, Blaze, Nightvision, Elixir, Verdant, Omni)</li>
 *   <li>Accepts pedestal-only {@link PedestalPowerCoreItem}s for permanent zero-fuel operation</li>
 *   <li>Right-click with lantern/core to mount or swap; right-click empty hand to retrieve lantern;
 *       Sneak + Right-click empty hand to retrieve core or toggle lantern power</li>
 *   <li>Redstone signal pauses domain execution cleanly</li>
 * </ul>
 */
public class LanternPedestalBlock extends BaseEntityBlock {

    public static final MapCodec<LanternPedestalBlock> CODEC = simpleCodec(LanternPedestalBlock::new);
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final BooleanProperty HAS_CORE = BooleanProperty.create("has_core");

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(2.0, 0.0, 2.0, 14.0, 3.0, 14.0),
            Block.box(4.0, 3.0, 4.0, 12.0, 10.0, 12.0),
            Block.box(2.0, 10.0, 2.0, 14.0, 13.0, 14.0)
    );

    public LanternPedestalBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(HAS_CORE, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, HAS_CORE);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LanternPedestalBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, LanternBlocks.LANTERN_PEDESTAL_BE.get(), LanternPedestalBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof LanternPedestalBlockEntity be)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // 1. Insert or swap Pedestal Power Core
        if (stack.getItem() instanceof PedestalPowerCoreItem) {
            if (!level.isClientSide()) {
                ItemStack previous = be.swapCore(stack.copyWithCount(1));
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                if (!previous.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(previous);
                }
                level.playSound(null, pos, EtherloomSounds.LANTERN_UPGRADE.get(), SoundSource.BLOCKS, 0.7f, 1.08f);
                if (be.hasLantern()) {
                    if (be.hasMatchingPermanentCore()) {
                        player.displayClientMessage(
                                Component.translatable("message.etherloom.pedestal.core_active").withStyle(ChatFormatting.GOLD),
                                true
                        );
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.etherloom.pedestal.core_mismatch").withStyle(ChatFormatting.YELLOW),
                                true
                        );
                    }
                } else {
                    player.displayClientMessage(
                            Component.translatable("message.etherloom.pedestal.core_inserted").withStyle(ChatFormatting.AQUA),
                            true
                    );
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }

        // 2. Reject unattuned base lantern politely
        if (stack.getItem() instanceof BaseLanternItem) {
            if (!level.isClientSide()) {
                level.playSound(null, pos, SoundEvents.LANTERN_HIT, SoundSource.BLOCKS, 0.5f, 0.7f);
                player.displayClientMessage(
                        Component.translatable("message.etherloom.base_lantern.unattuned").withStyle(ChatFormatting.GRAY),
                        true
                );
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }

        // 3. Mount or swap compatible Domain Lantern
        if (stack.getItem() instanceof DomainLanternItem) {
            if (!LanternPedestalBlockEntity.canMountLantern(stack)) {
                if (!level.isClientSide()) {
                    level.playSound(null, pos, SoundEvents.LANTERN_HIT, SoundSource.BLOCKS, 0.5f, 0.7f);
                    player.displayClientMessage(
                            Component.translatable("message.etherloom.pedestal.unsupported_lantern").withStyle(ChatFormatting.RED),
                            true
                    );
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide());
            }

            if (!level.isClientSide()) {
                ItemStack previous = be.swapLantern(stack.copyWithCount(1));
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                if (!previous.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(previous);
                }
                level.playSound(null, pos, EtherloomSounds.LANTERN_IGNITE.get(), SoundSource.BLOCKS, 0.7f, 1.05f);
                if (be.hasMatchingPermanentCore()) {
                    player.displayClientMessage(
                            Component.translatable("message.etherloom.pedestal.mounted_permanent").withStyle(ChatFormatting.GOLD),
                            true
                    );
                } else {
                    player.displayClientMessage(
                            Component.translatable("message.etherloom.pedestal.mounted").withStyle(ChatFormatting.GREEN),
                            true
                    );
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof LanternPedestalBlockEntity be)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        // Sneak + Right-click: retrieve Pedestal Core first, or toggle lantern power when no core installed
        if (player.isShiftKeyDown()) {
            if (be.hasCore()) {
                ItemStack extracted = be.extractCore();
                player.getInventory().placeItemBackInInventory(extracted);
                level.playSound(null, pos, EtherloomSounds.UI_CLICK.get(), SoundSource.BLOCKS, 0.65f, 0.9f);
                player.displayClientMessage(
                        Component.translatable("message.etherloom.pedestal.core_removed").withStyle(ChatFormatting.GRAY),
                        true
                );
                return InteractionResult.CONSUME;
            }
            if (be.hasLantern()) {
                boolean nowOn = be.toggleMountedLantern();
                level.playSound(null, pos,
                        nowOn ? EtherloomSounds.LANTERN_IGNITE.get() : EtherloomSounds.LANTERN_EXTINGUISH.get(),
                        SoundSource.BLOCKS, 0.7f, 1.0f);
                player.displayClientMessage(
                        Component.translatable(nowOn ? "message.etherloom.lantern.enabled" : "message.etherloom.lantern.disabled")
                                .withStyle(nowOn ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                        true
                );
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }

        // Normal Right-click: retrieve mounted Lantern first, otherwise retrieve Core
        if (be.hasLantern()) {
            ItemStack extracted = be.extractLantern();
            player.getInventory().placeItemBackInInventory(extracted);
            level.playSound(null, pos, EtherloomSounds.LANTERN_REFUEL.get(), SoundSource.BLOCKS, 0.65f, 0.88f);
            return InteractionResult.CONSUME;
        }
        if (be.hasCore()) {
            ItemStack extracted = be.extractCore();
            player.getInventory().placeItemBackInInventory(extracted);
            level.playSound(null, pos, EtherloomSounds.UI_CLICK.get(), SoundSource.BLOCKS, 0.65f, 0.9f);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof LanternPedestalBlockEntity be) {
                if (be.hasLantern()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, be.getLantern().copy());
                }
                if (be.hasCore()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, be.getCore().copy());
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
