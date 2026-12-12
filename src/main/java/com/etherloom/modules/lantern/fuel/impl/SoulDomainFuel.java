package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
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
 * Soul Sand / Soul Soil fuel: projects a Soul Ward domain that chills and slows
 * nearby undead mobs while emitting ethereal soul-flame wisps.
 */
public final class SoulDomainFuel implements LanternFuelType {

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
        // Gentle ambient soul particles around the player's belt height
        world.spawnParticles(
                ParticleTypes.SOUL_FIRE_FLAME,
                player.getX(), player.getY() + 0.9, player.getZ(),
                2, 0.45, 0.25, 0.45, 0.01
        );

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
