package com.etherloom.modules.weaving.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import net.minecraft.core.BlockPos;

import java.util.Map;

/**
 * Duck interface mixed into Create's {@code Contraption} to store, persist, sync, and query
 * woven Block Laws keyed by contraption-local {@link BlockPos}.
 */
public interface ContraptionLawCarrier {

    int etherloom$getLawMask(BlockPos localPos);

    void etherloom$setLawMask(BlockPos localPos, int mask);

    Map<BlockPos, Integer> etherloom$getLawMasks();

    boolean etherloom$hasAnyLaws();

    boolean etherloom$hasAnyTrait(LawTrait trait);
}
