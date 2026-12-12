package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Amethyst Shard fuel: emits periodic crystal resonance pulses that reveal nearby
 * hidden ores (#c:ores) using particles tinted to match each ore's signature color.
 */
public final class AmethystDomainFuel implements LanternFuelType {

    private static final int MAX_HIGHLIGHTED_ORES = 6;
    private static final int DEFAULT_AMETHYST_RGB = 0xB366FF;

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
        return DEFAULT_AMETHYST_RGB;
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
        if (serverTick % 10 == 0) {
            world.spawnParticles(
                    ParticleTypes.ENCHANT,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    2, 0.4, 0.3, 0.4, 0.02
            );
        }

        // Resonance scan pulse every 1.5 seconds (30 ticks)
        if (serverTick % 30 != 0) {
            return;
        }

        BlockPos origin = player.getBlockPos();
        int radius = (int) Math.round(domainRadius());
        int radiusSq = radius * radius;
        List<DetectedOre> foundOres = new ArrayList<>();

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
                        foundOres.add(new DetectedOre(mutable.toImmutable(), state));
                    }
                }
            }
        }

        if (foundOres.isEmpty()) {
            return;
        }

        foundOres.sort(Comparator.comparingDouble(ore -> ore.pos().getSquaredDistance(origin)));
        Vec3d playerCenter = player.getPos().add(0.0, 1.0, 0.0);

        int count = Math.min(MAX_HIGHLIGHTED_ORES, foundOres.size());
        for (int i = 0; i < count; i++) {
            DetectedOre ore = foundOres.get(i);
            Vec3d oreCenter = Vec3d.ofCenter(ore.pos());
            int oreRgb = resolveOreColorRgb(world, ore.pos(), ore.state());
            Vector3f colorVec = rgbToVector(oreRgb);

            DustParticleEffect oreBurst = new DustParticleEffect(colorVec, 1.35f);
            world.spawnParticles(
                    oreBurst,
                    oreCenter.x, oreCenter.y, oreCenter.z,
                    6, 0.42, 0.42, 0.42, 0.0
            );

            // Directional resonance trail pointing toward the nearest ore in its exact color
            if (i == 0) {
                DustParticleEffect trailDust = new DustParticleEffect(colorVec, 1.0f);
                Vec3d direction = oreCenter.subtract(playerCenter);
                int steps = 6;
                for (int s = 1; s <= steps; s++) {
                    double t = (double) s / (steps + 1);
                    Vec3d point = playerCenter.add(direction.multiply(t));
                    world.spawnParticles(
                            trailDust,
                            point.x, point.y, point.z,
                            2, 0.06, 0.06, 0.06, 0.0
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

    private static int resolveOreColorRgb(ServerWorld world, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE) {
            return 0x2E2E32;
        }
        if (block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE) {
            return 0xDFB89B;
        }
        if (block == Blocks.COPPER_ORE || block == Blocks.DEEPSLATE_COPPER_ORE) {
            return 0xE37C4C;
        }
        if (block == Blocks.GOLD_ORE || block == Blocks.DEEPSLATE_GOLD_ORE || block == Blocks.NETHER_GOLD_ORE) {
            return 0xFCEE4B;
        }
        if (block == Blocks.REDSTONE_ORE || block == Blocks.DEEPSLATE_REDSTONE_ORE) {
            return 0xFF2424;
        }
        if (block == Blocks.LAPIS_ORE || block == Blocks.DEEPSLATE_LAPIS_ORE) {
            return 0x265BE6;
        }
        if (block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE) {
            return 0x4AEEDD;
        }
        if (block == Blocks.EMERALD_ORE || block == Blocks.DEEPSLATE_EMERALD_ORE) {
            return 0x17DD62;
        }
        if (block == Blocks.NETHER_QUARTZ_ORE) {
            return 0xF0ECE4;
        }
        if (block == Blocks.ANCIENT_DEBRIS) {
            return 0x8C583A;
        }

        // Modded ore fallback: use block map color when distinct from plain stone gray
        int mapColor = state.getMapColor(world, pos).color;
        if (mapColor != 0 && mapColor != 0x707070 && mapColor != 0x646464) {
            return mapColor;
        }
        return DEFAULT_AMETHYST_RGB;
    }

    private static Vector3f rgbToVector(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        return new Vector3f(r, g, b);
    }

    private record DetectedOre(BlockPos pos, BlockState state) {
    }
}
