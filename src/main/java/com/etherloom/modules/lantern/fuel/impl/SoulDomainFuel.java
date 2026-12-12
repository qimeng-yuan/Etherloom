package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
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
 *   <li>Projects a Soul Ward domain that slows nearby undead mobs</li>
 * </ul>
 */
public final class SoulDomainFuel implements LanternFuelType {

    public static boolean hasActiveAntiSlowness(LivingEntity entity) {
        return AccessoryCompat.findFirstEquipped(entity, stack -> {
            if (!(stack.getItem() instanceof DomainLanternItem lantern)) {
                return false;
            }
            if (!DomainLanternItem.isActiveLantern(stack)) {
                return false;
            }
            String boundId = lantern.getBoundFuelId();
            return "soul".equals(boundId) || "omni".equals(boundId);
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
        return 24_000;
    }

    @Override
    public int ticksPerIngredient() {
        return 4_800;
    }

    @Override
    public double domainRadius() {
        return 9.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.SOUL_SAND) || stack.is(Items.SOUL_SOIL);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }

        if (serverTick % 10 == 0) {
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.45, 0.25, 0.45, 0.01
            );
        }

        if (serverTick % 20 != 0) {
            return;
        }

        AABB auraBox = player.getBoundingBox().inflate(domainRadius());
        List<LivingEntity> undeadEntities = level.getEntitiesOfClass(
                LivingEntity.class,
                auraBox,
                entity -> entity != player && entity.isAlive() && entity.getType().is(EntityTypeTags.UNDEAD)
        );

        for (LivingEntity undead : undeadEntities) {
            undead.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1, true, true));
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    undead.getX(), undead.getY() + undead.getBbHeight() * 0.6, undead.getZ(),
                    3, 0.3, 0.3, 0.3, 0.015
            );
        }
    }
}
