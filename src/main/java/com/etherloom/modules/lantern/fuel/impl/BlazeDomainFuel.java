package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.AABB;

/**
 * Blaze Powder fuel: projects a rapid Warmth Domain that negates powder-snow freezing
 * while swiftly clearing nearby cobwebs and powder snow.
 * On an Omni-Domain Lantern, dynamically respects upgraded clearing radius and cobweb string-drop toggle.
 */
public final class BlazeDomainFuel implements LanternFuelType {

    private static final int DEFAULT_CLEAR_RADIUS = 4;

    @Override
    public String id() {
        return "blaze";
    }

    @Override
    public int modelIndex() {
        return 3;
    }

    @Override
    public int colorRgb() {
        return 0xFF7B29;
    }

    @Override
    public int maxFuelTicks() {
        return 72_000; // 60 minutes (3x)
    }

    @Override
    public int ticksPerIngredient() {
        return 12_000; // 10 minutes per Blaze Powder (2.5x)
    }

    @Override
    public double domainRadius() {
        return DEFAULT_CLEAR_RADIUS;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.BLAZE_POWDER);
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(Items.BLAZE_POWDER);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        if (serverTick % 10 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.SMALL_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.4, 0.25, 0.4, 0.01
            );
        }

        // Only negate powder-snow freezing; slowness immunity belongs exclusively to Soul Domain
        if (player.getTicksFrozen() > 0) {
            player.setTicksFrozen(0);
        }

        boolean isOmni = lanternStack.getItem() instanceof DomainLanternItem item && item.isOmniLantern();
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : LanternUpgradeComponent.DEFAULT;

        int radius = isOmni ? upgrades.blazeRadius() : DEFAULT_CLEAR_RADIUS;
        boolean dropString = isOmni && upgrades.blazeDropString();
        int yReach = Math.min(6, Math.max(3, radius / 2 + 1));

        BlockPos origin = player.blockPosition();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        boolean clearedAny = false;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= yReach; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = level.getBlockState(mutable);
                    boolean isCobweb = state.is(Blocks.COBWEB);
                    if (isCobweb || state.is(Blocks.POWDER_SNOW)) {
                        level.setBlockAndUpdate(mutable, Blocks.AIR.defaultBlockState());
                        if (isCobweb && dropString) {
                            Block.popResource(level, mutable.immutable(), new ItemStack(Items.STRING));
                        }
                        level.sendParticles(
                                ParticleTypes.FLAME,
                                mutable.getX() + 0.5, mutable.getY() + 0.5, mutable.getZ() + 0.5,
                                4, 0.25, 0.25, 0.25, 0.02
                        );
                        clearedAny = true;
                    }
                }
            }
        }

        if (clearedAny && serverTick % 10 == 0) {
            level.playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS,
                    0.25f,
                    1.35f
            );
        }
    }

    /**
     * Stationary pedestal-centered Blaze Warmth domain: warms nearby players against freezing
     * and clears cobwebs &amp; powder snow around the pedestal.
     */
    public static void tickAreaWarmth(ServerLevel level, BlockPos origin, ItemStack lanternStack, long serverTick) {
        if (serverTick % 15 == 0 && DomainLanternItem.getFuelData(lanternStack).ambientParticles()) {
            level.sendParticles(
                    ParticleTypes.SMALL_FLAME,
                    origin.getX() + 0.5, origin.getY() + 1.15, origin.getZ() + 0.5,
                    1, 0.28, 0.15, 0.28, 0.01
            );
        }
        boolean isOmni = lanternStack.getItem() instanceof DomainLanternItem item && item.isOmniLantern();
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : LanternUpgradeComponent.DEFAULT;
        int radius = isOmni ? upgrades.blazeRadius() : DEFAULT_CLEAR_RADIUS;
        boolean dropString = isOmni && upgrades.blazeDropString();

        AABB warmBox = new AABB(origin).inflate(Math.max(8, radius));
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, warmBox, p -> p.isAlive())) {
            if (player.getTicksFrozen() > 0) {
                player.setTicksFrozen(0);
            }
        }

        if (serverTick % 15 != 0) {
            return;
        }
        int yReach = Math.min(6, Math.max(3, radius / 2 + 1));
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        boolean clearedAny = false;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= yReach; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(mutable)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(mutable);
                    boolean isCobweb = state.is(Blocks.COBWEB);
                    if (isCobweb || state.is(Blocks.POWDER_SNOW)) {
                        level.setBlockAndUpdate(mutable, Blocks.AIR.defaultBlockState());
                        if (isCobweb && dropString) {
                            Block.popResource(level, mutable.immutable(), new ItemStack(Items.STRING));
                        }
                        level.sendParticles(
                                ParticleTypes.FLAME,
                                mutable.getX() + 0.5, mutable.getY() + 0.5, mutable.getZ() + 0.5,
                                3, 0.2, 0.2, 0.2, 0.02
                        );
                        clearedAny = true;
                    }
                }
            }
        }
        if (clearedAny) {
            level.playSound(
                    null, origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.22f, 1.35f
            );
        }
    }
}
