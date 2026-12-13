package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.EtherloomEffectAuthority;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.PotionDomainHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Alchemical Potion domain fuel ({@code alchemy_fuel}, crafted from Nether Wart + Glowstone Dust):
 * <ul>
 *   <li>1.5 minutes (1,800 ticks) per unit; 15 minutes (18,000 ticks) max capacity</li>
 *   <li>Continuously grants stored non-instantaneous player potions without consuming the bottles</li>
 *   <li>Once Enemy Aura is upgraded (Lv.1..4), applies stored enemy potions to hostile mobs within
 *       radius (4 / 8 / 16 / 24 blocks) every 20 seconds for 10% of each potion's duration</li>
 * </ul>
 */
public final class PotionDomainFuel implements LanternFuelType {

    public static final int TICKS_PER_ALCHEMY_FUEL = 1_800; // 1.5 minutes
    public static final int MAX_FUEL_TICKS = 18_000;        // 15 minutes (10 units)
    public static final long ENEMY_PULSE_INTERVAL_TICKS = 400L; // Fixed 20 seconds
    public static final double PEDESTAL_PLAYER_BUFF_RADIUS = 40.0;

    @Override
    public String id() {
        return "potion";
    }

    @Override
    public int modelIndex() {
        return 7;
    }

    @Override
    public int colorRgb() {
        return 0xD946EF;
    }

    @Override
    public int maxFuelTicks() {
        return MAX_FUEL_TICKS;
    }

    @Override
    public int ticksPerIngredient() {
        return TICKS_PER_ALCHEMY_FUEL;
    }

    @Override
    public double domainRadius() {
        return 0.0;
    }

    @Override
    public boolean isSpecialStandalone() {
        return true;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(LanternItems.ALCHEMY_FUEL.get());
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(LanternItems.ALCHEMY_FUEL.get());
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        // Driven by tickPotionDomain from LanternDomainTicker so both standalone & Omni-fused lanterns share exact logic
    }

    /**
     * Executes both Player Potion continuous buffs and Enemy Potion 20s-pulse aura for
     * {@code potion_domain_lantern} and Potion-fused {@code omni_domain_lantern}.
     *
     * @return {@code true} if at least one potion module is actively running (so fuel is consumed)
     */
    public static boolean tickPotionDomain(
            ServerLevel level,
            ServerPlayer player,
            ItemStack lanternStack,
            long serverTick,
            Set<String> executedEffects,
            Map<UUID, Map<UUID, Long>> lastEnemyPulsePerTarget
    ) {
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lanternStack);
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);

        boolean contributed = false;

        // 1. Continuous Player Potion Module
        if (potions.hasAnyEnabledPlayerPotion() && executedEffects.add("potion_player")) {
            contributed = true;
            if (serverTick % 20 == 0) {
                Map<Holder<MobEffect>, Integer> bestAmplifiers = new LinkedHashMap<>();
                for (LanternPotionComponent.StoredPotionEntry entry : potions.playerPotions()) {
                    if (!entry.enabled() || entry.stack().isEmpty()) {
                        continue;
                    }
                    for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                        Holder<MobEffect> effect = inst.getEffect();
                        if (effect.value().isInstantenous()) {
                            continue; // Hard safeguard against instantaneous effects
                        }
                        int amp = inst.getAmplifier();
                        bestAmplifiers.merge(effect, amp, Math::max);
                    }
                }
                for (Map.Entry<Holder<MobEffect>, Integer> entry : bestAmplifiers.entrySet()) {
                    Holder<MobEffect> holder = entry.getKey();
                    int amp = entry.getValue();
                    boolean isNv = holder.equals(MobEffects.NIGHT_VISION);
                    int targetDuration = isNv ? 260 : 150;
                    int refreshThreshold = isNv ? 215 : 49;

                    MobEffectInstance existing = player.getEffect(holder);
                    if (existing == null
                            || existing.getAmplifier() < amp
                            || (existing.getAmplifier() == amp
                                    && existing.getDuration() != MobEffectInstance.INFINITE_DURATION
                                    && existing.getDuration() <= refreshThreshold)) {
                        EtherloomEffectAuthority.applyEffect(
                                player,
                                new MobEffectInstance(
                                        holder,
                                        targetDuration,
                                        amp,
                                        true,
                                        fuelData.ambientParticles(),
                                        true
                                ),
                                player
                        );
                    }
                }
            }
            if (fuelData.ambientParticles() && serverTick % 15 == 0) {
                level.sendParticles(
                        ParticleTypes.WITCH,
                        player.getX(), player.getY() + 0.95, player.getZ(),
                        1, 0.4, 0.25, 0.4, 0.01
                );
            }
        }

        // 2. Hostile Enemy Aura Module (per-enemy individual 20s cooldown; 10% + 5% per stacked bottle)
        int enemyRadius = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
        if (enemyRadius > 0 && potions.hasAnyEnabledEnemyPotion() && executedEffects.add("potion_enemy")) {
            contributed = true;
            if (serverTick % 10 == 0) {
                Map<UUID, Long> enemyTimers = lastEnemyPulsePerTarget.computeIfAbsent(player.getUUID(), k -> new HashMap<>());

                // Periodically prune stale per-enemy cooldown timestamps to keep memory tiny
                if (serverTick % 200 == 0 && !enemyTimers.isEmpty()) {
                    enemyTimers.entrySet().removeIf(e ->
                            serverTick - e.getValue() >= ENEMY_PULSE_INTERVAL_TICKS * 2L || serverTick < e.getValue()
                    );
                }

                AABB box = player.getBoundingBox().inflate(enemyRadius);
                double maxDistSq = (double) enemyRadius * (double) enemyRadius;
                List<LivingEntity> candidates = level.getEntitiesOfClass(
                        LivingEntity.class,
                        box,
                        entity -> entity != player
                                && entity.isAlive()
                                && entity.distanceToSqr(player) <= maxDistSq
                                && isHostileTarget(player, entity)
                );

                if (!candidates.isEmpty()) {
                    Map<Holder<MobEffect>, EnemyEffectSpec> bestEnemyEffects = null;
                    boolean pulsedAny = false;
                    for (LivingEntity target : candidates) {
                        UUID targetId = target.getUUID();
                        long lastHit = enemyTimers.getOrDefault(targetId, -ENEMY_PULSE_INTERVAL_TICKS);
                        if (serverTick - lastHit < ENEMY_PULSE_INTERVAL_TICKS && serverTick >= lastHit) {
                            continue;
                        }

                        if (bestEnemyEffects == null) {
                            bestEnemyEffects = collectBestEnemyEffects(potions);
                            if (bestEnemyEffects.isEmpty()) {
                                break;
                            }
                        }

                        enemyTimers.put(targetId, serverTick);
                        pulsedAny = true;
                        for (Map.Entry<Holder<MobEffect>, EnemyEffectSpec> entry : bestEnemyEffects.entrySet()) {
                            EnemyEffectSpec spec = entry.getValue();
                            EtherloomEffectAuthority.applyEffect(
                                    target,
                                    new MobEffectInstance(
                                            entry.getKey(),
                                            spec.duration,
                                            spec.amplifier,
                                            false,
                                            true,
                                            true
                                    ),
                                    player
                            );
                        }
                        level.sendParticles(
                                ParticleTypes.WITCH,
                                target.getX(), target.getY() + target.getBbHeight() * 0.65, target.getZ(),
                                4, 0.3, 0.3, 0.3, 0.02
                        );
                    }
                    if (pulsedAny) {
                        level.playSound(
                                null, player.getX(), player.getY(), player.getZ(),
                                EtherloomSounds.POTION_PULSE.get(),
                                SoundSource.PLAYERS,
                                0.38f,
                                1.0f
                        );
                    }
                }
            }
        }

        return contributed;
    }

    /**
     * Stationary pedestal-centered Elixir Beacon: grants stored Player Potions to all players
     * within 40 blocks and pulses stored Enemy Potions to hostile mobs around the pedestal
     * with individual 20s per-enemy cooldowns.
     */
    public static boolean tickPotionDomainAt(
            ServerLevel level,
            BlockPos origin,
            ItemStack lanternStack,
            long serverTick,
            Map<UUID, Long> enemyTimers
    ) {
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lanternStack);
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);
        boolean contributed = false;

        // 1. Area Player Buffs (40-block radius around pedestal)
        if (potions.hasAnyEnabledPlayerPotion()) {
            contributed = true;
            if (serverTick % 20 == 0) {
                Map<Holder<MobEffect>, Integer> bestAmplifiers = new LinkedHashMap<>();
                for (LanternPotionComponent.StoredPotionEntry entry : potions.playerPotions()) {
                    if (!entry.enabled() || entry.stack().isEmpty()) {
                        continue;
                    }
                    for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                        Holder<MobEffect> effect = inst.getEffect();
                        if (!effect.value().isInstantenous()) {
                            bestAmplifiers.merge(effect, inst.getAmplifier(), Math::max);
                        }
                    }
                }
                if (!bestAmplifiers.isEmpty()) {
                    AABB box = new AABB(origin).inflate(PEDESTAL_PLAYER_BUFF_RADIUS);
                    List<ServerPlayer> players = level.getEntitiesOfClass(
                            ServerPlayer.class, box, p -> p.isAlive() && !p.isSpectator()
                    );
                    for (ServerPlayer player : players) {
                        for (Map.Entry<Holder<MobEffect>, Integer> entry : bestAmplifiers.entrySet()) {
                            Holder<MobEffect> holder = entry.getKey();
                            int amp = entry.getValue();
                            boolean isNv = holder.equals(MobEffects.NIGHT_VISION);
                            int targetDuration = isNv ? 260 : 150;
                            int refreshThreshold = isNv ? 215 : 49;
                            MobEffectInstance existing = player.getEffect(holder);
                            if (existing == null
                                    || existing.getAmplifier() < amp
                                    || (existing.getAmplifier() == amp
                                            && existing.getDuration() != MobEffectInstance.INFINITE_DURATION
                                            && existing.getDuration() <= refreshThreshold)) {
                                EtherloomEffectAuthority.applyEffect(
                                        player,
                                        new MobEffectInstance(holder, targetDuration, amp, true, fuelData.ambientParticles(), true),
                                        null
                                );
                            }
                        }
                    }
                }
            }
            if (fuelData.ambientParticles() && serverTick % 20 == 0) {
                level.sendParticles(
                        ParticleTypes.WITCH,
                        origin.getX() + 0.5, origin.getY() + 1.2, origin.getZ() + 0.5,
                        1, 0.3, 0.2, 0.3, 0.01
                );
            }
        }

        // 2. Area Hostile Enemy Aura around pedestal
        int enemyRadius = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
        if (enemyRadius > 0 && potions.hasAnyEnabledEnemyPotion()) {
            contributed = true;
            if (serverTick % 10 == 0) {
                if (serverTick % 200 == 0 && !enemyTimers.isEmpty()) {
                    enemyTimers.entrySet().removeIf(e ->
                            serverTick - e.getValue() >= ENEMY_PULSE_INTERVAL_TICKS * 2L || serverTick < e.getValue()
                    );
                }
                AABB box = new AABB(origin).inflate(enemyRadius);
                double cx = origin.getX() + 0.5;
                double cy = origin.getY() + 0.5;
                double cz = origin.getZ() + 0.5;
                double maxDistSq = (double) enemyRadius * (double) enemyRadius;
                List<LivingEntity> candidates = level.getEntitiesOfClass(
                        LivingEntity.class,
                        box,
                        entity -> entity.isAlive()
                                && entity instanceof Enemy
                                && entity.distanceToSqr(cx, cy, cz) <= maxDistSq
                );
                if (!candidates.isEmpty()) {
                    Map<Holder<MobEffect>, EnemyEffectSpec> bestEnemyEffects = null;
                    boolean pulsedAny = false;
                    for (LivingEntity target : candidates) {
                        UUID targetId = target.getUUID();
                        long lastHit = enemyTimers.getOrDefault(targetId, -ENEMY_PULSE_INTERVAL_TICKS);
                        if (serverTick - lastHit < ENEMY_PULSE_INTERVAL_TICKS && serverTick >= lastHit) {
                            continue;
                        }
                        if (bestEnemyEffects == null) {
                            bestEnemyEffects = collectBestEnemyEffects(potions);
                            if (bestEnemyEffects.isEmpty()) {
                                break;
                            }
                        }
                        enemyTimers.put(targetId, serverTick);
                        pulsedAny = true;
                        for (Map.Entry<Holder<MobEffect>, EnemyEffectSpec> entry : bestEnemyEffects.entrySet()) {
                            EnemyEffectSpec spec = entry.getValue();
                            EtherloomEffectAuthority.applyEffect(
                                    target,
                                    new MobEffectInstance(entry.getKey(), spec.duration, spec.amplifier, false, true, true),
                                    null
                            );
                        }
                        level.sendParticles(
                                ParticleTypes.WITCH,
                                target.getX(), target.getY() + target.getBbHeight() * 0.65, target.getZ(),
                                4, 0.3, 0.3, 0.3, 0.02
                        );
                    }
                    if (pulsedAny) {
                        level.playSound(
                                null, cx, cy, cz,
                                EtherloomSounds.POTION_PULSE.get(),
                                SoundSource.BLOCKS,
                                0.35f,
                                1.0f
                        );
                    }
                }
            }
        }

        return contributed;
    }

    private static Map<Holder<MobEffect>, EnemyEffectSpec> collectBestEnemyEffects(LanternPotionComponent potions) {
        Map<Holder<MobEffect>, EnemyEffectSpec> bestEnemyEffects = new LinkedHashMap<>();
        for (LanternPotionComponent.StoredPotionEntry entry : potions.enemyPotions()) {
            if (!entry.enabled() || entry.stack().isEmpty()) {
                continue;
            }
            for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                Holder<MobEffect> effect = inst.getEffect();
                if (effect.value().isInstantenous()) {
                    continue;
                }
                int dur = PotionDomainHelper.computeEnemyDurationTicks(entry.stack(), inst, entry.count());
                int amp = inst.getAmplifier();
                bestEnemyEffects.merge(effect, new EnemyEffectSpec(dur, amp), (a, b) -> {
                    if (b.amplifier > a.amplifier) {
                        return b;
                    }
                    if (b.amplifier == a.amplifier && b.duration > a.duration) {
                        return b;
                    }
                    return a;
                });
            }
        }
        return bestEnemyEffects;
    }

    private static boolean isHostileTarget(ServerPlayer player, LivingEntity entity) {
        if (entity instanceof Enemy) {
            return true;
        }
        return entity instanceof Mob mob && mob.getTarget() == player;
    }

    private record EnemyEffectSpec(int duration, int amplifier) {
    }
}
