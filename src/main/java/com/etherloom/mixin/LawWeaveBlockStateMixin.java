package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockStateExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Applies woven {@link LawTrait#GLOWING}, {@link LawTrait#SLIPPERY}, {@link LawTrait#BLASTPROOF},
 * {@link LawTrait#CLIMBABLE}, and {@link LawTrait#FIREPROOF} directly at the {@link BlockState}
 * extension layer so every vanilla and modded block inherits grafted physics without replacing itself.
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
        if (base < 0.989F) {
            if (LawWeaveManager.hasTrait(level, pos, LawTrait.SLIPPERY)) {
                return 0.989F;
            }
            if (entity != null && self.isAir() && CreateWeavingCompat.isLoaded()
                    && (CreateWeavingCompat.getUnderfootTraitMask(entity) & LawTrait.SLIPPERY.bitMask()) != 0) {
                return 0.989F;
            }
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

    @Override
    public boolean isLadder(LevelReader level, BlockPos pos, LivingEntity entity) {
        BlockState self = (BlockState) (Object) this;
        if (self.getBlock().isLadder(self, level, pos, entity)) {
            return true;
        }
        return LawWeaveManager.hasTrait(level, pos, LawTrait.CLIMBABLE);
    }

    @Override
    public boolean isFlammable(BlockGetter level, BlockPos pos, Direction face) {
        if (LawWeaveManager.hasTrait(level, pos, LawTrait.FIREPROOF)) {
            return false;
        }
        BlockState self = (BlockState) (Object) this;
        return self.getBlock().isFlammable(self, level, pos, face);
    }

    @Override
    public int getFlammability(BlockGetter level, BlockPos pos, Direction face) {
        if (LawWeaveManager.hasTrait(level, pos, LawTrait.FIREPROOF)) {
            return 0;
        }
        BlockState self = (BlockState) (Object) this;
        return self.getBlock().getFlammability(self, level, pos, face);
    }

    @Override
    public int getFireSpreadSpeed(BlockGetter level, BlockPos pos, Direction face) {
        if (LawWeaveManager.hasTrait(level, pos, LawTrait.FIREPROOF)) {
            return 0;
        }
        BlockState self = (BlockState) (Object) this;
        return self.getBlock().getFireSpreadSpeed(self, level, pos, face);
    }
}
