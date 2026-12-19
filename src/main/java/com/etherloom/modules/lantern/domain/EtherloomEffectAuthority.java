package com.etherloom.modules.lantern.domain;

import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.fuel.PotionDomainHelper;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.jetbrains.annotations.Nullable;

public final class EtherloomEffectAuthority {

    private static final ThreadLocal<ApplyContext> ACTIVE_APPLY = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> INTERNAL_REMOVE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private EtherloomEffectAuthority() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        gameEventBus.addListener(EventPriority.LOW, false, MobEffectEvent.Applicable.class, event -> {
            ApplyContext ctx = ACTIVE_APPLY.get();
            if (ctx != null && ctx.target == event.getEntity() && ctx.effect == event.getEffectInstance()) {
                ctx.applicableEventFired = true;
                event.setResult(Event.Result.ALLOW);
                return;
            }

            if (event.getEffectInstance().getEffect() == MobEffects.MOVEMENT_SLOWDOWN
                    && SoulDomainFuel.hasActiveAntiSlowness(event.getEntity())) {
                event.setResult(Event.Result.DENY);
            }
        });

        gameEventBus.addListener(EventPriority.HIGH, false, MobEffectEvent.Remove.class, event -> {
            if (Boolean.TRUE.equals(INTERNAL_REMOVE.get())) {
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            MobEffectInstance active = event.getEffectInstance();
            if (active != null && active.isAmbient() && isActivelyMaintainedByLantern(player, event.getEffect())) {
                event.setCanceled(true);
            }
        });
    }

    public static boolean applyEffect(LivingEntity target, MobEffectInstance effect, @Nullable Entity source) {
        if (target == null || effect == null || !target.isAlive()) {
            return false;
        }
        ApplyContext prev = ACTIVE_APPLY.get();
        ApplyContext ctx = new ApplyContext(target, effect);
        ACTIVE_APPLY.set(ctx);
        try {
            boolean applied = target.addEffect(effect, source);
            if (!applied && !ctx.applicableEventFired && shouldForceUpgrade(target, effect)) {
                target.forceAddEffect(effect, source);
                return target.hasEffect(effect.getEffect());
            }
            return applied;
        } finally {
            if (prev == null) {
                ACTIVE_APPLY.remove();
            } else {
                ACTIVE_APPLY.set(prev);
            }
        }
    }

    public static boolean removeEffectInternally(LivingEntity target, MobEffect effect) {
        if (target == null || effect == null) {
            return false;
        }
        Boolean prev = INTERNAL_REMOVE.get();
        INTERNAL_REMOVE.set(Boolean.TRUE);
        try {
            return target.removeEffect(effect);
        } finally {
            INTERNAL_REMOVE.set(prev);
        }
    }

    private static boolean shouldForceUpgrade(LivingEntity target, MobEffectInstance incoming) {
        MobEffectInstance cur = target.getEffect(incoming.getEffect());
        if (cur == null) {
            return true;
        }
        if (cur.getAmplifier() < incoming.getAmplifier()) {
            return true;
        }
        if (cur.getAmplifier() > incoming.getAmplifier()) {
            return false;
        }
        if (cur.getDuration() == MobEffectInstance.INFINITE_DURATION) {
            return false;
        }
        return incoming.getDuration() == MobEffectInstance.INFINITE_DURATION
                || cur.getDuration() < incoming.getDuration();
    }

    private static boolean isActivelyMaintainedByLantern(ServerPlayer player, MobEffect effect) {
        if (effect == null) {
            return false;
        }
        for (ItemStack equipped : LanternDomainTicker.findAllEquippedLanterns(player)) {
            if (!(equipped.getItem() instanceof DomainLanternItem dl) || !DomainLanternItem.isActiveLantern(equipped)) {
                continue;
            }
            if (effect == MobEffects.NIGHT_VISION) {
                if ("night_vision".equals(dl.getBoundFuelId())) {
                    return true;
                }
                if (dl.isOmniLantern()
                        && DomainLanternItem.getFuelData(equipped).activeEffects().contains("night_vision")
                        && DomainLanternItem.isOmniEffectEnabled(equipped, "night_vision")) {
                    return true;
                }
            }
            if (dl.hasPotionModule(equipped)) {
                LanternPotionComponent pc = DomainLanternItem.getPotionData(equipped);
                if (pc.playerModuleEnabled()) {
                    for (LanternPotionComponent.StoredPotionEntry entry : pc.playerPotions()) {
                        if (!entry.enabled() || entry.stack().isEmpty()) {
                            continue;
                        }
                        for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                            if (effect == inst.getEffect()) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static final class ApplyContext {
        final LivingEntity target;
        final MobEffectInstance effect;
        boolean applicableEventFired = false;

        ApplyContext(LivingEntity target, MobEffectInstance effect) {
            this.target = target;
            this.effect = effect;
        }
    }
}
