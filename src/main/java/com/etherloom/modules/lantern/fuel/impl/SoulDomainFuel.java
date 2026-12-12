package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.EntityTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;

import java.util.List;

/**
 * Soul Sand / Soul Soil fuel:
 * <ul>
 *   <li>Provides complete anti-slowdown protection (blocks Soul Sand / Honey velocity slowdown
 *       and grants Slowness status immunity via client+server Mixins)</li>
 *   <li>Projects a Soul Ward domain that slows nearby undead mobs</li>
 * </ul>
 */
public final class SoulDomainFuel implements LanternFuelType {

    /**
     * Checks whether {@code entity} currently has an active Soul or Omni Domain Lantern
     * equipped in Curios, Trinkets, Offhand, or Mainhand. Safe to call on both client &amp; server.
     */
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
        return 24_000; // 20 minutes
    }

    @Override
    public int ticksPerIngredient() {
        return 4_800; // 4 minutes per Soul Sand / Soul Soil
    }

    @Override
    public double domainRadius() {
        return 9.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.isOf(Items.SOUL_SAND) || stack.isOf(Items.SOUL_SOIL);
    }

    @Override
    public void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick) {
        // Immediately cleanse any pre-existing Slowness when the lantern is active
        if (player.hasStatusEffect(StatusEffects.SLOWNESS)) {
            player.removeStatusEffect(StatusEffects.SLOWNESS);
        }

        // Gentle ambient soul particles every 10 ticks
        if (serverTick % 10 == 0) {
            world.spawnParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.45, 0.25, 0.45, 0.01
            );
        }

        // Apply undead ward aura once per second
        if (serverTick % 20 != 0) {
            return;
        }

        Box auraBox = player.getBoundingBox().expand(domainRadius());
        List<LivingEntity> undeadEntities = world.getEntitiesByClass(
                LivingEntity.class,
                auraBox,
                entity -> entity != player && entity.isAlive() && entity.getType().isIn(EntityTypeTags.UNDEAD)
        );

        for (LivingEntity undead : undeadEntities) {
            undead.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 50, 1, true, true));
            world.spawnParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    undead.getX(), undead.getY() + undead.getHeight() * 0.6, undead.getZ(),
                    3, 0.3, 0.3, 0.3, 0.015
            );
        }
    }
}
