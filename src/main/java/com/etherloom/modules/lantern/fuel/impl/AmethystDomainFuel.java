package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Amethyst Shard fuel: powers continuous client-side 3D pointer-to-ore tracer beams
 * and glowing ore block outlines (with through-blocks X-ray visibility at Lv.4 on Omni Lantern).
 * Server-side ticks only emit optional idle ambient particles around the wearer.
 */
public final class AmethystDomainFuel implements LanternFuelType {

    @Override
    public String id() {
        return "amethyst";
    }

    @Override
    public int modelIndex() {
        return 2;
    }

    @Override
    public int colorRgb() {
        return OreTrackingHelper.DEFAULT_AMETHYST_RGB;
    }

    @Override
    public int maxFuelTicks() {
        return 54_000; // 45 minutes (3x)
    }

    @Override
    public int ticksPerIngredient() {
        return 10_800; // 9 minutes per Amethyst Shard (3x)
    }

    @Override
    public double domainRadius() {
        return 7.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.AMETHYST_SHARD);
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(Items.AMETHYST_SHARD);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (serverTick % 10 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.ENCHANT,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    2, 0.4, 0.3, 0.4, 0.02
            );
        }
    }
}
