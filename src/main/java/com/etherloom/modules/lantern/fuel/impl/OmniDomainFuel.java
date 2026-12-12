package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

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
        return 36_000;
    }

    @Override
    public int ticksPerIngredient() {
        return 7_200;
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
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (serverTick % 10 == 0) {
            level.sendParticles(
                    ParticleTypes.END_ROD,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    1, 0.45, 0.3, 0.45, 0.01
            );
        }

        for (LanternFuelType delegate : delegates) {
            delegate.tickDomain(level, player, lanternStack, serverTick);
        }
    }
}
