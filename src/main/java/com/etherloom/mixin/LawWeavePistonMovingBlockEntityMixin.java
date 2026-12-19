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

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Carries woven Block Laws inside {@link PistonMovingBlockEntity} (including NBT save/load)
 * and re-attaches them onto the moved block as soon as piston movement completes.
 */
@Mixin(PistonMovingBlockEntity.class)
public abstract class LawWeavePistonMovingBlockEntityMixin extends BlockEntity implements PistonLawCarrier {

    @Unique
    private static final String ETHERLOOM$NBT_KEY = "EtherloomLawMask";

    @Unique
    private static final String ETHERLOOM$NBT_VEIL_KEY = "EtherloomVeilOwner";

    @Unique
    private int etherloom$lawMask;

    @Unique
    @Nullable
    private UUID etherloom$veilOwner;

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

    @Override
    @Nullable
    public UUID etherloom$getVeilOwner() {
        return this.etherloom$veilOwner;
    }

    @Override
    public void etherloom$setVeilOwner(@Nullable UUID veilOwner) {
        this.etherloom$veilOwner = veilOwner;
    }

    @Inject(method = "finalTick", at = @At("TAIL"))
    private void etherloom$applyLawOnFinalTick(CallbackInfo ci) {
        if (this.etherloom$lawMask == 0 || !this.isRemoved() || !(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        int mask = this.etherloom$lawMask;
        UUID veil = this.etherloom$veilOwner;
        this.etherloom$lawMask = 0;
        this.etherloom$veilOwner = null;
        if (!this.isSourcePiston) {
            if (!LawWeaveManager.attachLaw(serverLevel, this.worldPosition, mask, veil)) {
                LawWeaveManager.popDetachedResources(serverLevel, this.worldPosition, mask, veil);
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
        UUID veil = carrier.etherloom$getVeilOwner();
        carrier.etherloom$setLawMask(0);
        carrier.etherloom$setVeilOwner(null);
        if (!blockEntity.isSourcePiston()) {
            if (!LawWeaveManager.attachLaw(serverLevel, pos, mask, veil)) {
                LawWeaveManager.popDetachedResources(serverLevel, pos, mask, veil);
            }
        }
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void etherloom$saveLawMask(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (this.etherloom$lawMask != 0) {
            tag.putInt(ETHERLOOM$NBT_KEY, this.etherloom$lawMask);
            if (this.etherloom$veilOwner != null) {
                tag.putUUID(ETHERLOOM$NBT_VEIL_KEY, this.etherloom$veilOwner);
            }
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void etherloom$loadLawMask(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        this.etherloom$lawMask = tag.contains(ETHERLOOM$NBT_KEY) ? tag.getInt(ETHERLOOM$NBT_KEY) : 0;
        this.etherloom$veilOwner = tag.hasUUID(ETHERLOOM$NBT_VEIL_KEY) ? tag.getUUID(ETHERLOOM$NBT_VEIL_KEY) : null;
    }
}
