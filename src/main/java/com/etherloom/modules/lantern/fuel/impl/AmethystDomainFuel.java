package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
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
        if (serverTick % 10 == 0) {
            level.sendParticles(
                    ParticleTypes.ENCHANT,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    2, 0.4, 0.3, 0.4, 0.02
            );
        }

        if (serverTick % 30 != 0) {
            return;
        }

        BlockPos origin = player.blockPosition();
        int radius = (int) Math.round(domainRadius());
        int radiusSq = radius * radius;
        List<DetectedOre> foundOres = new ArrayList<>();

        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radiusSq) {
                        continue;
                    }
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = level.getBlockState(mutable);
                    if (state.is(Tags.Blocks.ORES)) {
                        foundOres.add(new DetectedOre(mutable.immutable(), state));
                    }
                }
            }
        }

        if (foundOres.isEmpty()) {
            return;
        }

        foundOres.sort(Comparator.comparingDouble(ore -> ore.pos().distSqr(origin)));
        Vec3 playerCenter = player.position().add(0.0, 1.0, 0.0);

        int count = Math.min(MAX_HIGHLIGHTED_ORES, foundOres.size());
        for (int i = 0; i < count; i++) {
            DetectedOre ore = foundOres.get(i);
            Vec3 oreCenter = Vec3.atCenterOf(ore.pos());
            int oreRgb = resolveOreColorRgb(level, ore.pos(), ore.state());
            Vector3f colorVec = rgbToVector(oreRgb);

            DustParticleOptions oreBurst = new DustParticleOptions(colorVec, 1.35f);
            level.sendParticles(
                    oreBurst,
                    oreCenter.x, oreCenter.y, oreCenter.z,
                    6, 0.42, 0.42, 0.42, 0.0
            );

            if (i == 0) {
                DustParticleOptions trailDust = new DustParticleOptions(colorVec, 1.0f);
                Vec3 direction = oreCenter.subtract(playerCenter);
                int steps = 6;
                for (int s = 1; s <= steps; s++) {
                    double t = (double) s / (steps + 1);
                    Vec3 point = playerCenter.add(direction.scale(t));
                    level.sendParticles(
                            trailDust,
                            point.x, point.y, point.z,
                            2, 0.06, 0.06, 0.06, 0.0
                    );
                }
            }
        }

        level.playSound(
                null,
                player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS,
                0.35f,
                1.15f + level.getRandom().nextFloat() * 0.25f
        );
    }

    private static int resolveOreColorRgb(ServerLevel level, BlockPos pos, BlockState state) {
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

        int mapColor = state.getMapColor(level, pos).col;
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
