package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.carrier.FallingBlockLawCarrier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Transfers woven Block Laws onto {@link FallingBlockEntity} when a gravity block starts falling,
 * re-attaches them at the landing coordinate (even if Concrete Powder hydrates), or refunds threads
 * if the falling block shatters without placing.
 */
@Mixin(FallingBlockEntity.class)
public abstract class LawWeaveFallingBlockEntityMixin extends Entity implements FallingBlockLawCarrier {

    @Unique
    private static final String ETHERLOOM$NBT_KEY = "EtherloomLawMask";

    @Unique
    private static final String ETHERLOOM$NBT_VEIL_KEY = "EtherloomVeilOwner";

    @Unique
    private static final ThreadLocal<LawWeaveManager.DetachedLaw> ETHERLOOM$CAPTURED_FALL_LAW = new ThreadLocal<>();

    @Unique
    private int etherloom$lawMask;

    @Unique
    @Nullable
    private UUID etherloom$veilOwner;

    @Shadow
    public boolean dropItem;

    @Shadow
    private boolean cancelDrop;

    protected LawWeaveFallingBlockEntityMixin(EntityType<?> type, Level level) {
        super(type, level);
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

    @Inject(method = "fall", at = @At("HEAD"))
    private static void etherloom$detachBeforeFall(
            Level level,
            BlockPos pos,
            BlockState state,
            CallbackInfoReturnable<FallingBlockEntity> cir
    ) {
        if (level instanceof ServerLevel serverLevel) {
            LawWeaveManager.DetachedLaw detached = LawWeaveManager.detachLaw(serverLevel, pos);
            if (!detached.isEmpty()) {
                ETHERLOOM$CAPTURED_FALL_LAW.set(detached);
            }
        }
    }

    @Inject(method = "fall", at = @At("RETURN"))
    private static void etherloom$attachToFallingEntity(
            Level level,
            BlockPos pos,
            BlockState state,
            CallbackInfoReturnable<FallingBlockEntity> cir
    ) {
        LawWeaveManager.DetachedLaw detached = ETHERLOOM$CAPTURED_FALL_LAW.get();
        ETHERLOOM$CAPTURED_FALL_LAW.remove();
        if (detached != null && !detached.isEmpty() && cir.getReturnValue() instanceof FallingBlockLawCarrier carrier) {
            carrier.etherloom$setLawMask(detached.mask());
            carrier.etherloom$setVeilOwner(detached.veilOwner());
        }
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private boolean etherloom$attachLawOnLand(Level level, BlockPos pos, BlockState state, int flags) {
        boolean placed = level.setBlock(pos, state, flags);
        if (placed && this.etherloom$lawMask != 0 && level instanceof ServerLevel serverLevel) {
            int mask = this.etherloom$lawMask;
            UUID veil = this.etherloom$veilOwner;
            this.etherloom$lawMask = 0;
            this.etherloom$veilOwner = null;
            if (!LawWeaveManager.attachLaw(serverLevel, pos, mask, veil) && this.dropItem && !this.cancelDrop) {
                LawWeaveManager.popDetachedResources(serverLevel, pos, mask, veil);
            }
        }
        return placed;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void etherloom$refundLawIfShattered(CallbackInfo ci) {
        if (this.etherloom$lawMask != 0 && this.isRemoved() && this.level() instanceof ServerLevel serverLevel) {
            int mask = this.etherloom$lawMask;
            UUID veil = this.etherloom$veilOwner;
            this.etherloom$lawMask = 0;
            this.etherloom$veilOwner = null;
            if (this.dropItem && !this.cancelDrop) {
                LawWeaveManager.popDetachedResources(serverLevel, this.blockPosition(), mask, veil);
            }
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void etherloom$saveFallingLawMask(CompoundTag tag, CallbackInfo ci) {
        if (this.etherloom$lawMask != 0) {
            tag.putInt(ETHERLOOM$NBT_KEY, this.etherloom$lawMask);
            if (this.etherloom$veilOwner != null) {
                tag.putUUID(ETHERLOOM$NBT_VEIL_KEY, this.etherloom$veilOwner);
            }
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void etherloom$loadFallingLawMask(CompoundTag tag, CallbackInfo ci) {
        this.etherloom$lawMask = tag.contains(ETHERLOOM$NBT_KEY) ? tag.getInt(ETHERLOOM$NBT_KEY) : 0;
        this.etherloom$veilOwner = tag.hasUUID(ETHERLOOM$NBT_VEIL_KEY) ? tag.getUUID(ETHERLOOM$NBT_VEIL_KEY) : null;
    }
}
