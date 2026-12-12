package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.List;

/**
 * Special composite fuel (Ether Amalgam) crafted from all base fuels.
 * Simultaneously projects every base light domain effect at once.
 */
public final class OmniDomainFuel implements LanternFuelType {

    private final List<LanternFuelType> delegates;

    public OmniDomainFuel(List<LanternFuelType> delegates) {
        this.delegates = List.copyOf(delegates);
    }

    @Override
    public String id() {
        return "omni";
    }

    @Override
    public int modelIndex() {
        return 4;
    }

    @Override
    public int colorRgb() {
        return 0xF7D969;
    }

    @Override
    public int maxFuelTicks() {
        return 36_000; // 30 minutes
    }

    @Override
    public int ticksPerIngredient() {
        return 7_200; // 6 minutes per Ether Amalgam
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
        return stack.isOf(LanternItems.ETHER_AMALGAM);
    }

    @Override
    public void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick) {
        if (serverTick % 10 == 0) {
            world.spawnParticles(
                    ParticleTypes.END_ROD,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    1, 0.45, 0.3, 0.45, 0.01
            );
        }

        for (LanternFuelType delegate : delegates) {
            delegate.tickDomain(world, player, lanternStack, serverTick);
        }
    }
}
