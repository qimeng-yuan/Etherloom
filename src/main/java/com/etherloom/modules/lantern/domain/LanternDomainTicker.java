package com.etherloom.modules.lantern.domain;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Optional;

/**
 * Server-side tick processor for active Domain Lanterns equipped in Curios,
 * Trinkets, Offhand, or Mainhand. Handles domain execution, fuel consumption,
 * and Auto-Refuel Core automatic inventory refueling.
 */
public final class LanternDomainTicker {

    private static final int TICK_INTERVAL = 5; // 4 times per second for responsive clearing & protection
    private static final int AUTO_REFUEL_THRESHOLD_TICKS = 100; // Auto-refuel when <= 5 seconds left

    private LanternDomainTicker() {
    }

    public static void initialize() {
        PlayerTickBus.register(LanternDomainTicker::onPlayerTick);
    }

    private static void onPlayerTick(ServerPlayerEntity player, long serverTick) {
        if (serverTick % TICK_INTERVAL != 0) {
            return;
        }

        Optional<ItemStack> activeLanternOpt = AccessoryCompat.findFirstEquipped(
                player,
                DomainLanternItem::isActiveLantern
        );
        if (activeLanternOpt.isEmpty()) {
            return;
        }

        ItemStack lanternStack = activeLanternOpt.get();
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);
        Optional<LanternFuelType> fuelTypeOpt = LanternFuelRegistry.findById(fuelData.fuelId());
        if (fuelTypeOpt.isEmpty()) {
            DomainLanternItem.setFuelData(lanternStack, fuelData.emptyKeepingUpgrades());
            return;
        }

        ServerWorld world = player.getServerWorld();
        LanternFuelType fuelType = fuelTypeOpt.get();

        // Execute active light-domain effect
        fuelType.tickDomain(world, player, lanternStack, serverTick);

        // Drain fuel in survival/adventure modes
        if (!player.getAbilities().creativeMode) {
            LanternFuelComponent nextData = fuelData.consumeTicks(TICK_INTERVAL);

            // Auto-Refuel Core: top up automatically from inventory before fuel runs out
            if (fuelData.autoRefuel() && nextData.fuelTicks() <= AUTO_REFUEL_THRESHOLD_TICKS) {
                LanternFuelComponent refueled = tryAutoRefuel(world, player, fuelData, nextData, fuelType);
                if (refueled != null) {
                    nextData = refueled;
                }
            }

            DomainLanternItem.setFuelData(lanternStack, nextData);

            if (!nextData.hasFuel()) {
                world.playSound(
                        null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BLOCK_FIRE_EXTINGUISH,
                        SoundCategory.PLAYERS,
                        0.6f,
                        0.9f
                );
                player.sendMessage(
                        Text.translatable("message.etherloom.lantern.depleted").formatted(Formatting.RED),
                        true
                );
            }
        }
    }

    private static LanternFuelComponent tryAutoRefuel(
            ServerWorld world,
            ServerPlayerEntity player,
            LanternFuelComponent previousData,
            LanternFuelComponent afterConsume,
            LanternFuelType fuelType
    ) {
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack invStack = player.getInventory().getStack(i);
            if (!fuelType.matchesIngredient(invStack)) {
                continue;
            }

            invStack.decrement(1);
            int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
            int updatedTicks = Math.min(fuelType.maxFuelTicks(), baseTicks + fuelType.ticksPerIngredient());

            world.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BUNDLE_INSERT,
                    SoundCategory.PLAYERS,
                    0.45f,
                    1.2f
            );
            player.sendMessage(
                    Text.translatable("message.etherloom.lantern.auto_refueled", fuelType.shortName())
                            .setStyle(Style.EMPTY.withColor(fuelType.colorRgb())),
                    true
            );

            return new LanternFuelComponent(
                    fuelType.id(),
                    updatedTicks,
                    fuelType.maxFuelTicks(),
                    previousData.enabled(),
                    true
            );
        }
        return null;
    }
}
