package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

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
        return 72_000; // 60 minutes (3x)
    }

    @Override
    public int ticksPerIngredient() {
        return 12_000; // 10 minutes per Blaze Powder (2.5x)
    }

    @Override
    public double domainRadius() {
        return 6.0;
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
        if (serverTick % 10 == 0) {
            level.sendParticles(
                    ParticleTypes.SMALL_FLAME,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    2, 0.4, 0.25, 0.4, 0.01
            );
        }

        if (player.getTicksFrozen() > 0) {
            player.setTicksFrozen(0);
        }
        if (player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }

        BlockPos origin = player.blockPosition();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        boolean clearedAny = false;

        for (int dx = -CLEAR_OBSTACLE_RADIUS; dx <= CLEAR_OBSTACLE_RADIUS; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                for (int dz = -CLEAR_OBSTACLE_RADIUS; dz <= CLEAR_OBSTACLE_RADIUS; dz++) {
                    mutable.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = level.getBlockState(mutable);
                    if (state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW)) {
                        level.setBlockAndUpdate(mutable, Blocks.AIR.defaultBlockState());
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
}
