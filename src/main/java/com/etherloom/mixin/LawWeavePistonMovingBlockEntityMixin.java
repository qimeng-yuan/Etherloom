package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.carrier.PistonLawCarrier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carries woven Block Laws inside {@link PistonMovingBlockEntity} (including NBT save/load)
 * and re-attaches them onto the moved block as soon as piston movement completes.
 */
@Mixin(PistonMovingBlockEntity.class)
public abstract class LawWeavePistonMovingBlockEntityMixin extends BlockEntity implements PistonLawCarrier {

    @Unique
    private static final String ETHERLOOM$NBT_KEY = "EtherloomLawMask";

    @Unique
    private int etherloom$lawMask;

    @Shadow
    private boolean isSourcePiston;

    protected LawWeavePistonMovingBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public int etherloom$getLawMask() {
        return this.etherloom$lawMask;
    }

    @Override
    public void etherloom$setLawMask(int mask) {
        this.etherloom$lawMask = mask;
    }

    @Inject(method = "finalTick", at = @At("TAIL"))
    private void etherloom$applyLawOnFinalTick(CallbackInfo ci) {
        if (this.etherloom$lawMask == 0 || !this.isRemoved() || !(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        int mask = this.etherloom$lawMask;
        this.etherloom$lawMask = 0;
        if (!this.isSourcePiston) {
            if (!LawWeaveManager.attachMask(serverLevel, this.worldPosition, mask)) {
                LawWeaveManager.popTraitThreads(serverLevel, this.worldPosition, mask);
            }
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private static void etherloom$applyLawOnTickComplete(
            Level level,
            BlockPos pos,
            BlockState state,
            PistonMovingBlockEntity blockEntity,
            CallbackInfo ci
    ) {
        if (!blockEntity.isRemoved() || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(blockEntity instanceof PistonLawCarrier carrier)) {
            return;
        }
        int mask = carrier.etherloom$getLawMask();
        if (mask == 0) {
            return;
        }
        carrier.etherloom$setLawMask(0);
        if (!blockEntity.isSourcePiston()) {
            if (!LawWeaveManager.attachMask(serverLevel, pos, mask)) {
                LawWeaveManager.popTraitThreads(serverLevel, pos, mask);
            }
        }
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void etherloom$saveLawMask(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (this.etherloom$lawMask != 0) {
            tag.putInt(ETHERLOOM$NBT_KEY, this.etherloom$lawMask);
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void etherloom$loadLawMask(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        this.etherloom$lawMask = tag.contains(ETHERLOOM$NBT_KEY) ? tag.getInt(ETHERLOOM$NBT_KEY) : 0;
    }
}
