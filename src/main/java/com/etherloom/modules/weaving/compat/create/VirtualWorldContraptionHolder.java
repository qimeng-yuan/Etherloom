package com.etherloom.modules.weaving.compat.create;

import com.simibubi.create.content.contraptions.Contraption;

import javax.annotation.Nullable;

/**
 * Duck interface mixed into Create's {@code VirtualRenderWorld} so woven {@code GLOWING} blocks
 * emit full level-15 light inside rendered contraption meshes without leaking real-world caches.
 */
public interface VirtualWorldContraptionHolder {

    @Nullable
    Contraption etherloom$getContraption();

    void etherloom$setContraption(@Nullable Contraption contraption);
}
