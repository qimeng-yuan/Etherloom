package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawWeaveManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ensures woven Block Laws never linger on empty coordinates or transfer onto unrelated blocks
 * when a woven block is broken or replaced outside player BreakEvent (e.g., Create drills, fire,
 * fluids, Wither, or commands), while preserving laws across same-block property updates.
 */
@Mixin(LevelChunk.class)
public abstract class LawWeaveLevelChunkMixin {

    @Shadow
    @Final
    Level level;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void etherloom$guardOrphanLawOnBlockChange(
            BlockPos pos,
            BlockState newState,
            boolean isMoving,
            CallbackInfoReturnable<BlockState> cir
    ) {
        BlockState oldState = cir.getReturnValue();
        if (oldState != null && this.level instanceof ServerLevel serverLevel) {
            LawWeaveManager.onBlockStateReplaced(serverLevel, pos, oldState, newState, isMoving);
        }
    }
}
