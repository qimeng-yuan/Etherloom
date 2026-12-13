package com.etherloom.modules.lantern.domain;

import com.etherloom.core.ModConstants;
import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Server-side tick processor and NeoForge event handler supporting MULTIPLE
 * simultaneously equipped active Domain Lanterns with strict per-effect deduplication
 * (identical domain effects never stack).
 */
public final class LanternDomainTicker {

    private static final int TICK_INTERVAL = 5; // 4 times per second
    private static final int AUTO_REFUEL_THRESHOLD_TICKS = 100; // Auto-refuel when <= 5 seconds left
    private static final ResourceLocation LANTERN_ARMOR_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "lantern_armor");

    private LanternDomainTicker() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        PlayerTickBus.register(LanternDomainTicker::onPlayerTick);

        gameEventBus.addListener(MobEffectEvent.Applicable.class, event -> {
            if (event.getEffectInstance().is(MobEffects.MOVEMENT_SLOWDOWN)
                    && SoulDomainFuel.hasActiveAntiSlowness(event.getEntity())) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        });
    }

    /**
     * Returns all distinct equipped Domain Lantern slots on a player in priority order
     * (Curios -> Accessories -> Offhand -> Mainhand), deduplicated by stack object identity.
     */
    public static List<EquippedSlot> findAllEquippedLanternSlots(ServerPlayer player) {
        return findAllEquippedLanternSlotsInternal(player);
    }

    public static List<EquippedSlot> findAllEquippedLanternSlotsInternal(net.minecraft.world.entity.LivingEntity entity) {
        List<EquippedSlot> raw = AccessoryCompat.findAllEquippedSlots(
                entity,
                stack -> stack.getItem() instanceof DomainLanternItem
        );
        if (raw.size() <= 1) {
            return raw;
        }
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<EquippedSlot> unique = new ArrayList<>(raw.size());
        for (EquippedSlot slot : raw) {
            ItemStack stack = slot.get();
            if (!stack.isEmpty() && seen.add(stack)) {
                unique.add(slot);
            }
        }
        return unique;
    }

    /**
     * Returns all distinct equipped Domain Lantern stacks on a player in priority order
     * (Curios -> Accessories -> Offhand -> Mainhand), deduplicated by object identity.
     */
    public static List<ItemStack> findAllEquippedLanterns(ServerPlayer player) {
        return findAllEquippedLanternsInternal(player);
    }

    public static List<ItemStack> findAllEquippedLanternsInternal(net.minecraft.world.entity.LivingEntity entity) {
        List<EquippedSlot> slots = findAllEquippedLanternSlotsInternal(entity);
        List<ItemStack> stacks = new ArrayList<>(slots.size());
        for (EquippedSlot slot : slots) {
            ItemStack stack = slot.get();
            if (!stack.isEmpty()) {
                stacks.add(stack);
            }
        }
        return stacks;
    }

    private static void onPlayerTick(ServerPlayer player, long serverTick) {
        boolean shouldSyncArmor = (serverTick % 2 == 0);
        boolean shouldTickDomain = (serverTick % TICK_INTERVAL == 0);
        if (!shouldSyncArmor && !shouldTickDomain) {
            return;
        }

        List<ItemStack> equipped = findAllEquippedLanterns(player);
        if (shouldSyncArmor) {
            syncLanternArmor(player, equipped);
        }

        if (!shouldTickDomain || equipped.isEmpty()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Set<String> executedEffects = new HashSet<>();
        boolean spawnedOmniShimmer = false;

        for (ItemStack lanternStack : equipped) {
            if (!DomainLanternItem.isActiveLantern(lanternStack)) {
                continue;
            }

            LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);
            Optional<LanternFuelType> fuelTypeOpt = LanternFuelRegistry.findById(fuelData.fuelId());
            if (fuelTypeOpt.isEmpty()) {
                DomainLanternItem.setFuelData(lanternStack, fuelData.emptyKeepingUpgrades());
                continue;
            }

            LanternFuelType fuelType = fuelTypeOpt.get();
            boolean contributedAnyEffect = false;

            if (fuelType.isOmniOnly()) {
                LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lanternStack);
                for (String effectId : fuelData.activeEffects()) {
                    if ("omni".equals(effectId) || !upgrades.isEffectEnabled(effectId) || !executedEffects.add(effectId)) {
                        continue; // Skip individually disabled effects & deduplicate across multiple lanterns
                    }
                    Optional<LanternFuelType> delegateOpt = LanternFuelRegistry.findById(effectId);
                    if (delegateOpt.isPresent()) {
                        delegateOpt.get().tickDomain(level, player, lanternStack, serverTick);
                        contributedAnyEffect = true;
                    }
                }
                if (contributedAnyEffect && !spawnedOmniShimmer && serverTick % 10 == 0 && fuelData.ambientParticles()) {
                    level.sendParticles(
                            ParticleTypes.END_ROD,
                            player.getX(), player.getY() + 1.1, player.getZ(),
                            1, 0.45, 0.3, 0.45, 0.01
                    );
                    spawnedOmniShimmer = true;
                }
            } else {
                if (executedEffects.add(fuelType.id())) {
                    fuelType.tickDomain(level, player, lanternStack, serverTick);
                    contributedAnyEffect = true;
                }
            }

            // Only consume fuel from lanterns that actually contributed a non-duplicate effect
            if (!contributedAnyEffect || player.getAbilities().instabuild) {
                continue;
            }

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

    private static void syncLanternArmor(ServerPlayer player, List<ItemStack> equipped) {
        AttributeInstance armorAttr = player.getAttribute(Attributes.ARMOR);
        if (armorAttr == null) {
            return;
        }

        double totalArmor = 0.0;
        for (ItemStack stack : equipped) {
            if (stack.getItem() instanceof DomainLanternItem lanternItem) {
                totalArmor += lanternItem.getArmorBonus();
            }
        }

        AttributeModifier existing = armorAttr.getModifier(LANTERN_ARMOR_MODIFIER_ID);
        if (totalArmor <= 0.0) {
            if (existing != null) {
                armorAttr.removeModifier(LANTERN_ARMOR_MODIFIER_ID);
            }
            return;
        }

        if (existing == null || Math.abs(existing.amount() - totalArmor) > 1.0e-4) {
            armorAttr.addOrUpdateTransientModifier(new AttributeModifier(
                    LANTERN_ARMOR_MODIFIER_ID,
                    totalArmor,
                    AttributeModifier.Operation.ADD_VALUE
            ));
        }
    }

    private static LanternFuelComponent tryAutoRefuel(
            ServerLevel level,
            ServerPlayer player,
            LanternFuelComponent previousData,
            LanternFuelComponent afterConsume,
            LanternFuelType fuelType
    ) {
        if (fuelType.isOmniOnly()) {
            return tryAutoRefuelOmni(level, player, previousData, afterConsume, fuelType);
        }

        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (!fuelType.matchesIngredient(invStack)) {
                continue;
            }

            invStack.shrink(1);
            int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
            int updatedTicks = Math.min(fuelType.maxFuelTicks(), baseTicks + fuelType.ticksPerIngredient());

            notifyAutoRefuel(level, player, fuelType);
            return new LanternFuelComponent(
                    fuelType.id(),
                    updatedTicks,
                    fuelType.maxFuelTicks(),
                    previousData.enabled(),
                    true,
                    List.of(),
                    previousData.ambientParticles()
            );
        }
        return null;
    }

    private static LanternFuelComponent tryAutoRefuelOmni(
            ServerLevel level,
            ServerPlayer player,
            LanternFuelComponent previousData,
            LanternFuelComponent afterConsume,
            LanternFuelType fuelType
    ) {
        ItemStack fallbackStack = ItemStack.EMPTY;
        EtherAmalgamComponent fallbackAmalgam = null;

        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (!fuelType.matchesIngredient(invStack)) {
                continue;
            }
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(invStack);
            if (!amalgam.isValid()) {
                continue;
            }

            if (amalgam.effects().equals(previousData.activeEffects())) {
                invStack.shrink(1);
                int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
                int updatedTicks = Math.min(fuelType.maxFuelTicks(), baseTicks + amalgam.burnTicks());
                notifyAutoRefuel(level, player, fuelType);
                return new LanternFuelComponent(
                        fuelType.id(),
                        updatedTicks,
                        fuelType.maxFuelTicks(),
                        previousData.enabled(),
                        true,
                        amalgam.effects(),
                        previousData.ambientParticles()
                );
            }

            if (fallbackStack.isEmpty()) {
                fallbackStack = invStack;
                fallbackAmalgam = amalgam;
            }
        }

        if (!fallbackStack.isEmpty() && fallbackAmalgam != null) {
            fallbackStack.shrink(1);
            int updatedTicks = Math.min(fuelType.maxFuelTicks(), fallbackAmalgam.burnTicks());
            notifyAutoRefuel(level, player, fuelType);
            return new LanternFuelComponent(
                    fuelType.id(),
                    updatedTicks,
                    fuelType.maxFuelTicks(),
                    previousData.enabled(),
                    true,
                    fallbackAmalgam.effects(),
                    previousData.ambientParticles()
            );
        }
        return null;
    }

    private static void notifyAutoRefuel(ServerLevel level, ServerPlayer player, LanternFuelType fuelType) {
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
    }
}
