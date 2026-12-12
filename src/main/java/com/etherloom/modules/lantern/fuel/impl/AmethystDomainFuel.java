package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Amethyst Shard fuel: scans for matching ores (#c:ores, supporting vanilla &amp; modded ores)
 * and renders a crisp continuous colored particle beam connecting the player to each ore.
 * On an Omni-Domain Lantern, dynamically respects radius, tracked ore filters, and custom RGB color.
 */
public final class AmethystDomainFuel implements LanternFuelType {

    private static final int MAX_HIGHLIGHTED_ORES = 5;
    private static final int DEFAULT_AMETHYST_RGB = 0xB366FF;
    private static final double LINE_STEP_BLOCKS = 0.45;
    private static final double LINE_START_OFFSET = 0.75;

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
        if (serverTick % 10 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.ENCHANT,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    2, 0.4, 0.3, 0.4, 0.02
            );
        }

        // Resonance scan pulse every 25 ticks (1.25s) so beam lines feel smooth and responsive
        if (serverTick % 25 != 0) {
            return;
        }

        boolean isOmni = lanternStack.getItem() instanceof DomainLanternItem item && item.isOmniLantern();
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : LanternUpgradeComponent.DEFAULT;

        int radius = isOmni ? upgrades.amethystRadius() : (int) Math.round(domainRadius());
        List<String> trackedOres = isOmni ? upgrades.trackedOres() : List.of();
        int customColor = isOmni ? upgrades.customParticleColor() : LanternUpgradeComponent.AUTO_PARTICLE_COLOR;

        BlockPos origin = player.blockPosition();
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
                    if (OreTrackingHelper.matchesFilter(state, trackedOres)) {
                        foundOres.add(new DetectedOre(mutable.immutable(), state));
                    }
                }
            }
        }

        if (foundOres.isEmpty()) {
            return;
        }

        foundOres.sort(Comparator.comparingDouble(ore -> ore.pos().distSqr(origin)));
        Vec3 playerOrigin = player.position().add(0.0, 1.05, 0.0);

        int count = Math.min(MAX_HIGHLIGHTED_ORES, foundOres.size());
        for (int i = 0; i < count; i++) {
            DetectedOre ore = foundOres.get(i);
            Vec3 oreCenter = Vec3.atCenterOf(ore.pos());
            int rgb = customColor >= 0 ? customColor : resolveOreColorRgb(level, ore.pos(), ore.state());
            Vector3f colorVec = rgbToVector(rgb);

            DustParticleOptions lineDust = new DustParticleOptions(colorVec, 0.85f);
            DustParticleOptions anchorDust = new DustParticleOptions(colorVec, 1.35f);

            Vec3 delta = oreCenter.subtract(playerOrigin);
            double distance = delta.length();
            if (distance > LINE_START_OFFSET) {
                Vec3 dir = delta.scale(1.0 / distance);
                int maxPoints = 48;
                double step = Math.max(LINE_STEP_BLOCKS, (distance - LINE_START_OFFSET) / maxPoints);
                for (double d = LINE_START_OFFSET; d <= distance; d += step) {
                    Vec3 pt = playerOrigin.add(dir.scale(d));
                    level.sendParticles(player, lineDust, true, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }

            // Highlight anchor at the target ore block center
            level.sendParticles(player, anchorDust, true, oreCenter.x, oreCenter.y, oreCenter.z, 3, 0.18, 0.18, 0.18, 0.0);
        }

        level.playSound(
                null,
                player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS,
                0.3f,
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
