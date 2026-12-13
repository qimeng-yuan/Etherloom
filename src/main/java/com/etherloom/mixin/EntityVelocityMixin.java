package com.etherloom.mixin;

import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates block-induced horizontal slowdown (such as Soul Sand and Honey Blocks)
 * on both client and server while the bearer has an active Soul or Omni Domain Lantern.
 * Priority 1200 runs after default (1000) mixins without preempting extreme-priority framework mixins.
 */
@Mixin(value = Entity.class, priority = 1200)
public abstract class EntityVelocityMixin {

    @Inject(method = "getBlockSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void etherloom$preventBlockSlowdown(CallbackInfoReturnable<Float> cir) {
        if (cir.getReturnValueF() < 1.0F && (Object) this instanceof LivingEntity living) {
            if (SoulDomainFuel.hasActiveAntiSlowness(living)) {
                cir.setReturnValue(1.0F);
            }
        }
    }
}
