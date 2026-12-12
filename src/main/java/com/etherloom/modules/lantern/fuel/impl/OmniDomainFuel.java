package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Special composite fuel (Ether Amalgam) synthesized from any combination and count
 * of base fuels. Strictly projects ONLY the effects of the materials used to craft it.
 */
public final class OmniDomainFuel implements LanternFuelType {

    public static final int MAX_FUEL_TICKS = 108_000; // 90 minutes (3x old 30 minutes)
    public static final int DEFAULT_AMALGAM_TICKS = 21_600; // 18 minutes fallback

    @Override
    public String id() {
        return "omni";
    }

    @Override
    public int modelIndex() {
        return 5;
    }

    @Override
    public int colorRgb() {
        return 0xF7D969;
    }

    @Override
    public int maxFuelTicks() {
        return MAX_FUEL_TICKS;
    }

    @Override
    public int ticksPerIngredient() {
        return DEFAULT_AMALGAM_TICKS;
    }

    @Override
    public double domainRadius() {
        return 9.0;
    }

    @Override
    public boolean isOmniOnly() {
        return true;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(LanternItems.ETHER_AMALGAM.get());
    }

    @Override
    public ItemStack createRefundItem() {
        return ItemStack.EMPTY;
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (serverTick % 10 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.END_ROD,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    1, 0.45, 0.3, 0.45, 0.01
            );
        }

        List<String> activeEffects = DomainLanternItem.getFuelData(lanternStack).activeEffects();
        for (String effectId : activeEffects) {
            if ("omni".equals(effectId)) {
                continue;
            }
            LanternFuelRegistry.findById(effectId)
                    .ifPresent(delegate -> delegate.tickDomain(level, player, lanternStack, serverTick));
        }
    }
}
