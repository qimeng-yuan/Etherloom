package com.etherloom.modules.lantern.domain;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import java.util.Optional;

/**
 * Server-side tick processor and NeoForge event handler for active Domain Lanterns
 * equipped in Curios, Accessories, Offhand, or Mainhand.
 */
public final class LanternDomainTicker {

    private static final int TICK_INTERVAL = 5; // 4 times per second
    private static final int AUTO_REFUEL_THRESHOLD_TICKS = 100; // Auto-refuel when <= 5 seconds left

    private LanternDomainTicker() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        PlayerTickBus.register(LanternDomainTicker::onPlayerTick);

        // Native NeoForge Slowness immunity event for Soul & Omni Domain Lanterns
        gameEventBus.addListener(MobEffectEvent.Applicable.class, event -> {
            if (event.getEffectInstance().is(MobEffects.MOVEMENT_SLOWDOWN)
                    && SoulDomainFuel.hasActiveAntiSlowness(event.getEntity())) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        });
    }

    private static void onPlayerTick(ServerPlayer player, long serverTick) {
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

        ServerLevel level = player.serverLevel();
        LanternFuelType fuelType = fuelTypeOpt.get();

        fuelType.tickDomain(level, player, lanternStack, serverTick);

        if (!player.getAbilities().instabuild) {
            LanternFuelComponent nextData = fuelData.consumeTicks(TICK_INTERVAL);

            if (fuelData.autoRefuel() && nextData.fuelTicks() <= AUTO_REFUEL_THRESHOLD_TICKS) {
                LanternFuelComponent refueled = tryAutoRefuel(level, player, fuelData, nextData, fuelType);
                if (refueled != null) {
                    nextData = refueled;
                }
            }

            DomainLanternItem.setFuelData(lanternStack, nextData);

            if (!nextData.hasFuel()) {
                level.playSound(
                        null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.PLAYERS,
                        0.6f,
                        0.9f
                );
                player.displayClientMessage(
                        Component.translatable("message.etherloom.lantern.depleted").withStyle(ChatFormatting.RED),
                        true
                );
            }
        }
    }

    private static LanternFuelComponent tryAutoRefuel(
            ServerLevel level,
            ServerPlayer player,
            LanternFuelComponent previousData,
            LanternFuelComponent afterConsume,
            LanternFuelType fuelType
    ) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (!fuelType.matchesIngredient(invStack)) {
                continue;
            }

            invStack.shrink(1);
            int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
            int updatedTicks = Math.min(fuelType.maxFuelTicks(), baseTicks + fuelType.ticksPerIngredient());

            level.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUNDLE_INSERT,
                    SoundSource.PLAYERS,
                    0.45f,
                    1.2f
            );
            player.displayClientMessage(
                    Component.translatable("message.etherloom.lantern.auto_refueled", fuelType.shortName())
                            .withStyle(Style.EMPTY.withColor(fuelType.colorRgb())),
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
