package com.etherloom.mixin.compat.create;

import com.etherloom.modules.weaving.compat.create.ContraptionWorldAccessor;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes {@link ContraptionWorld}'s owning {@link Contraption} so BlockState queries
 * (friction, lighting, blast/fire resistance, climbability) resolve contraption-local Block Laws.
 */
@Mixin(value = ContraptionWorld.class, remap = false)
public abstract class CreateContraptionWorldMixin implements ContraptionWorldAccessor {

    @Shadow
    @Final
    Contraption contraption;

    @Override
    public Contraption etherloom$getContraption() {
        return this.contraption;
    }
}
