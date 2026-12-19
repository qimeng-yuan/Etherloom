package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.carrier.PistonLawCarrier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Captures woven Block Laws from all blocks pushed or pulled by vanilla pistons before
 * coordinates mutate, attaches each mask to its corresponding {@code PistonMovingBlockEntity},
 * and drops threads cleanly if a piston crushes a woven {@code PushReaction.DESTROY} block.
 */
@Mixin(PistonBaseBlock.class)
public abstract class LawWeavePistonBaseMixin {

    @Unique
    private static final ThreadLocal<Map<BlockPos, LawWeaveManager.DetachedLaw>> ETHERLOOM$PENDING_PUSH_LAWS = new ThreadLocal<>();

    @Redirect(
            method = "moveBlocks",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;getToPush()Ljava/util/List;"
            )
    )
    private List<BlockPos> etherloom$capturePushedLaws(
            PistonStructureResolver resolver,
            Level level,
            BlockPos pistonPos,
            Direction facing,
            boolean extending
    ) {
        List<BlockPos> toPush = resolver.getToPush();
        if (level instanceof ServerLevel serverLevel && !toPush.isEmpty()) {
            Direction moveDir = extending ? facing : facing.getOpposite();
            Map<BlockPos, LawWeaveManager.DetachedLaw> destLaws = null;
            for (BlockPos srcPos : toPush) {
                LawWeaveManager.DetachedLaw detached = LawWeaveManager.detachLaw(serverLevel, srcPos);
                if (!detached.isEmpty()) {
                    if (destLaws == null) {
                        destLaws = new HashMap<>();
                    }
                    destLaws.put(srcPos.relative(moveDir).immutable(), detached);
                }
            }
            if (destLaws != null) {
                ETHERLOOM$PENDING_PUSH_LAWS.set(destLaws);
            }
        }
        return toPush;
    }

    @Redirect(
            method = "moveBlocks",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;getToDestroy()Ljava/util/List;"
            )
    )
    private List<BlockPos> etherloom$dropCrushedLaws(
            PistonStructureResolver resolver,
            Level level,
            BlockPos pistonPos,
            Direction facing,
            boolean extending
    ) {
        List<BlockPos> toDestroy = resolver.getToDestroy();
        if (level instanceof ServerLevel serverLevel && !toDestroy.isEmpty()) {
            for (BlockPos crushPos : toDestroy) {
                LawWeaveManager.DetachedLaw detached = LawWeaveManager.detachLaw(serverLevel, crushPos);
                if (!detached.isEmpty()) {
                    LawWeaveManager.popDetachedResources(serverLevel, crushPos, detached.mask(), detached.veilOwner());
                }
            }
        }
        return toDestroy;
    }

    @Redirect(
            method = "moveBlocks",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/piston/MovingPistonBlock;newMovingBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;ZZ)Lnet/minecraft/world/level/block/entity/BlockEntity;"
            )
    )
    private BlockEntity etherloom$attachLawToMovingPiston(
            BlockPos destPos,
            BlockState movingPistonState,
            BlockState movedState,
            Direction facing,
            boolean extending,
            boolean isSourcePiston
    ) {
        BlockEntity be = MovingPistonBlock.newMovingBlockEntity(
                destPos, movingPistonState, movedState, facing, extending, isSourcePiston
        );
        if (!isSourcePiston && be instanceof PistonLawCarrier carrier) {
            Map<BlockPos, LawWeaveManager.DetachedLaw> pending = ETHERLOOM$PENDING_PUSH_LAWS.get();
            if (pending != null) {
                LawWeaveManager.DetachedLaw detached = pending.remove(destPos);
                if (detached != null && !detached.isEmpty()) {
                    carrier.etherloom$setLawMask(detached.mask());
                    carrier.etherloom$setVeilOwner(detached.veilOwner());
                }
            }
        }
        return be;
    }

    @Inject(method = "moveBlocks", at = @At("RETURN"))
    private void etherloom$clearPendingPushMasks(
            Level level,
            BlockPos pistonPos,
            Direction facing,
            boolean extending,
            CallbackInfoReturnable<Boolean> cir
    ) {
        Map<BlockPos, LawWeaveManager.DetachedLaw> leftover = ETHERLOOM$PENDING_PUSH_LAWS.get();
        ETHERLOOM$PENDING_PUSH_LAWS.remove();
        if (leftover != null && !leftover.isEmpty() && level instanceof ServerLevel serverLevel) {
            for (Map.Entry<BlockPos, LawWeaveManager.DetachedLaw> entry : leftover.entrySet()) {
                LawWeaveManager.DetachedLaw d = entry.getValue();
                LawWeaveManager.popDetachedResources(serverLevel, entry.getKey(), d.mask(), d.veilOwner());
            }
        }
    }
}
