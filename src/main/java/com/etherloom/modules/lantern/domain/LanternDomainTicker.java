package com.etherloom.modules.lantern.domain;

import com.etherloom.core.ModConstants;
import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.PotionDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.SkyDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.VerdantDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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
    private static final ResourceLocation LANTERN_FLIGHT_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "lantern_sky_flight");
    private static final Map<UUID, Long> LAST_SKY_CHARGE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, SkyChargePrefs> PLAYER_SKY_CHARGE_PREFS = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<UUID, Long>> LAST_POTION_ENEMY_PULSE = new ConcurrentHashMap<>();

    public record SkyChargePrefs(boolean allowCompressedOverflowFallback, boolean featherFirst) {
    }

    public static void setPlayerSkyChargePrefs(UUID playerId, boolean allowOverflow, String priority) {
        boolean featherFirst = EtherloomConfig.PRIORITY_FEATHER_FIRST.equals(priority);
        PLAYER_SKY_CHARGE_PREFS.put(playerId, new SkyChargePrefs(allowOverflow, featherFirst));
    }

    public static void setPlayerSkyOverflowFallback(UUID playerId, boolean allowOverflow) {
        PLAYER_SKY_CHARGE_PREFS.compute(playerId, (id, existing) ->
                new SkyChargePrefs(allowOverflow, existing != null && existing.featherFirst()));
    }

    public static void setPlayerSkyLastQuarterPriority(UUID playerId, String priority) {
        boolean featherFirst = EtherloomConfig.PRIORITY_FEATHER_FIRST.equals(priority);
        PLAYER_SKY_CHARGE_PREFS.compute(playerId, (id, existing) ->
                new SkyChargePrefs(existing != null && existing.allowCompressedOverflowFallback(), featherFirst));
    }

    private static SkyChargePrefs getPlayerSkyChargePrefs(ServerPlayer player) {
        SkyChargePrefs prefs = PLAYER_SKY_CHARGE_PREFS.get(player.getUUID());
        if (prefs != null) {
            return prefs;
        }
        if (player.server.isSingleplayer()) {
            return new SkyChargePrefs(
                    EtherloomConfig.isSkyOverflowCompressedFallback(),
                    EtherloomConfig.isSkyLastQuarterFeatherFirst()
            );
        }
        return new SkyChargePrefs(false, false);
    }

    private LanternDomainTicker() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        PlayerTickBus.register(LanternDomainTicker::onPlayerTick);
        EtherloomEffectAuthority.registerGameEvents(gameEventBus);

        gameEventBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            UUID id = event.getEntity().getUUID();
            LAST_SKY_CHARGE_TICK.remove(id);
            PLAYER_SKY_CHARGE_PREFS.remove(id);
            LAST_POTION_ENEMY_PULSE.remove(id);
        });

        gameEventBus.addListener(EventPriority.HIGH, BlockEvent.FarmlandTrampleEvent.class, LanternDomainTicker::onFarmlandTrample);
        gameEventBus.addListener(ServerStoppingEvent.class, event -> {
            PLAYER_SKY_CHARGE_PREFS.clear();
            LanternPedestalBlockEntity.clearServerTracking();
        });
    }

    private static void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        net.minecraft.core.BlockPos farmlandPos = event.getPos();

        // 1. Protected by any actively running Verdant / Verdant-Omni Lantern mounted on a Pedestal in range
        if (LanternPedestalBlockEntity.isFarmlandProtectedByPedestal(serverLevel, farmlandPos)) {
            event.setCanceled(true);
            return;
        }

        // 2. Protected when the trampling player carries an active Verdant / Verdant-Omni Lantern
        if (event.getEntity() instanceof ServerPlayer player) {
            for (ItemStack stack : findAllEquippedLanterns(player)) {
                if (DomainLanternItem.isActiveLantern(stack) && VerdantDomainFuel.hasVerdantTrampleEnabled(stack)) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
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
        List<ItemStack> equipped = findAllEquippedLanterns(player);

        // 1-tick precision Sky Flight Lantern charging, flight duration draining, and CREATIVE_FLIGHT sync
        tickSkyFlightLantern(player, equipped, serverTick);

        boolean shouldSyncArmor = (serverTick % 2 == 0);
        boolean shouldTickDomain = (serverTick % TICK_INTERVAL == 0);
        if (!shouldSyncArmor && !shouldTickDomain) {
            return;
        }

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
            if (lanternStack.getItem() instanceof DomainLanternItem dl && dl.isSkyLantern()) {
                continue; // Handled every tick by tickSkyFlightLantern
            }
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

            int activeOmniDomains = 0;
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
                        activeOmniDomains++;
                    }
                }
                // Fused Potion module shares Omni Lantern's Ether Amalgam fuel tank
                if (upgrades.potionInstalled()) {
                    if (PotionDomainFuel.tickPotionDomain(level, player, lanternStack, serverTick, executedEffects, LAST_POTION_ENEMY_PULSE)) {
                        contributedAnyEffect = true;
                        activeOmniDomains++;
                    }
                }
                // Fused Verdant module shares Omni Lantern's Ether Amalgam fuel tank
                if (DomainLanternItem.getVerdantData(lanternStack).installed() && upgrades.isEffectEnabled("verdant")) {
                    if (VerdantDomainFuel.tickVerdantDomain(level, player.blockPosition(), player, lanternStack, serverTick, executedEffects, false)) {
                        contributedAnyEffect = true;
                        activeOmniDomains++;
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
            } else if ("potion".equals(fuelType.id())) {
                contributedAnyEffect = PotionDomainFuel.tickPotionDomain(
                        level, player, lanternStack, serverTick, executedEffects, LAST_POTION_ENEMY_PULSE
                );
            } else if ("verdant".equals(fuelType.id())) {
                contributedAnyEffect = VerdantDomainFuel.tickVerdantDomain(
                        level, player.blockPosition(), player, lanternStack, serverTick, executedEffects, false
                );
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

            // Omni Lantern draws +20%..+40% upkeep when running 3+ simultaneous fused domains
            int drainTicks = TICK_INTERVAL;
            if (fuelType.isOmniOnly() && activeOmniDomains >= 3) {
                drainTicks = activeOmniDomains >= 5 ? 7 : 6;
            }

            boolean keepEnabledForSky = fuelType.isOmniOnly()
                    && DomainLanternItem.getUpgradeData(lanternStack).skyInstalled();
            LanternFuelComponent nextData = fuelData.consumeTicks(drainTicks, keepEnabledForSky);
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
                        EtherloomSounds.LANTERN_EXTINGUISH.get(),
                        SoundSource.PLAYERS,
                        0.68f,
                        0.92f
                );
                player.displayClientMessage(
                        Component.translatable("message.etherloom.lantern.depleted").withStyle(ChatFormatting.RED),
                        true
                );
            }
        }
    }

    /**
     * Exact 1-tick flight &amp; auto-charging processor for both standalone {@code sky_domain_lantern}
     * and Sky-fused {@code omni_domain_lantern}.
     * <ul>
     *   <li>Flight works at any charge &gt; 0 (or permanently at Lv.3) in non-Creative modes</li>
     *   <li>Auto-charging is strictly paused whenever actively flying ({@code abilities.flying})</li>
     *   <li>Compressed Feather: 2.5s interval, +20s charge; Normal Feather: 5s interval, +10s charge</li>
     *   <li>Also pulls Feathers from Sophisticated Backpacks if {@code backpackLink} is installed</li>
     * </ul>
     */
    private static void tickSkyFlightLantern(ServerPlayer player, List<ItemStack> equipped, long serverTick) {
        boolean nonCreative = !player.isCreative() && !player.isSpectator();
        ItemStack skyStack = ItemStack.EMPTY;
        boolean isOmniSky = false;
        for (ItemStack stack : equipped) {
            if (!(stack.getItem() instanceof DomainLanternItem dl)) {
                continue;
            }
            if (dl.isSkyLantern() && DomainLanternItem.getFuelData(stack).autoRefuel()) {
                skyStack = stack;
                isOmniSky = false;
                break;
            }
            if (dl.isOmniLantern() && DomainLanternItem.getUpgradeData(stack).skyInstalled()) {
                skyStack = stack;
                isOmniSky = true;
                break;
            }
        }

        if (skyStack.isEmpty() || !nonCreative) {
            setFlightAttribute(player, false);
            return;
        }

        LanternFuelComponent data = DomainLanternItem.getFuelData(skyStack);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(skyStack);
        ServerLevel level = player.serverLevel();

        boolean skyModuleActive = !isOmniSky || upgrades.isEffectEnabled("sky");
        boolean skyEnabled = data.enabled() && skyModuleActive;
        boolean isPermanent = upgrades.isSkyPermanent();
        int maxTicks = isPermanent ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());

        // Lv.3 Permanent flight
        if (isPermanent) {
            if (isOmniSky) {
                if (data.skyTicks() != maxTicks) {
                    DomainLanternItem.setFuelData(skyStack, data.withOmniSkyTicks(maxTicks));
                }
            } else if (data.fuelTicks() != maxTicks || data.maxFuelTicks() != maxTicks) {
                DomainLanternItem.setFuelData(skyStack, data.withSkyState(maxTicks, maxTicks, data.enabled()));
            }
            setFlightAttribute(player, skyEnabled);
            if (skyEnabled && player.getAbilities().flying) {
                EtherloomTriggers.award(player, EtherloomTriggers.SKY_LANTERN_FLY);
                if (data.ambientParticles() && serverTick % 4 == 0) {
                    emitSkyParticles(level, player);
                }
            }
            return;
        }

        // Normalize cap after upgrade or stale data
        int rawTicks = isOmniSky ? data.skyTicks() : data.fuelTicks();
        int curTicks = Math.max(0, Math.min(rawTicks, maxTicks));
        if (isOmniSky) {
            if (data.skyTicks() != curTicks) {
                data = data.withOmniSkyTicks(curTicks);
                DomainLanternItem.setFuelData(skyStack, data);
            }
        } else if (data.maxFuelTicks() != maxTicks || data.fuelTicks() != curTicks) {
            data = data.withSkyState(curTicks, maxTicks, data.enabled());
            DomainLanternItem.setFuelData(skyStack, data);
        }

        boolean canFlyNow = skyEnabled && curTicks > 0;
        boolean playerFlying = player.getAbilities().flying;

        // Rule: while actively flying, drain charge and NEVER auto-refuel
        if (playerFlying) {
            LAST_SKY_CHARGE_TICK.put(player.getUUID(), serverTick);
            if (!canFlyNow) {
                setFlightAttribute(player, false);
                return;
            }
            EtherloomTriggers.award(player, EtherloomTriggers.SKY_LANTERN_FLY);
            int nextTicks = curTicks - 1;
            if (data.ambientParticles() && serverTick % 4 == 0) {
                emitSkyParticles(level, player);
            }
            if (nextTicks <= 0) {
                writeSkyTicks(skyStack, data, isOmniSky, 0, maxTicks);
                setFlightAttribute(player, false);
                if (player.getAbilities().flying) {
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        EtherloomSounds.SKY_DEPLETED.get(), SoundSource.PLAYERS, 0.72f, 1.0f);
                player.displayClientMessage(
                        Component.translatable("message.etherloom.sky.depleted").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return;
            }
            writeSkyTicks(skyStack, data, isOmniSky, nextTicks, maxTicks);
            setFlightAttribute(player, true);
            return;
        }

        // Not flying: auto-charge with tier gating, 75% threshold, overflow rules, and configurable last-25% priority
        if (skyModuleActive && curTicks < maxTicks) {
            long lastCharge = LAST_SKY_CHARGE_TICK.getOrDefault(player.getUUID(), 0L);
            long elapsed = serverTick - lastCharge;
            if (elapsed < 0L) {
                elapsed = SkyDomainFuel.AUTO_REFUEL_INTERVAL_TICKS;
            }

            Item chosenFuel = selectSkyChargeFuel(player, data.backpackLink(), upgrades.skyLevel(), curTicks, maxTicks);
            if (chosenFuel != null) {
                boolean isCompressed = chosenFuel == LanternItems.COMPRESSED_FEATHER.get();
                int requiredInterval = isCompressed
                        ? SkyDomainFuel.COMPRESSED_REFUEL_INTERVAL_TICKS
                        : SkyDomainFuel.AUTO_REFUEL_INTERVAL_TICKS;
                if (elapsed >= requiredInterval && consumeSkyFuel(player, chosenFuel, data.backpackLink())) {
                    int added = isCompressed
                            ? SkyDomainFuel.TICKS_PER_COMPRESSED_FEATHER
                            : SkyDomainFuel.TICKS_PER_FEATHER;
                    int charged = Math.min(maxTicks, curTicks + added);
                    writeSkyTicks(skyStack, data, isOmniSky, charged, maxTicks);
                    LAST_SKY_CHARGE_TICK.put(player.getUUID(), serverTick);
                    curTicks = charged;
                    if (charged >= maxTicks) {
                        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                                EtherloomSounds.SKY_READY.get(), SoundSource.PLAYERS, 0.7f, 1.0f);
                        player.displayClientMessage(
                                Component.translatable("message.etherloom.sky.charged_full").withStyle(ChatFormatting.AQUA),
                                true
                        );
                    } else {
                        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                                EtherloomSounds.LANTERN_REFUEL.get(), SoundSource.PLAYERS, 0.42f, 1.15f);
                    }
                }
            }
        }

        setFlightAttribute(player, skyEnabled && curTicks > 0);
    }

    /**
     * Selects the next Sky charging fuel according to tier, 75% threshold, and config rules:
     * <ul>
     *   <li>Initial 20s tier ({@code skyLevel == 0}) cannot use Compressed Feathers</li>
     *   <li>Below 75% charge: prioritizes Compressed Feather, falls back to normal Feather</li>
     *   <li>At or above 75% charge (last 25%): honors {@code last_quarter_priority} and
     *       {@code allow_compressed_overflow_fallback}</li>
     * </ul>
     */
    private static Item selectSkyChargeFuel(
            ServerPlayer player,
            boolean allowBackpack,
            int skyLevel,
            int curTicks,
            int maxTicks
    ) {
        Item compressedItem = LanternItems.COMPRESSED_FEATHER.get();
        boolean hasFeather = hasSkyFuel(player, Items.FEATHER, allowBackpack);
        boolean canUseCompressed = skyLevel >= 1;
        boolean hasCompressed = canUseCompressed && hasSkyFuel(player, compressedItem, allowBackpack);

        if (!hasFeather && !hasCompressed) {
            return null;
        }

        // Below 75%: prioritize Compressed Feather
        if ((long) curTicks * 4L < (long) maxTicks * 3L) {
            return hasCompressed ? compressedItem : Items.FEATHER;
        }

        // Last 25% (>= 75%)
        boolean wouldOverflow = curTicks + SkyDomainFuel.TICKS_PER_COMPRESSED_FEATHER > maxTicks;
        SkyChargePrefs prefs = getPlayerSkyChargePrefs(player);
        boolean allowOverflowFallback = prefs.allowCompressedOverflowFallback();
        boolean featherFirst = prefs.featherFirst();

        if (featherFirst) {
            if (hasFeather) {
                return Items.FEATHER;
            }
            if (hasCompressed && (!wouldOverflow || allowOverflowFallback)) {
                return compressedItem;
            }
            return null;
        }

        // compressed_first: use Compressed Feather if it won't overflow, otherwise fill with normal Feather
        if (!wouldOverflow) {
            return hasCompressed ? compressedItem : Items.FEATHER;
        }
        if (hasFeather) {
            return Items.FEATHER;
        }
        if (hasCompressed && allowOverflowFallback) {
            return compressedItem;
        }
        return null;
    }

    private static boolean hasSkyFuel(ServerPlayer player, Item targetItem, boolean allowBackpack) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (invStack.is(targetItem) && !invStack.isEmpty()) {
                return true;
            }
        }
        return allowBackpack && SophisticatedBackpackCompat.countMatching(player, stack -> stack.is(targetItem)) > 0;
    }

    private static void writeSkyTicks(
            ItemStack skyStack,
            LanternFuelComponent data,
            boolean isOmniSky,
            int ticks,
            int maxTicks
    ) {
        if (isOmniSky) {
            DomainLanternItem.setFuelData(skyStack, data.withOmniSkyTicks(ticks));
        } else {
            DomainLanternItem.setFuelData(skyStack, data.withSkyState(ticks, maxTicks, data.enabled()));
        }
    }

    private static void setFlightAttribute(ServerPlayer player, boolean allowFlight) {
        AttributeInstance flightAttr = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flightAttr == null) {
            return;
        }
        AttributeModifier existing = flightAttr.getModifier(LANTERN_FLIGHT_MODIFIER_ID);
        if (allowFlight) {
            if (existing == null) {
                flightAttr.addOrUpdateTransientModifier(new AttributeModifier(
                        LANTERN_FLIGHT_MODIFIER_ID,
                        1.0,
                        AttributeModifier.Operation.ADD_VALUE
                ));
            }
        } else if (existing != null) {
            flightAttr.removeModifier(LANTERN_FLIGHT_MODIFIER_ID);
            if (!player.isCreative() && !player.isSpectator() && !player.mayFly() && player.getAbilities().flying) {
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    private static boolean consumeSkyFuel(ServerPlayer player, Item targetItem, boolean allowBackpack) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (invStack.is(targetItem) && !invStack.isEmpty()) {
                invStack.shrink(1);
                return true;
            }
        }
        if (allowBackpack) {
            return SophisticatedBackpackCompat.consumeOne(player, stack -> stack.is(targetItem));
        }
        return false;
    }

    private static void emitSkyParticles(ServerLevel level, ServerPlayer player) {
        level.sendParticles(
                ParticleTypes.CLOUD,
                player.getX(), player.getY() + 0.15, player.getZ(),
                1, 0.25, 0.05, 0.25, 0.01
        );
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
                    previousData.ambientParticles(),
                    previousData.backpackLink(),
                    previousData.skyTicks()
            );
        }

        if (previousData.backpackLink() && SophisticatedBackpackCompat.consumeOne(player, fuelType::matchesIngredient)) {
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
                    previousData.ambientParticles(),
                    true,
                    previousData.skyTicks()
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
                        previousData.ambientParticles(),
                        previousData.backpackLink(),
                        previousData.skyTicks()
                );
            }

            if (fallbackStack.isEmpty()) {
                fallbackStack = invStack;
                fallbackAmalgam = amalgam;
            }
        }

        // Prefer exact-effect amalgam from Sophisticated Backpacks before switching effects
        if (previousData.backpackLink()) {
            Optional<ItemStack> exactFromBp = SophisticatedBackpackCompat.extractOneMatching(
                    player,
                    stack -> fuelType.matchesIngredient(stack)
                            && EtherAmalgamItem.getAmalgamData(stack).isValid()
                            && EtherAmalgamItem.getAmalgamData(stack).effects().equals(previousData.activeEffects())
            );
            if (exactFromBp.isPresent()) {
                EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(exactFromBp.get());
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
                        previousData.ambientParticles(),
                        true,
                        previousData.skyTicks()
                );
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
                    previousData.ambientParticles(),
                    previousData.backpackLink(),
                    previousData.skyTicks()
            );
        }

        if (previousData.backpackLink()) {
            Optional<ItemStack> anyFromBp = SophisticatedBackpackCompat.extractOneMatching(
                    player,
                    stack -> fuelType.matchesIngredient(stack) && EtherAmalgamItem.getAmalgamData(stack).isValid()
            );
            if (anyFromBp.isPresent()) {
                EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(anyFromBp.get());
                int updatedTicks = Math.min(fuelType.maxFuelTicks(), amalgam.burnTicks());
                notifyAutoRefuel(level, player, fuelType);
                return new LanternFuelComponent(
                        fuelType.id(),
                        updatedTicks,
                        fuelType.maxFuelTicks(),
                        previousData.enabled(),
                        true,
                        amalgam.effects(),
                        previousData.ambientParticles(),
                        true,
                        previousData.skyTicks()
                );
            }
        }
        return null;
    }

    private static void notifyAutoRefuel(ServerLevel level, ServerPlayer player, LanternFuelType fuelType) {
        level.playSound(
                null, player.getX(), player.getY(), player.getZ(),
                EtherloomSounds.LANTERN_REFUEL.get(),
                SoundSource.PLAYERS,
                0.55f,
                1.08f
        );
        player.displayClientMessage(
                Component.translatable("message.etherloom.lantern.auto_refueled", fuelType.shortName())
                        .withStyle(Style.EMPTY.withColor(fuelType.colorRgb())),
                true
        );
    }
}
