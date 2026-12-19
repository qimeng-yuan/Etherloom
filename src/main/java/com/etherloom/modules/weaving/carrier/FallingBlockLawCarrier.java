package com.etherloom.modules.weaving.carrier;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Duck interface mixed into {@code FallingBlockEntity} so woven Block Laws and
 * Weave Veil ownership follow gravity-affected blocks when they fall.
 */
public interface FallingBlockLawCarrier {

    int etherloom$getLawMask();

    void etherloom$setLawMask(int mask);

    @Nullable
    UUID etherloom$getVeilOwner();

    void etherloom$setVeilOwner(@Nullable UUID veilOwner);
}
