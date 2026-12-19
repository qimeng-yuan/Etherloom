package com.etherloom.modules.weaving.carrier;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Duck interface mixed into {@code PistonMovingBlockEntity} so woven Block Laws and
 * Weave Veil ownership travel with blocks pushed or pulled by vanilla pistons.
 */
public interface PistonLawCarrier {

    int etherloom$getLawMask();

    void etherloom$setLawMask(int mask);

    @Nullable
    UUID etherloom$getVeilOwner();

    void etherloom$setVeilOwner(@Nullable UUID veilOwner);
}
