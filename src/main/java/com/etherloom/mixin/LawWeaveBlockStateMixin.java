package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockStateExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Applies woven {@link LawTrait#GLOWING}, {@link LawTrait#SLIPPERY}, and {@link LawTrait#BLASTPROOF}
 * directly at the {@link BlockState} extension layer so every vanilla and modded block
 * inherits grafted physics seamlessly without replacing the block itself.
 */
@Mixin(BlockState.class)
public abstract class LawWeaveBlockStateMixin implements IBlockStateExtension {

    @Override
    public int getLightEmission(BlockGetter level, BlockPos pos) {
        BlockState self = (BlockState) (Object) this;
        int base = self.getBlock().getLightEmission(self, level, pos);
        if (base < 15 && LawWeaveManager.hasTrait(level, pos, LawTrait.GLOWING)) {
            return 15;
        }
        return base;
    }

    @Override
    public float getFriction(LevelReader level, BlockPos pos, @Nullable Entity entity) {
        BlockState self = (BlockState) (Object) this;
        float base = self.getBlock().getFriction(self, level, pos, entity);
        if (base < 0.989F && LawWeaveManager.hasTrait(level, pos, LawTrait.SLIPPERY)) {
            return 0.989F;
        }
        return base;
    }

    @Override
    public float getExplosionResistance(BlockGetter level, BlockPos pos, Explosion explosion) {
        BlockState self = (BlockState) (Object) this;
        float base = self.getBlock().getExplosionResistance(self, level, pos, explosion);
        if (base < 1200.0F && LawWeaveManager.hasTrait(level, pos, LawTrait.BLASTPROOF)) {
            return 1200.0F;
        }
        return base;
    }
}
