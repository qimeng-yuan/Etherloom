package com.etherloom.mixin.compat.create;

import com.etherloom.modules.weaving.compat.create.VirtualWorldContraptionHolder;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import javax.annotation.Nullable;

/**
 * Links Create's {@link VirtualRenderWorld} back to its owning {@link Contraption}
 * so client light calculations resolve contraption-local woven {@code GLOWING} traits.
 */
@Mixin(value = VirtualRenderWorld.class, remap = false)
public abstract class CreateVirtualRenderWorldMixin implements VirtualWorldContraptionHolder {

    @Unique
    @Nullable
    private Contraption etherloom$contraption;

    @Override
    @Nullable
    public Contraption etherloom$getContraption() {
        return this.etherloom$contraption;
    }

    @Override
    public void etherloom$setContraption(@Nullable Contraption contraption) {
        this.etherloom$contraption = contraption;
    }
}
