package com.etherloom.mixin;

import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Grants complete immunity to the Slowness status effect while the bearer
 * has an active Soul or Omni Domain Lantern equipped.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySlownessMixin {

    @Inject(method = "canHaveStatusEffect", at = @At("HEAD"), cancellable = true)
    private void etherloom$preventSlownessEffect(StatusEffectInstance effect, CallbackInfoReturnable<Boolean> cir) {
        if (effect != null && effect.getEffectType().equals(StatusEffects.SLOWNESS)) {
            LivingEntity living = (LivingEntity) (Object) this;
            if (SoulDomainFuel.hasActiveAntiSlowness(living)) {
                cir.setReturnValue(false);
            }
        }
    }
}
