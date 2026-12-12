package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Amethyst Shard fuel: emits periodic acoustic/crystal resonance pulses that reveal
 * the direction and shimmer of nearby hidden ores (#c:ores).
 */
public final class AmethystDomainFuel implements LanternFuelType {

    private static final int MAX_HIGHLIGHTED_ORES = 5;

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
        return 0xB366FF;
    }

    @Override
    public int maxFuelTicks() {
        return 18_000; // 15 minutes
    }

    @Override
    public int ticksPerIngredient() {
        return 3_600; // 3 minutes per Amethyst Shard
    }

    @Override
    public double domainRadius() {
        return 7.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.isOf(Items.AMETHYST_SHARD);
    }

    @Override
    public void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick) {
        // Subtle ambient crystal glint
        world.spawnParticles(
                ParticleTypes.ENCHANT,
                player.getX(), player.getY() + 1.0, player.getZ(),
                2, 0.4, 0.3, 0.4, 0.02
        );

        // Resonance scan pulse every 2 seconds (40 ticks)
        if (serverTick % 40 != 0) {
            return;
        }

        BlockPos origin = player.getBlockPos();
        int radius = (int) Math.round(domainRadius());
        int radiusSq = radius * radius;
        List<BlockPos> foundOres = new ArrayList<>();

        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radiusSq) {
                        continue;
                    }
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = world.getBlockState(mutable);
                    if (state.isIn(ConventionalBlockTags.ORES)) {
                        foundOres.add(mutable.toImmutable());
                    }
                }
            }
        }

        if (foundOres.isEmpty()) {
            return;
        }

        foundOres.sort(Comparator.comparingDouble(pos -> pos.getSquaredDistance(origin)));
        Vec3d playerCenter = player.getPos().add(0.0, 1.0, 0.0);

        int count = Math.min(MAX_HIGHLIGHTED_ORES, foundOres.size());
        for (int i = 0; i < count; i++) {
            BlockPos orePos = foundOres.get(i);
            Vec3d oreCenter = Vec3d.ofCenter(orePos);

            // Shimmer at the ore position
            world.spawnParticles(
                    ParticleTypes.END_ROD,
                    oreCenter.x, oreCenter.y, oreCenter.z,
                    3, 0.35, 0.35, 0.35, 0.01
            );

            // Short resonance trail pointing from player toward the nearest ore
            if (i == 0) {
                Vec3d direction = oreCenter.subtract(playerCenter);
                int steps = 5;
                for (int s = 1; s <= steps; s++) {
                    double t = (double) s / (steps + 1);
                    Vec3d point = playerCenter.add(direction.multiply(t));
                    world.spawnParticles(
                            ParticleTypes.WITCH,
                            point.x, point.y, point.z,
                            1, 0.05, 0.05, 0.05, 0.0
                    );
                }
            }
        }

        world.playSound(
                null,
                player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS,
                0.35f,
                1.15f + world.getRandom().nextFloat() * 0.25f
        );
    }
}
