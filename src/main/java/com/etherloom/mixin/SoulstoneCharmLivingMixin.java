package com.etherloom.mixin;

import com.etherloom.modules.general.SoulstoneCharmHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * High-priority ({@code priority = 500}) death-interception mixin for {@code SoulstoneCharmItem}:
 * <ul>
 *   <li>Intercepts {@link LivingEntity#kill} at {@code HEAD} to block {@code /kill} commands when armed.</li>
 *   <li>Intercepts {@link LivingEntity#checkTotemDeathProtection} at {@code HEAD} before vanilla Totems
 *       and standard-priority mixins so an armed Soulstone Charm always takes precedence.</li>
 *   <li>Intercepts direct {@link LivingEntity#die} calls from mods that bypass {@code hurt()}.</li>
 *   <li>Intercepts direct {@link LivingEntity#setHealth} zeroing calls executed outside {@code hurt()}.</li>
 * </ul>
 */
@Mixin(value = LivingEntity.class, priority = 500)
public abstract class SoulstoneCharmLivingMixin {

    @Inject(method = "kill", at = @At("HEAD"), cancellable = true)
    private void etherloom$interceptKillCommand(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            if (SoulstoneCharmHandler.tryTriggerRescue(player, player.damageSources().genericKill())) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"))
    private void etherloom$enterHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player) {
            SoulstoneCharmHandler.pushHurtSource(player, source);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void etherloom$exitHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player) {
            SoulstoneCharmHandler.popHurtSource(player);
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void etherloom$prioritizeSoulstoneCharmTotem(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player) {
            if (SoulstoneCharmHandler.tryTriggerRescue(player, source)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void etherloom$interceptDirectDie(DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            if (SoulstoneCharmHandler.tryTriggerRescue(player, source)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void etherloom$interceptDirectZeroHealth(float health, CallbackInfo ci) {
        if (health <= 0.0f && (Object) this instanceof ServerPlayer player) {
            if (SoulstoneCharmHandler.tryInterceptDirectZeroHealth(player)) {
                ci.cancel();
            }
        }
    }
}
