package com.etherloom.modules.lantern.block;

import com.etherloom.modules.lantern.domain.LanternGuiController;
import com.etherloom.modules.lantern.domain.PedestalGuiController;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Light-Domain Pedestal block ({@code lantern_pedestal}):
 * <ul>
 *   <li>Renders mounted lanterns as real static 3D block models via {@link #LANTERN} multipart blockstate</li>
 *   <li>Renders socketed Pedestal Power Cores floating &amp; rotating inside the central chamber</li>
 *   <li>Right-click: opens the standalone 60 FPS Pedestal Control GUI to manage lantern &amp; power core</li>
 *   <li>Sneak + Right-click: opens the mounted lantern's standalone Lantern Control GUI directly</li>
 *   <li>Redstone signal pauses domain execution cleanly</li>
 * </ul>
 */
public class LanternPedestalBlock extends BaseEntityBlock {

    public static final MapCodec<LanternPedestalBlock> CODEC = simpleCodec(LanternPedestalBlock::new);
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final BooleanProperty HAS_CORE = BooleanProperty.create("has_core");
    public static final EnumProperty<MountedLanternType> LANTERN = EnumProperty.create("lantern", MountedLanternType.class);

    private static final VoxelShape PEDESTAL_SHAPE = Shapes.or(
            Block.box(2.0, 0.0, 2.0, 14.0, 3.0, 14.0),
            Block.box(4.0, 3.0, 4.0, 12.0, 10.0, 12.0),
            Block.box(2.0, 10.0, 2.0, 14.0, 13.0, 14.0)
    );

    private static final VoxelShape WITH_LANTERN_SHAPE = Shapes.or(
            PEDESTAL_SHAPE,
            Block.box(5.0, 13.0, 5.0, 11.0, 22.0, 11.0)
    );

    public LanternPedestalBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(LIT, false)
                .setValue(HAS_CORE, false)
                .setValue(LANTERN, MountedLanternType.NONE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, HAS_CORE, LANTERN);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(LANTERN) != MountedLanternType.NONE ? WITH_LANTERN_SHAPE : PEDESTAL_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PEDESTAL_SHAPE;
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

        // Sneak + Right-click opens the mounted lantern's GUI when a lantern is mounted
        if (player.isShiftKeyDown()) {
            if (!be.hasLantern() && stack.getItem() instanceof BlockItem) {
                // Allow normal sneak-placing blocks against an empty pedestal
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                openMountedLanternGui(serverPlayer, pos, be);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }

        // Normal Right-click opens the standalone Pedestal Management GUI (for lantern & pedestal core slots)
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            PedestalGuiController.openPedestalGui(serverPlayer, pos);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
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
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) {
                openMountedLanternGui(serverPlayer, pos, be);
            } else {
                PedestalGuiController.openPedestalGui(serverPlayer, pos);
            }
        }
        return InteractionResult.CONSUME;
    }

    private static void openMountedLanternGui(ServerPlayer player, BlockPos pos, LanternPedestalBlockEntity be) {
        if (!be.hasLantern()) {
            player.level().playSound(null, pos, SoundEvents.LANTERN_HIT, SoundSource.BLOCKS, 0.5f, 0.75f);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.pedestal.no_lantern_for_gui").withStyle(ChatFormatting.GRAY),
                    true
            );
            return;
        }
        LanternGuiController.openForPedestal(player, pos);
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

    public enum MountedLanternType implements StringRepresentable {
        NONE("none"),
        SOUL("soul"),
        BLAZE("blaze"),
        NIGHT_VISION("night_vision"),
        POTION("potion"),
        VERDANT("verdant"),
        OMNI("omni");

        private final String serialized;

        MountedLanternType(String serialized) {
            this.serialized = serialized;
        }

        @Override
        public String getSerializedName() {
            return serialized;
        }

        public static MountedLanternType fromStack(ItemStack stack) {
            if (stack.isEmpty() || !(stack.getItem() instanceof DomainLanternItem dl)) {
                return NONE;
            }
            return switch (dl.getBoundFuelId()) {
                case "soul" -> SOUL;
                case "blaze" -> BLAZE;
                case "night_vision" -> NIGHT_VISION;
                case "potion" -> POTION;
                case "verdant" -> VERDANT;
                case "omni" -> OMNI;
                default -> NONE;
            };
        }
    }
}
