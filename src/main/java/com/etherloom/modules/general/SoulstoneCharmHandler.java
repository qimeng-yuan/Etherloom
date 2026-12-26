package com.etherloom.modules.general;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.domain.EtherloomEffectAuthority;
import com.etherloom.modules.lantern.network.SoulstoneCharmActivatePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Elevated-priority rescue and tiered kill-charging handler for {@link SoulstoneCharmItem}.
 * <p>
 * Multi-layered rescue precedence:
 * <ol>
 *   <li>{@code SoulstoneCharmLivingMixin} ({@code priority = 500}) at {@code checkTotemDeathProtection} HEAD
 *       (executes ahead of vanilla Totems and standard-priority mixins)</li>
 *   <li>{@code SoulstoneCharmLivingMixin} at {@code die} HEAD and direct non-{@code hurt()} {@code setHealth(0)}</li>
 *   <li>{@link LivingDeathEvent} at {@link EventPriority#HIGHEST} as event-bus fallback</li>
 *   <li>{@link LivingIncomingDamageEvent} at {@link EventPriority#HIGHEST} enforcing a 2-second post-rescue
 *       grace immunity shield against i-frame-bypassing follow-up hits</li>
 * </ol>
 * Intercepts {@code /kill} ({@link DamageTypes#GENERIC_KILL}) as well as modded
 * {@code BYPASSES_INVULNERABILITY} and true-damage attacks whenever the charm is armed (&ge; 50 charge).
 */
public final class SoulstoneCharmHandler {

    private static final double SHOCKWAVE_RADIUS = 6.5;
    private static final long GRACE_SHIELD_TICKS = 40L; // 2.0 seconds post-rescue damage immunity

    private static final Map<UUID, Long> GRACE_UNTIL_TICK = new ConcurrentHashMap<>();
    private static final Set<UUID> RESCUE_IN_PROGRESS = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Deque<HurtFrame>> HURT_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private SoulstoneCharmHandler() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        // HIGHEST priority death fallback if anything triggers LivingDeathEvent directly
        gameEventBus.addListener(EventPriority.HIGHEST, LivingDeathEvent.class, SoulstoneCharmHandler::onLivingDeathFallback);
        // HIGHEST priority post-rescue grace shield (blocks multi-hit / true-damage follow-ups for 2s)
        gameEventBus.addListener(EventPriority.HIGHEST, LivingIncomingDamageEvent.class, SoulstoneCharmHandler::onIncomingDamageGraceShield);
        // Normal priority kill charging (only charges when the victim's death was NOT canceled)
        gameEventBus.addListener(EventPriority.NORMAL, LivingDeathEvent.class, SoulstoneCharmHandler::onHostileKilledCharge);

        gameEventBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            UUID id = event.getEntity().getUUID();
            GRACE_UNTIL_TICK.remove(id);
            RESCUE_IN_PROGRESS.remove(id);
        });
        gameEventBus.addListener(ServerStoppingEvent.class, event -> {
            GRACE_UNTIL_TICK.clear();
            RESCUE_IN_PROGRESS.clear();
        });
    }

    public static void pushHurtSource(ServerPlayer player, DamageSource source) {
        HURT_STACK.get().push(new HurtFrame(player.getUUID(), source));
    }

    public static void popHurtSource(ServerPlayer player) {
        Deque<HurtFrame> stack = HURT_STACK.get();
        if (!stack.isEmpty() && stack.peek().playerId.equals(player.getUUID())) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            HURT_STACK.remove();
        }
    }

    @Nullable
    private static DamageSource currentHurtSourceFor(ServerPlayer player) {
        for (HurtFrame frame : HURT_STACK.get()) {
            if (frame.playerId.equals(player.getUUID())) {
                return frame.source;
            }
        }
        return null;
    }

    /**
     * Intercepts direct {@code player.setHealth(0)} calls executed outside {@code LivingEntity#hurt}
     * (e.g. modded instant-kill weapons or curses that zero health directly).
     */
    public static boolean tryInterceptDirectZeroHealth(ServerPlayer player) {
        if (player.level().isClientSide() || !player.isAlive() || player.isDeadOrDying() || player.tickCount < 5) {
            return false;
        }
        if (RESCUE_IN_PROGRESS.contains(player.getUUID())) {
            return false;
        }
        // If we are inside LivingEntity#hurt(), let checkTotemDeathProtection handle it with the real DamageSource
        if (currentHurtSourceFor(player) != null) {
            return false;
        }
        if (isUnderGraceShield(player)) {
            return true;
        }
        return tryTriggerRescue(player, null);
    }

    private static void onIncomingDamageGraceShield(LivingIncomingDamageEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isUnderGraceShield(player)) {
            event.setCanceled(true);
        }
    }

    private static void onLivingDeathFallback(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (tryTriggerRescue(player, event.getSource())) {
            event.setCanceled(true);
        }
    }

    private static boolean isUnderGraceShield(ServerPlayer player) {
        Long until = GRACE_UNTIL_TICK.get(player.getUUID());
        if (until == null) {
            return false;
        }
        long now = player.serverLevel().getGameTime();
        if (now <= until && until - now <= GRACE_SHIELD_TICKS * 2L) {
            return true;
        }
        GRACE_UNTIL_TICK.remove(player.getUUID(), until);
        return false;
    }

    /**
     * Core high-priority rescue entry point shared by mixin hooks and {@link LivingDeathEvent}.
     * Picks the armed equipped Soulstone Charm with the highest stored charge (&ge; 50), consumes all
     * stored charge, restores tier-scaled max HP (20% / 30% / 40% / 50% / 60% / 70%), cleanses harmful
     * effects, grants tiered survival buffs + 2s grace shield, and blasts nearby hostiles back.
     */
    public static boolean tryTriggerRescue(ServerPlayer player, @Nullable DamageSource source) {
        if (player.level().isClientSide() || player.isSpectator()) {
            return false;
        }
        // Avoid trapping players in an infinite rescue loop deep in the Void abyss
        if (source != null && source.is(DamageTypes.FELL_OUT_OF_WORLD)
                && player.getY() < player.serverLevel().getMinBuildHeight() - 32.0) {
            return false;
        }

        UUID playerId = player.getUUID();
        if (!RESCUE_IN_PROGRESS.add(playerId)) {
            return false;
        }
        try {
            if (isUnderGraceShield(player)) {
                if (player.getHealth() <= 0.0f) {
                    player.setHealth(Math.max(2.0f, player.getMaxHealth() * 0.2f));
                }
                return true;
            }

            List<EquippedSlot> charmSlots = AccessoryCompat.findAllEquippedSlots(
                    player,
                    stack -> stack.getItem() instanceof SoulstoneCharmItem
            );
            if (charmSlots.isEmpty()) {
                return false;
            }

            // Pick the armed charm with the highest stored charge (>= 50)
            EquippedSlot bestSlot = null;
            ItemStack bestStack = ItemStack.EMPTY;
            int bestCharge = -1;
            for (EquippedSlot slot : charmSlots) {
                ItemStack s = slot.get();
                if (!s.isEmpty()) {
                    int c = SoulstoneCharmItem.getCharge(s);
                    if (c >= SoulstoneCharmItem.MIN_TRIGGER_CHARGE && c > bestCharge) {
                        bestCharge = c;
                        bestSlot = slot;
                        bestStack = s;
                    }
                }
            }
            if (bestSlot == null) {
                return false;
            }

            int tierIdx = SoulstoneCharmItem.resolveTierIndex(bestCharge);
            int healPercent = SoulstoneCharmItem.TIER_HEAL_PERCENTS[tierIdx];

            // Consume all charge while keeping the charm intact and reusable
            ItemStack animationDisplay = bestStack.copy();
            SoulstoneCharmItem.setCharge(bestStack, 0);
            bestSlot.set(bestStack);

            ServerLevel level = player.serverLevel();
            GRACE_UNTIL_TICK.put(playerId, level.getGameTime() + GRACE_SHIELD_TICKS);

            // Tier-scaled health restoration: 20% / 30% / 40% / 50% / 60% / 70% of max HP
            float restoredHealth = Math.min(
                    player.getMaxHealth(),
                    Math.max(1.0f, player.getMaxHealth() * (healPercent / 100.0f))
            );
            player.setHealth(restoredHealth);
            player.clearFire();
            player.resetFallDistance();
            player.setAirSupply(player.getMaxAirSupply());
            player.invulnerableTime = (int) GRACE_SHIELD_TICKS;

            // If rescued from Void edge, give an immediate upward impulse + brief Slow Falling to escape
            if (source != null && source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
                player.setDeltaMovement(player.getDeltaMovement().x, 1.35, player.getDeltaMovement().z);
                player.hurtMarked = true;
                EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.SLOW_FALLING, 120, 0), player);
            }

            // Cleanse ONLY harmful effects, preserving beneficial buffs
            List<Holder<MobEffect>> toRemove = new ArrayList<>();
            for (MobEffectInstance inst : player.getActiveEffects()) {
                if (!inst.getEffect().value().isBeneficial()) {
                    toRemove.add(inst.getEffect());
                }
            }
            for (Holder<MobEffect> harmful : toRemove) {
                EtherloomEffectAuthority.removeEffectInternally(player, harmful);
            }

            // Tier-scaled Enhanced Undying buffs via Etherloom authority
            applyTieredBuffs(player, tierIdx);

            // Soul shockwave: knock nearby hostile mobs back & inflict Slowness IV + Weakness II
            AABB waveBox = player.getBoundingBox().inflate(SHOCKWAVE_RADIUS);
            Vec3 center = player.position();
            List<LivingEntity> nearbyHostiles = level.getEntitiesOfClass(
                    LivingEntity.class,
                    waveBox,
                    e -> e != player && e.isAlive() && isHostileEntity(player, e)
            );
            for (LivingEntity hostile : nearbyHostiles) {
                Vec3 away = hostile.position().subtract(center);
                double horizLen = Math.hypot(away.x, away.z);
                double pushX = horizLen > 1.0e-4 ? (away.x / horizLen) * 1.2 : 0.0;
                double pushZ = horizLen > 1.0e-4 ? (away.z / horizLen) * 1.2 : 0.0;
                hostile.push(pushX, 0.44, pushZ);
                hostile.hurtMarked = true;

                EtherloomEffectAuthority.applyEffect(hostile, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 3), player);
                EtherloomEffectAuthority.applyEffect(hostile, new MobEffectInstance(MobEffects.WEAKNESS, 120, 1), player);
                level.sendParticles(
                        ParticleTypes.SOUL_FIRE_FLAME,
                        hostile.getX(), hostile.getY() + hostile.getBbHeight() * 0.6, hostile.getZ(),
                        6, 0.35, 0.35, 0.35, 0.04
                );
            }

            // Custom client totem activation pop-up + spectral audio/particle fanfare
            PacketDistributor.sendToPlayer(player, new SoulstoneCharmActivatePayload(animationDisplay));

            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 0.88f);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.15f, 0.95f);

            level.sendParticles(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    36, 0.6, 0.8, 0.6, 0.35
            );
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    30, 0.85, 0.5, 0.85, 0.08
            );
            level.sendParticles(
                    ParticleTypes.SOUL,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    18, 0.75, 0.6, 0.75, 0.06
            );

            player.displayClientMessage(
                    Component.translatable("message.etherloom.soulstone_charm.triggered_tier", bestCharge, healPercent)
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
            EtherloomTriggers.award(player, EtherloomTriggers.SOULSTONE_CHARM_SAVE);
            return true;
        } finally {
            RESCUE_IN_PROGRESS.remove(playerId);
        }
    }

    private static void applyTieredBuffs(ServerPlayer player, int tierIdx) {
        int regenTicks;
        int regenAmp;
        int absTicks;
        int absAmp;
        int resTicks;
        int resAmp;
        int fireTicks;

        switch (tierIdx) {
            case 0 -> { // 50 -> 20%
                regenTicks = 240; regenAmp = 1; // Regen II 12s
                absTicks = 160; absAmp = 1;     // Absorption II 8s
                resTicks = 80; resAmp = 0;      // Resistance I 4s
                fireTicks = 400;                // Fire Res 20s
            }
            case 1 -> { // 75 -> 30%
                regenTicks = 300; regenAmp = 1; // Regen II 15s
                absTicks = 200; absAmp = 1;     // Absorption II 10s
                resTicks = 100; resAmp = 0;     // Resistance I 5s
                fireTicks = 600;                // Fire Res 30s
            }
            case 2 -> { // 100 -> 40%
                regenTicks = 360; regenAmp = 1; // Regen II 18s
                absTicks = 220; absAmp = 2;     // Absorption III 11s
                resTicks = 120; resAmp = 0;     // Resistance I 6s
                fireTicks = 700;                // Fire Res 35s
            }
            case 3 -> { // 150 -> 50%
                regenTicks = 440; regenAmp = 2; // Regen III 22s
                absTicks = 240; absAmp = 2;     // Absorption III 12s
                resTicks = 120; resAmp = 1;     // Resistance II 6s
                fireTicks = 900;                // Fire Res 45s
            }
            case 4 -> { // 200 -> 60%
                regenTicks = 520; regenAmp = 2; // Regen III 26s
                absTicks = 280; absAmp = 3;     // Absorption IV 14s
                resTicks = 140; resAmp = 1;     // Resistance II 7s
                fireTicks = 900;                // Fire Res 45s
            }
            default -> { // 400 -> 70%
                regenTicks = 600; regenAmp = 2; // Regen III 30s
                absTicks = 300; absAmp = 3;     // Absorption IV 15s
                resTicks = 180; resAmp = 1;     // Resistance II 9s
                fireTicks = 1200;               // Fire Res 60s
            }
        }

        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.REGENERATION, regenTicks, regenAmp), player);
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.ABSORPTION, absTicks, absAmp), player);
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, resTicks, resAmp), player);
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, fireTicks, 0), player);
    }

    private static void onHostileKilledCharge(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }

        ServerPlayer killer = resolveKillerPlayer(event.getSource(), victim);
        if (killer == null || killer == victim || !isHostileEntity(killer, victim)) {
            return;
        }

        List<EquippedSlot> charmSlots = AccessoryCompat.findAllEquippedSlots(
                killer,
                stack -> stack.getItem() instanceof SoulstoneCharmItem
        );
        if (charmSlots.isEmpty()) {
            return;
        }

        for (EquippedSlot slot : charmSlots) {
            ItemStack stack = slot.get();
            if (stack.isEmpty()) {
                continue;
            }
            int cur = SoulstoneCharmItem.getCharge(stack);
            if (cur >= SoulstoneCharmItem.MAX_CHARGE) {
                continue;
            }
            int prevTier = SoulstoneCharmItem.resolveTierIndex(cur);
            int gain = computeKillChargeGain(victim);
            int next = Math.min(SoulstoneCharmItem.MAX_CHARGE, cur + gain);
            int nextTier = SoulstoneCharmItem.resolveTierIndex(next);

            SoulstoneCharmItem.setCharge(stack, next);
            slot.set(stack);

            ServerLevel level = killer.serverLevel();
            level.sendParticles(
                    ParticleTypes.SOUL,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                    4, 0.25, 0.3, 0.25, 0.03
            );

            if (nextTier > prevTier) {
                int healPct = SoulstoneCharmItem.TIER_HEAL_PERCENTS[nextTier];
                level.sendParticles(
                        ParticleTypes.SOUL_FIRE_FLAME,
                        killer.getX(), killer.getY() + 1.0, killer.getZ(),
                        16, 0.5, 0.4, 0.5, 0.05
                );
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        EtherloomSounds.LANTERN_UPGRADE.get(), SoundSource.PLAYERS, 0.65f, 1.02f + nextTier * 0.05f);
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8f, 1.15f);
                killer.displayClientMessage(
                        Component.translatable("message.etherloom.soulstone_charm.tier_reached", next, healPct)
                                .withStyle(next >= SoulstoneCharmItem.MAX_CHARGE ? ChatFormatting.GOLD : ChatFormatting.AQUA),
                        true
                );
            } else {
                float pitch = 0.85f + (next / (float) SoulstoneCharmItem.MAX_CHARGE) * 0.45f;
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.28f, pitch);
            }
            return;
        }
    }

    @Nullable
    private static ServerPlayer resolveKillerPlayer(@Nullable DamageSource source, LivingEntity victim) {
        if (source != null) {
            Entity attacker = source.getEntity();
            if (attacker instanceof ServerPlayer sp) {
                return sp;
            }
        }
        LivingEntity credit = victim.getKillCredit();
        return credit instanceof ServerPlayer sp ? sp : null;
    }

    private static int computeKillChargeGain(LivingEntity victim) {
        float maxHp = victim.getMaxHealth();
        if (maxHp >= 150.0f) {
            return 12; // Boss-class foes (Wither, Ender Dragon, Warden, modded bosses)
        }
        if (maxHp >= 50.0f) {
            return 3; // Tough elites / mini-bosses (Ravager, Piglin Brute, Elder Guardian)
        }
        return 1;
    }

    private static boolean isHostileEntity(ServerPlayer player, LivingEntity entity) {
        if (entity instanceof Enemy || entity instanceof ServerPlayer) {
            return true;
        }
        return entity instanceof Mob mob && mob.getTarget() == player;
    }

    private record HurtFrame(UUID playerId, DamageSource source) {
    }
}
