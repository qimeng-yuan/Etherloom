package com.etherloom.modules.weaving.compat.create;

import com.simibubi.create.content.contraptions.Contraption;

/**
 * Duck accessor mixed into Create's {@code ContraptionWorld} to expose its owning {@link Contraption}.
 */
public interface ContraptionWorldAccessor {

    Contraption etherloom$getContraption();
}
