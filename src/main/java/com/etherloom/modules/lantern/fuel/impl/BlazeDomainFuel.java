package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;

/**
 * Blaze Powder fuel: projects a rapid Warmth Domain that negates freezing and
 * slowness while swiftly burning away nearby cobwebs and powder snow.
 */
public final class BlazeDomainFuel implements LanternFuelType {

    private static final int CLEAR_OBSTACLE_RADIUS = 4;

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
        return 24_000; // 20 minutes
    }

    @Override
    public int ticksPerIngredient() {
        return 4_800; // 4 minutes per Blaze Powder
    }

    @Override
    public double domainRadius() {
        return 6.0;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.isOf(Items.BLAZE_POWDER);
    }

    @Override
    public void tickDomain(ServerWorld world, ServerPlayerEntity player, ItemStack lanternStack, long serverTick) {
        // Warm ember trail
        if (serverTick % 10 == 0) {
            world.spawnParticles(
                    ParticleTypes.SMALL_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.4, 0.25, 0.4, 0.01
            );
        }

        // Negate powder-snow freezing and slowness every 5 ticks
        if (player.getFrozenTicks() > 0) {
            player.setFrozenTicks(0);
        }
        if (player.hasStatusEffect(StatusEffects.SLOWNESS)) {
            player.removeStatusEffect(StatusEffects.SLOWNESS);
        }

        // Rapidly clear cobwebs and powder snow on every 5-tick pulse (4x/sec)
        BlockPos origin = player.getBlockPos();
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        boolean clearedAny = false;

        for (int dx = -CLEAR_OBSTACLE_RADIUS; dx <= CLEAR_OBSTACLE_RADIUS; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                for (int dz = -CLEAR_OBSTACLE_RADIUS; dz <= CLEAR_OBSTACLE_RADIUS; dz++) {
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = world.getBlockState(mutable);
                    if (state.isOf(Blocks.COBWEB) || state.isOf(Blocks.POWDER_SNOW)) {
                        world.setBlockState(mutable, Blocks.AIR.getDefaultState());
                        world.spawnParticles(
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
            world.playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BLOCK_FIRE_EXTINGUISH,
                    SoundCategory.PLAYERS,
                    0.25f,
                    1.35f
            );
        }
    }
}
