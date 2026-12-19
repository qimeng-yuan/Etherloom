package com.etherloom.modules.weaving.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

/**
 * Duck interface mixed into Create's {@code Contraption} to store, persist, sync, and query
 * woven Block Laws and optional Weave Veil ownership keyed by contraption-local {@link BlockPos}.
 */
public interface ContraptionLawCarrier {

    int etherloom$getLawMask(BlockPos localPos);

    void etherloom$setLawMask(BlockPos localPos, int mask);

    @Nullable
    UUID etherloom$getVeilOwner(BlockPos localPos);

    void etherloom$setVeilOwner(BlockPos localPos, @Nullable UUID veilOwner);

    Map<BlockPos, Integer> etherloom$getLawMasks();

    boolean etherloom$hasAnyLaws();

    boolean etherloom$hasAnyTrait(LawTrait trait);
}
