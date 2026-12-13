package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.domain.EtherloomEffectAuthority;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;

/**
 * Spider Eye fuel: projects a Nocturnal Sight domain granting smooth, flicker-free Night Vision.
 */
public final class NightVisionDomainFuel implements LanternFuelType {

    private static final DustParticleOptions NOCTURNE_DUST =
            new DustParticleOptions(new Vector3f(0.72f, 0.16f, 0.30f), 0.75f);

    @Override
    public String id() {
        return "night_vision";
    }

    @Override
    public int modelIndex() {
        return 4;
    }

    @Override
    public int colorRgb() {
        return 0xB8294B;
    }

    @Override
    public int maxFuelTicks() {
        return 72_000; // 60 minutes (3x baseline)
    }

    @Override
    public int ticksPerIngredient() {
        return 12_000; // 10 minutes per Spider Eye (2.5x baseline)
    }

    @Override
    public double domainRadius() {
        return 8.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.SPIDER_EYE);
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(Items.SPIDER_EYE);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        // Refresh Night Vision at 240 ticks (12s) every 10 ticks so it stays above the 200-tick flicker threshold
        if (serverTick % 10 == 0) {
            EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, true, false, true), player);
            if (DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
                level.sendParticles(
                        NOCTURNE_DUST,
                        player.getX(), player.getY() + 1.4, player.getZ(),
                        1, 0.35, 0.2, 0.35, 0.0
                );
            }
        }
    }
}
