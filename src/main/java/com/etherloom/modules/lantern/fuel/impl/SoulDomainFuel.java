package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.EtherloomEffectAuthority;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Soul Sand / Soul Soil fuel:
 * <ul>
 *   <li>Provides complete anti-slowdown protection (Soul Sand / Honey velocity immunity via Mixin
 *       + Slowness immunity via NeoForge {@code MobEffectEvent.Applicable})</li>
 *   <li>Projects a Soul Ward domain that slows (and weakens at high strength) nearby undead mobs</li>
 * </ul>
 * On an Omni-Domain Lantern, dynamically respects upgraded enemy ward radius and intensity.
 */
public final class SoulDomainFuel implements LanternFuelType {

    public static final double BASE_DOMAIN_RADIUS = 8.0;
    public static final double PEDESTAL_RADIUS_MULTIPLIER = 1.35;

    public static boolean hasActiveAntiSlowness(LivingEntity entity) {
        return AccessoryCompat.findFirstEquipped(entity, stack -> {
            if (!(stack.getItem() instanceof DomainLanternItem lantern)) {
                return false;
            }
            if (!DomainLanternItem.isActiveLantern(stack)) {
                return false;
            }
            String boundId = lantern.getBoundFuelId();
            if ("soul".equals(boundId)) {
                return true;
            }
            if ("omni".equals(boundId)) {
                return DomainLanternItem.getFuelData(stack).activeEffects().contains("soul")
                        && DomainLanternItem.isOmniEffectEnabled(stack, "soul");
            }
            return false;
        }).isPresent();
    }

    @Override
    public String id() {
        return "soul";
    }

    @Override
    public int modelIndex() {
        return 1;
    }

    @Override
    public int colorRgb() {
        return 0x38D9D9;
    }

    @Override
    public int maxFuelTicks() {
        return 72_000; // 60 minutes (3x)
    }

    @Override
    public int ticksPerIngredient() {
        return 12_000; // 10 minutes per Soul Sand / Soul Soil (2.5x)
    }

    @Override
    public double domainRadius() {
        return BASE_DOMAIN_RADIUS;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.SOUL_SAND) || stack.is(Items.SOUL_SOIL);
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(Items.SOUL_SAND);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            EtherloomEffectAuthority.removeEffectInternally(player, MobEffects.MOVEMENT_SLOWDOWN);
        }

        if (serverTick % 10 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.45, 0.25, 0.45, 0.01
            );
        }

        if (serverTick % 20 != 0) {
            return;
        }

        boolean isOmni = lanternStack.getItem() instanceof DomainLanternItem item && item.isOmniLantern();
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : LanternUpgradeComponent.DEFAULT;

        double radius = isOmni ? upgrades.soulRadius() : domainRadius();
        int strength = isOmni ? upgrades.soulStrength() : 1;
        int slowAmplifier = LanternUpgradeComponent.soulSlownessAmplifier(strength);
        int weakAmplifier = LanternUpgradeComponent.soulWeaknessAmplifier(strength);

        AABB auraBox = player.getBoundingBox().inflate(radius);
        List<LivingEntity> undeadEntities = level.getEntitiesOfClass(
                LivingEntity.class,
                auraBox,
                entity -> entity != player && entity.isAlive() && entity.getType().is(EntityTypeTags.UNDEAD)
        );

        for (LivingEntity undead : undeadEntities) {
            EtherloomEffectAuthority.applyEffect(undead, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, slowAmplifier, true, true), player);
            if (weakAmplifier >= 0) {
                EtherloomEffectAuthority.applyEffect(undead, new MobEffectInstance(MobEffects.WEAKNESS, 50, weakAmplifier, true, false), player);
            }
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    undead.getX(), undead.getY() + undead.getBbHeight() * 0.6, undead.getZ(),
                    3, 0.3, 0.3, 0.3, 0.015
            );
        }
    }

    /**
     * Stationary pedestal-centered Soul Ward domain: cleanses Slowness on nearby players
     * and suppresses hostile undead within radius expanded by +35%.
     */
    public static void tickAreaWard(ServerLevel level, BlockPos origin, ItemStack lanternStack, long serverTick) {
        if (serverTick % 15 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    origin.getX() + 0.5, origin.getY() + 1.15, origin.getZ() + 0.5,
                    1, 0.3, 0.15, 0.3, 0.01
            );
        }
        if (serverTick % 20 != 0) {
            return;
        }
        boolean isOmni = lanternStack.getItem() instanceof DomainLanternItem item && item.isOmniLantern();
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : LanternUpgradeComponent.DEFAULT;
        double baseRadius = isOmni ? upgrades.soulRadius() : BASE_DOMAIN_RADIUS;
        double radius = baseRadius * PEDESTAL_RADIUS_MULTIPLIER;
        int strength = isOmni ? upgrades.soulStrength() : 1;
        int slowAmplifier = LanternUpgradeComponent.soulSlownessAmplifier(strength);
        int weakAmplifier = LanternUpgradeComponent.soulWeaknessAmplifier(strength);

        AABB auraBox = new AABB(origin).inflate(radius);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, auraBox, p -> p.isAlive() && !p.isSpectator())) {
            if (player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
                EtherloomEffectAuthority.removeEffectInternally(player, MobEffects.MOVEMENT_SLOWDOWN);
            }
        }
        List<LivingEntity> undeadEntities = level.getEntitiesOfClass(
                LivingEntity.class,
                auraBox,
                entity -> entity.isAlive() && entity.getType().is(EntityTypeTags.UNDEAD)
        );
        for (LivingEntity undead : undeadEntities) {
            EtherloomEffectAuthority.applyEffect(undead, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, slowAmplifier, true, true), null);
            if (weakAmplifier >= 0) {
                EtherloomEffectAuthority.applyEffect(undead, new MobEffectInstance(MobEffects.WEAKNESS, 50, weakAmplifier, true, false), null);
            }
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    undead.getX(), undead.getY() + undead.getBbHeight() * 0.6, undead.getZ(),
                    2, 0.25, 0.25, 0.25, 0.015
            );
        }
    }
}
