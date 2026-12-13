package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Grants sneaking players ghost-phase passage through any block woven with {@link LawTrait#PHANTOM},
 * while keeping the block 100% solid to standing players, hostile mobs, and projectiles.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class LawWeaveBlockBehaviourMixin {

    @Inject(
            method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void etherloom$phantomSneakCollision(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (context instanceof EntityCollisionContext entityCtx
                && entityCtx.getEntity() instanceof Player player
                && player.isShiftKeyDown()) {
            if (LawWeaveManager.hasTrait(level, pos, LawTrait.PHANTOM)) {
                cir.setReturnValue(Shapes.empty());
            }
        }
    }
}
