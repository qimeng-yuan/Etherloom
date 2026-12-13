package com.etherloom.modules.lantern.domain;

import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.PotionDomainHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.network.LanternControlPayload;
import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/**
 * Server-authoritative controller for the standalone Lantern Control GUI.
 * <p>
 * Enforces all game rules:
 * <ul>
 *   <li>Strict separation between normal lanterns and Omni lanterns (no cross-conversion)</li>
 *   <li>Normal lanterns can transform between normal types when emptied and loaded with another base fuel</li>
 *   <li>Replacing fuel always requires clearing existing fuel first</li>
 *   <li>Clearing fuel refunds ONLY complete fuel units; partial remainders are discarded</li>
 *   <li>Amethyst / Blaze / Soul upgrade &amp; tuning controls apply strictly to Omni lanterns
 *       and stay permanently bound to the lantern stack</li>
 * </ul>
 */
public final class LanternGuiController {

    public static final int OMNI_COMPLETE_UNIT_TICKS = 10_800; // 9:00 = smallest 1-item fuel unit

    public static final int DOMAIN_AMETHYST = 0;
    public static final int DOMAIN_BLAZE = 1;
    public static final int DOMAIN_SOUL = 2;
    public static final int DOMAIN_SKY = 3;
    public static final int DOMAIN_POTION_PLAYER = 4;
    public static final int DOMAIN_POTION_ENEMY = 5;

    private LanternGuiController() {
    }

    public static Item getUpgradeItem(int domainId) {
        return switch (domainId) {
            case DOMAIN_AMETHYST -> LanternItems.ASTRAL_UPGRADE_CORE.get();
            case DOMAIN_BLAZE -> LanternItems.EMBER_UPGRADE_CORE.get();
            case DOMAIN_SOUL -> LanternItems.SOULSTONE_UPGRADE_CORE.get();
            case DOMAIN_SKY -> LanternItems.SKY_UPGRADE_CORE.get();
            case DOMAIN_POTION_PLAYER -> LanternItems.ELIXIR_VESSEL_CORE.get();
            case DOMAIN_POTION_ENEMY -> LanternItems.ELIXIR_MIASMA_CORE.get();
            default -> Items.AIR;
        };
    }

    /**
     * Upgrade core cost per tier (configured in {@code config/etherloom-common.toml},
     * defaults: Lv.0->1 = 1, Lv.1->2 = 4, Lv.2->3 = 16, Lv.3->4 = 32).
     */
    public static int getUpgradeCost(int currentLevel) {
        return EtherloomConfig.getUpgradeCost(currentLevel);
    }

    public static Optional<LanternFuelType> findMatchingNormalFuel(ItemStack candidate) {
        if (candidate.isEmpty() || candidate.getItem() instanceof EtherAmalgamItem) {
            return Optional.empty();
        }
        for (LanternFuelType type : LanternFuelRegistry.all()) {
            if (!type.isOmniOnly() && !type.isSpecialStandalone() && type.matchesIngredient(candidate)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    public static void openFirstEquipped(ServerPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        if (equipped.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.gui.no_lantern").withStyle(ChatFormatting.GRAY),
                    true
            );
            return;
        }
        sendSync(player, true, 0, "");
    }

    public static void openForStack(ServerPlayer player, ItemStack targetStack) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        if (equipped.isEmpty()) {
            return;
        }
        int idx = 0;
        for (int i = 0; i < equipped.size(); i++) {
            if (equipped.get(i) == targetStack) {
                idx = i;
                break;
            }
        }
        sendSync(player, true, idx, "");
    }

    public static void handleControl(ServerPlayer player, LanternControlPayload payload) {
        Action action = Action.fromId(payload.actionId());
        if (action == null) {
            return;
        }

        List<EquippedSlot> equipped = LanternDomainTicker.findAllEquippedLanternSlots(player);
        if (equipped.isEmpty()) {
            sendSync(player, false, 0, "");
            return;
        }

        int idx = Math.max(0, Math.min(payload.selectedIndex(), equipped.size() - 1));
        if (action == Action.SYNC_POLL) {
            sendSync(player, false, idx, "");
            return;
        }

        EquippedSlot equippedSlot = equipped.get(idx);
        ItemStack lanternStack = equippedSlot.get();
        if (!(lanternStack.getItem() instanceof DomainLanternItem lanternItem)) {
            return;
        }
        Optional<LanternFuelType> fuelTypeOpt = lanternItem.getBoundFuelType();
        if (fuelTypeOpt.isEmpty()) {
            return;
        }
        LanternFuelType fuelType = fuelTypeOpt.get();

        String feedback = switch (action) {
            case TOGGLE_POWER -> handleTogglePower(player, lanternStack, lanternItem);
            case ADD_ONE -> handleAddFuel(player, equippedSlot, lanternItem, fuelType, payload.arg1(), false);
            case FILL_MAX -> handleAddFuel(player, equippedSlot, lanternItem, fuelType, payload.arg1(), true);
            case EXTRACT_ONE -> handleExtractOne(player, lanternStack, lanternItem, fuelType);
            case REPLACE_FUEL -> handleReplaceFuel(player, equippedSlot, lanternItem, fuelType, payload.arg1());
            case CLEAR_FUEL -> handleClearFuel(player, lanternStack, lanternItem, fuelType);
            case UPGRADE_DOMAIN -> handleUpgradeDomain(player, lanternStack, lanternItem, payload.arg1());
            case SET_AMETHYST_RADIUS -> handleTuneOmni(lanternStack, lanternItem, u -> u.withAmethystRadius(payload.arg1()));
            case TOGGLE_TRACKED_ORE -> handleTuneOmni(lanternStack, lanternItem, u -> u.toggleTrackedOre(payload.textArg()));
            case SET_PARTICLE_COLOR -> handleTuneOmni(lanternStack, lanternItem, u -> u.withCustomParticleColor(payload.arg1()));
            case SET_ORE_COLOR -> handleTuneOmni(lanternStack, lanternItem, u -> u.withOreColor(payload.textArg(), payload.arg1()));
            case SET_BLAZE_RADIUS -> handleTuneOmni(lanternStack, lanternItem, u -> u.withBlazeRadius(payload.arg1()));
            case TOGGLE_BLAZE_DROP_STRING -> handleTuneOmni(lanternStack, lanternItem, u -> u.withBlazeDropString(!u.blazeDropString()));
            case SET_SOUL_RADIUS -> handleTuneOmni(lanternStack, lanternItem, u -> u.withSoulRadius(payload.arg1()));
            case SET_SOUL_STRENGTH -> handleTuneOmni(lanternStack, lanternItem, u -> u.withSoulStrength(payload.arg1()));
            case TOGGLE_AMBIENT_PARTICLES -> handleToggleAmbientParticles(player, lanternStack);
            case TOGGLE_OMNI_EFFECT -> handleToggleOmniEffect(player, lanternStack, lanternItem, payload.textArg());
            case SET_SKY_OVERFLOW_FALLBACK -> handleSetSkyOverflowFallback(player, payload.arg1() != 0);
            case SET_SKY_LAST_QUARTER_PRIORITY -> handleSetSkyLastQuarterPriority(player, payload.textArg());
            case TOGGLE_POTION_PLAYER_MODULE -> handleTogglePotionModule(player, lanternStack, lanternItem, true);
            case TOGGLE_POTION_ENEMY_MODULE -> handleTogglePotionModule(player, lanternStack, lanternItem, false);
            case ADD_POTION_SLOT -> handleAddPotionSlot(player, lanternStack, lanternItem, payload.arg1(), "enemy".equals(payload.textArg()));
            case REMOVE_POTION_SLOT -> handleRemovePotionSlot(
                    player, lanternStack, lanternItem, payload.arg1(),
                    "enemy".equals(payload.textArg()) || "enemy_all".equals(payload.textArg()),
                    "enemy_all".equals(payload.textArg())
            );
            case TOGGLE_POTION_SLOT -> handleTogglePotionSlot(player, lanternStack, lanternItem, payload.arg1(), "enemy".equals(payload.textArg()));
            default -> "";
        };

        player.inventoryMenu.broadcastChanges();
        sendSync(player, false, idx, feedback);
    }

    private static String handleTogglePower(ServerPlayer player, ItemStack lanternStack, DomainLanternItem lanternItem) {
        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        if (lanternItem.isSkyLantern()) {
            if (!data.autoRefuel()) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
                return "gui.etherloom.lantern.feedback.sky_need_core";
            }
            boolean next = !data.enabled();
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(lanternStack);
            int cap = u.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(u.skyLevel());
            int ticks = u.isSkyPermanent() ? cap : data.fuelTicks();
            DomainLanternItem.setFuelData(lanternStack, data.withSkyState(ticks, cap, next));
            playSound(player, next ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH, 0.65f, next ? 1.2f : 1.0f);
            return next ? "gui.etherloom.lantern.feedback.lit" : "gui.etherloom.lantern.feedback.extinguished";
        }
        boolean omniHasSky = lanternItem.isOmniLantern() && DomainLanternItem.getUpgradeData(lanternStack).skyInstalled();
        if (!data.hasFuel() && !omniHasSky) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
            return "gui.etherloom.lantern.feedback.no_fuel";
        }
        boolean next = !data.enabled();
        DomainLanternItem.setFuelData(lanternStack, omniHasSky ? data.withEnabledForce(next) : data.withEnabled(next));
        playSound(player, next ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH, 0.65f, next ? 1.15f : 1.0f);
        return next ? "gui.etherloom.lantern.feedback.lit" : "gui.etherloom.lantern.feedback.extinguished";
    }

    private static String handleAddFuel(
            ServerPlayer player,
            EquippedSlot equippedSlot,
            DomainLanternItem initialLanternItem,
            LanternFuelType initialFuelType,
            int preferredInvSlot,
            boolean fillMax
    ) {
        if (initialLanternItem.isSkyLantern()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.lantern.feedback.sky_auto_only";
        }

        int addedCount = 0;
        boolean switchedType = false;
        boolean creative = player.getAbilities().instabuild;

        ItemStack lanternStack = equippedSlot.get();
        DomainLanternItem lanternItem = initialLanternItem;
        LanternFuelType fuelType = initialFuelType;

        // For normal lanterns (excluding Omni & Potion), check if the player selected a DIFFERENT base fuel
        if (!lanternItem.isOmniLantern() && !lanternItem.isPotionLantern()) {
            ItemStack preferred = getInventorySlot(player, preferredInvSlot);
            Optional<LanternFuelType> preferredFuelOpt = findMatchingNormalFuel(preferred);
            if (preferredFuelOpt.isPresent() && !preferredFuelOpt.get().id().equals(fuelType.id())) {
                LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
                if (current.hasFuel()) {
                    playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                    return "gui.etherloom.lantern.feedback.clear_before_replace";
                }
                LanternFuelType targetFuel = preferredFuelOpt.get();
                Optional<DomainLanternItem> targetItemOpt = LanternItems.findNormalLanternByFuelId(targetFuel.id());
                if (targetItemOpt.isPresent()) {
                    DomainLanternItem targetItem = targetItemOpt.get();
                    ItemStack transformed = lanternStack.transmuteCopy(targetItem, 1);
                    DomainLanternItem.setFuelData(
                            transformed,
                            current.addFuel(targetFuel.id(), targetFuel.ticksPerIngredient(), targetFuel.maxFuelTicks())
                    );
                    if (!equippedSlot.set(transformed)) {
                        return "gui.etherloom.lantern.feedback.slot_locked";
                    }
                    if (!creative) {
                        preferred.shrink(1);
                    }
                    lanternStack = transformed;
                    lanternItem = targetItem;
                    fuelType = targetFuel;
                    addedCount++;
                    switchedType = true;
                    if (!fillMax) {
                        playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
                        return "gui.etherloom.lantern.feedback.type_switched";
                    }
                }
            }
        }

        while (true) {
            LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
            if (current.hasFuel() && current.fuelTicks() >= fuelType.maxFuelTicks()) {
                break;
            }

            ItemStack source = pickFuelStack(player, preferredInvSlot, lanternItem, fuelType, current);
            boolean pulledFromBackpack = false;
            if (source.isEmpty() && current.backpackLink()) {
                final DomainLanternItem curItem = lanternItem;
                final LanternFuelType curFuelType = fuelType;
                final LanternFuelComponent curData = current;
                Optional<ItemStack> extracted = SophisticatedBackpackCompat.extractOneMatching(
                        player,
                        candidate -> isMatchingForAdd(candidate, curItem, curFuelType, curData)
                );
                if (extracted.isPresent()) {
                    source = extracted.get();
                    pulledFromBackpack = true;
                }
            }
            if (source.isEmpty()) {
                if (lanternItem.isOmniLantern() && current.hasFuel() && isDifferentOmniAmalgamInSlot(player, preferredInvSlot, current)) {
                    return addedCount > 0
                            ? "gui.etherloom.lantern.feedback.added"
                            : "gui.etherloom.lantern.feedback.clear_before_replace";
                }
                break;
            }

            LanternFuelComponent nextData;
            if (lanternItem.isOmniLantern()) {
                EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(source);
                if (!amalgam.isValid()) {
                    break;
                }
                if (current.hasFuel() && !current.activeEffects().equals(amalgam.effects())) {
                    return addedCount > 0
                            ? "gui.etherloom.lantern.feedback.added"
                            : "gui.etherloom.lantern.feedback.clear_before_replace";
                }
                nextData = current.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuelType.maxFuelTicks());
            } else {
                nextData = current.addFuel(fuelType.id(), fuelType.ticksPerIngredient(), fuelType.maxFuelTicks());
            }

            DomainLanternItem.setFuelData(lanternStack, nextData);
            if (!creative && !pulledFromBackpack) {
                source.shrink(1);
            }
            addedCount++;
            if (!fillMax) {
                break;
            }
        }

        if (addedCount > 0) {
            if (switchedType) {
                playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
                return "gui.etherloom.lantern.feedback.type_switched";
            }
            playSound(player, SoundEvents.BUNDLE_INSERT, 0.7f, 1.1f);
            return "gui.etherloom.lantern.feedback.added";
        }

        LanternFuelComponent after = DomainLanternItem.getFuelData(lanternStack);
        if (after.hasFuel() && after.fuelTicks() >= fuelType.maxFuelTicks()) {
            return "gui.etherloom.lantern.feedback.full";
        }
        return "gui.etherloom.lantern.feedback.need_fuel";
    }

    private static String handleReplaceFuel(
            ServerPlayer player,
            EquippedSlot equippedSlot,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            int selectedInvSlot
    ) {
        if (lanternItem.isSkyLantern()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.lantern.feedback.sky_auto_only";
        }
        ItemStack lanternStack = equippedSlot.get();
        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        // Rule: must clear existing fuel before replacing!
        if (current.hasFuel()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.lantern.feedback.clear_before_replace";
        }

        ItemStack candidate = getInventorySlot(player, selectedInvSlot);
        if (candidate.isEmpty() || !isStrictlyCompatibleFuel(candidate, lanternItem, fuelType)) {
            return "gui.etherloom.lantern.feedback.select_fuel_first";
        }

        if (lanternItem.isOmniLantern()) {
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(candidate);
            if (!amalgam.isValid()) {
                return "gui.etherloom.lantern.feedback.select_fuel_first";
            }
            LanternFuelComponent replaced = current.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuelType.maxFuelTicks());
            DomainLanternItem.setFuelData(lanternStack, replaced);
            if (!player.getAbilities().instabuild) {
                candidate.shrink(1);
            }
            playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
            return "gui.etherloom.lantern.feedback.replaced";
        }

        if (lanternItem.isPotionLantern()) {
            LanternFuelComponent replaced = current.addFuel(fuelType.id(), fuelType.ticksPerIngredient(), fuelType.maxFuelTicks());
            DomainLanternItem.setFuelData(lanternStack, replaced);
            if (!player.getAbilities().instabuild) {
                candidate.shrink(1);
            }
            playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
            return "gui.etherloom.lantern.feedback.replaced";
        }

        // Normal lantern: allow switching to ANY base fuel and dynamically converting the lantern type
        Optional<LanternFuelType> targetFuelOpt = findMatchingNormalFuel(candidate);
        if (targetFuelOpt.isEmpty()) {
            return "gui.etherloom.lantern.feedback.select_fuel_first";
        }
        LanternFuelType targetFuel = targetFuelOpt.get();
        Optional<DomainLanternItem> targetItemOpt = LanternItems.findNormalLanternByFuelId(targetFuel.id());
        if (targetItemOpt.isEmpty()) {
            return "gui.etherloom.lantern.feedback.select_fuel_first";
        }
        DomainLanternItem targetItem = targetItemOpt.get();

        boolean changedType = targetItem != lanternItem;
        LanternFuelComponent replaced = current.addFuel(targetFuel.id(), targetFuel.ticksPerIngredient(), targetFuel.maxFuelTicks());
        if (changedType) {
            ItemStack transformed = lanternStack.transmuteCopy(targetItem, 1);
            DomainLanternItem.setFuelData(transformed, replaced);
            if (!equippedSlot.set(transformed)) {
                return "gui.etherloom.lantern.feedback.slot_locked";
            }
        } else {
            DomainLanternItem.setFuelData(lanternStack, replaced);
        }

        if (!player.getAbilities().instabuild) {
            candidate.shrink(1);
        }

        playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
        return changedType
                ? "gui.etherloom.lantern.feedback.type_switched"
                : "gui.etherloom.lantern.feedback.replaced";
    }

    private static String handleExtractOne(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType
    ) {
        if (lanternItem.isSkyLantern()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.lantern.feedback.sky_auto_only";
        }
        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        if (!current.hasFuel()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }

        if (lanternItem.isOmniLantern()) {
            if (current.activeEffects().isEmpty() || current.fuelTicks() < OMNI_COMPLETE_UNIT_TICKS) {
                return "gui.etherloom.lantern.feedback.less_than_unit";
            }
            ItemStack refund = EtherAmalgamItem.createStack(current.activeEffects(), OMNI_COMPLETE_UNIT_TICKS);
            boolean keepEnabled = DomainLanternItem.getUpgradeData(lanternStack).skyInstalled() && current.enabled();
            DomainLanternItem.setFuelData(lanternStack, current.consumeTicks(OMNI_COMPLETE_UNIT_TICKS, keepEnabled));
            player.getInventory().placeItemBackInInventory(refund);
            playSound(player, SoundEvents.BUNDLE_REMOVE_ONE, 0.75f, 1.05f);
            return "gui.etherloom.lantern.feedback.extracted";
        }

        int unitTicks = fuelType.ticksPerIngredient();
        if (current.fuelTicks() < unitTicks) {
            return "gui.etherloom.lantern.feedback.less_than_unit";
        }

        ItemStack refund = fuelType.createRefundItem();
        if (refund.isEmpty()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }

        DomainLanternItem.setFuelData(lanternStack, current.consumeTicks(unitTicks));
        player.getInventory().placeItemBackInInventory(refund);
        playSound(player, SoundEvents.BUNDLE_REMOVE_ONE, 0.75f, 1.05f);
        return "gui.etherloom.lantern.feedback.extracted";
    }

    /**
     * Clears all remaining fuel, refunding ONLY complete fuel units and discarding partial remainders.
     */
    private static String handleClearFuel(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType
    ) {
        if (lanternItem.isSkyLantern()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.lantern.feedback.sky_auto_only";
        }
        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        if (!current.hasFuel()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }

        boolean refundedAny = false;
        if (lanternItem.isOmniLantern()) {
            int fullUnits = current.fuelTicks() / OMNI_COMPLETE_UNIT_TICKS;
            if (fullUnits > 0 && !current.activeEffects().isEmpty()) {
                int refundTicks = fullUnits * OMNI_COMPLETE_UNIT_TICKS;
                player.getInventory().placeItemBackInInventory(
                        EtherAmalgamItem.createStack(current.activeEffects(), refundTicks)
                );
                refundedAny = true;
            }
        } else {
            int fullUnits = current.fuelTicks() / fuelType.ticksPerIngredient();
            if (fullUnits > 0) {
                ItemStack refund = fuelType.createRefundItem();
                if (!refund.isEmpty()) {
                    refund.setCount(fullUnits);
                    player.getInventory().placeItemBackInInventory(refund);
                    refundedAny = true;
                }
            }
        }

        boolean keepEnabled = lanternItem.isOmniLantern()
                && DomainLanternItem.getUpgradeData(lanternStack).skyInstalled()
                && current.enabled();
        DomainLanternItem.setFuelData(lanternStack, current.emptyKeepingUpgrades(keepEnabled));
        playSound(player, SoundEvents.FIRE_EXTINGUISH, 0.65f, 0.9f);
        return refundedAny
                ? "gui.etherloom.lantern.feedback.cleared_refund"
                : "gui.etherloom.lantern.feedback.cleared_no_refund";
    }

    private static String handleUpgradeDomain(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            int domainId
    ) {
        if (domainId == DOMAIN_SKY) {
            LanternUpgradeComponent current = DomainLanternItem.getUpgradeData(lanternStack);
            boolean canUpgradeSky = lanternItem.isSkyLantern() || (lanternItem.isOmniLantern() && current.skyInstalled());
            if (!canUpgradeSky) {
                return "";
            }
            int curLvl = current.skyLevel();
            if (curLvl >= LanternUpgradeComponent.SKY_MAX_LEVEL) {
                return "gui.etherloom.lantern.feedback.max_level";
            }
            Item requiredItem = getUpgradeItem(DOMAIN_SKY);
            int requiredCount = getUpgradeCost(curLvl);
            if (!player.getAbilities().instabuild) {
                if (countItemInInventory(player, requiredItem) < requiredCount) {
                    playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
                    return "gui.etherloom.lantern.feedback.missing_upgrade_mat";
                }
                consumeItemFromInventory(player, requiredItem, requiredCount);
            }
            LanternUpgradeComponent upgraded = current.upgradeSky();
            DomainLanternItem.setUpgradeData(lanternStack, upgraded);

            // Sync Sky cap to new tier
            LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);
            if (lanternItem.isSkyLantern()) {
                if (upgraded.isSkyPermanent()) {
                    DomainLanternItem.setFuelData(lanternStack, fuelData.withSkyState(4_800, 4_800, fuelData.enabled()));
                } else {
                    int newCap = LanternUpgradeComponent.maxSkyFlightTicks(upgraded.skyLevel());
                    DomainLanternItem.setFuelData(lanternStack, fuelData.withSkyState(fuelData.fuelTicks(), newCap, fuelData.enabled()));
                }
            } else if (upgraded.isSkyPermanent()) {
                DomainLanternItem.setFuelData(lanternStack, fuelData.withOmniSkyTicks(4_800));
            }
            playSound(player, SoundEvents.PLAYER_LEVELUP, 0.55f, 1.35f);
            return "gui.etherloom.lantern.feedback.upgraded";
        }

        if (domainId == DOMAIN_POTION_PLAYER || domainId == DOMAIN_POTION_ENEMY) {
            if (!lanternItem.hasPotionModule(lanternStack)) {
                return "";
            }
            LanternUpgradeComponent current = DomainLanternItem.getUpgradeData(lanternStack);
            int curLvl = domainId == DOMAIN_POTION_PLAYER ? current.potionPlayerLevel() : current.potionEnemyLevel();
            if (curLvl >= LanternUpgradeComponent.MAX_LEVEL) {
                return "gui.etherloom.lantern.feedback.max_level";
            }
            Item requiredItem = getUpgradeItem(domainId);
            int requiredCount = getUpgradeCost(curLvl);
            if (!player.getAbilities().instabuild) {
                if (countItemInInventory(player, requiredItem) < requiredCount) {
                    playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
                    return "gui.etherloom.lantern.feedback.missing_upgrade_mat";
                }
                consumeItemFromInventory(player, requiredItem, requiredCount);
            }
            LanternUpgradeComponent upgraded = domainId == DOMAIN_POTION_PLAYER
                    ? current.upgradePotionPlayer()
                    : current.upgradePotionEnemy();
            DomainLanternItem.setUpgradeData(lanternStack, upgraded);
            playSound(player, SoundEvents.PLAYER_LEVELUP, 0.55f, 1.35f);
            return "gui.etherloom.lantern.feedback.upgraded";
        }

        if (!lanternItem.isOmniLantern()) {
            return "gui.etherloom.lantern.feedback.omni_only";
        }

        LanternUpgradeComponent current = DomainLanternItem.getUpgradeData(lanternStack);
        int currentLevel = switch (domainId) {
            case DOMAIN_AMETHYST -> current.amethystLevel();
            case DOMAIN_BLAZE -> current.blazeLevel();
            case DOMAIN_SOUL -> current.soulLevel();
            default -> LanternUpgradeComponent.MAX_LEVEL;
        };

        if (currentLevel >= LanternUpgradeComponent.MAX_LEVEL) {
            return "gui.etherloom.lantern.feedback.max_level";
        }

        Item requiredItem = getUpgradeItem(domainId);
        if (requiredItem == Items.AIR) {
            return "";
        }

        int requiredCount = getUpgradeCost(currentLevel);
        if (!player.getAbilities().instabuild) {
            if (countItemInInventory(player, requiredItem) < requiredCount) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
                return "gui.etherloom.lantern.feedback.missing_upgrade_mat";
            }
            consumeItemFromInventory(player, requiredItem, requiredCount);
        }

        LanternUpgradeComponent upgraded = switch (domainId) {
            case DOMAIN_AMETHYST -> current.upgradeAmethyst();
            case DOMAIN_BLAZE -> current.upgradeBlaze();
            case DOMAIN_SOUL -> current.upgradeSoul();
            default -> current;
        };

        DomainLanternItem.setUpgradeData(lanternStack, upgraded);
        playSound(player, SoundEvents.PLAYER_LEVELUP, 0.55f, 1.35f);
        return "gui.etherloom.lantern.feedback.upgraded";
    }

    private static String handleToggleAmbientParticles(ServerPlayer player, ItemStack lanternStack) {
        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        boolean next = !data.ambientParticles();
        DomainLanternItem.setFuelData(lanternStack, data.withAmbientParticles(next));
        playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, next ? 1.15f : 0.9f);
        return next
                ? "gui.etherloom.lantern.feedback.ambient_on"
                : "gui.etherloom.lantern.feedback.ambient_off";
    }

    private static String handleToggleOmniEffect(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            String effectId
    ) {
        if (!lanternItem.isOmniLantern()) {
            return "gui.etherloom.lantern.feedback.omni_only";
        }
        if (effectId == null || effectId.isEmpty() || "omni".equals(effectId)
                || LanternFuelRegistry.findById(effectId).isEmpty()) {
            return "";
        }
        LanternUpgradeComponent current = DomainLanternItem.getUpgradeData(lanternStack);
        if ("sky".equals(effectId) && !current.skyInstalled()) {
            return "";
        }
        LanternUpgradeComponent next = current.toggleEffectEnabled(effectId);
        DomainLanternItem.setUpgradeData(lanternStack, next);
        boolean nowEnabled = next.isEffectEnabled(effectId);
        if (!nowEnabled && "night_vision".equals(effectId)) {
            MobEffectInstance nv = player.getEffect(MobEffects.NIGHT_VISION);
            if (nv != null && nv.getDuration() <= 250 && !hasAnyOtherActiveNightVision(player, lanternStack)) {
                EtherloomEffectAuthority.removeEffectInternally(player, MobEffects.NIGHT_VISION);
            }
        }
        playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, nowEnabled ? 1.15f : 0.9f);
        return nowEnabled
                ? "gui.etherloom.lantern.feedback.effect_on"
                : "gui.etherloom.lantern.feedback.effect_off";
    }

    private static String handleSetSkyOverflowFallback(ServerPlayer player, boolean allow) {
        if (player.server.isSingleplayer() || player.hasPermissions(2)) {
            EtherloomConfig.setSkyOverflowCompressedFallback(allow);
        }
        playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, allow ? 1.15f : 0.9f);
        return "";
    }

    private static String handleSetSkyLastQuarterPriority(ServerPlayer player, String priority) {
        if (player.server.isSingleplayer() || player.hasPermissions(2)) {
            EtherloomConfig.setSkyLastQuarterPriority(priority);
        }
        playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, 1.1f);
        return "";
    }

    private static String handleTogglePotionModule(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            boolean isPlayerModule
    ) {
        if (!lanternItem.hasPotionModule(lanternStack)) {
            return "";
        }
        LanternPotionComponent current = DomainLanternItem.getPotionData(lanternStack);
        if (isPlayerModule) {
            boolean next = !current.playerModuleEnabled();
            DomainLanternItem.setPotionData(lanternStack, current.withPlayerModuleEnabled(next));
            if (!next) {
                cleanupDisabledPlayerEffects(player, current.playerPotions());
            }
            playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, next ? 1.15f : 0.9f);
            return next ? "gui.etherloom.lantern.feedback.effect_on" : "gui.etherloom.lantern.feedback.effect_off";
        } else {
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(lanternStack);
            if (!u.isPotionEnemyUnlocked()) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                return "gui.etherloom.potion.feedback.enemy_locked";
            }
            boolean next = !current.enemyModuleEnabled();
            DomainLanternItem.setPotionData(lanternStack, current.withEnemyModuleEnabled(next));
            playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, next ? 1.15f : 0.9f);
            return next ? "gui.etherloom.lantern.feedback.effect_on" : "gui.etherloom.lantern.feedback.effect_off";
        }
    }

    private static String handleAddPotionSlot(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            int invSlot,
            boolean forEnemy
    ) {
        if (!lanternItem.hasPotionModule(lanternStack)) {
            return "";
        }
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lanternStack);
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);

        if (forEnemy && !upgrades.isPotionEnemyUnlocked()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.potion.feedback.enemy_locked";
        }

        ItemStack candidate = getInventorySlot(player, invSlot);
        PotionDomainHelper.ValidationResult validation = PotionDomainHelper.validateForLantern(candidate);
        if (validation == PotionDomainHelper.ValidationResult.INSTANT_FORBIDDEN) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.65f);
            return "gui.etherloom.potion.feedback.instant_forbidden";
        }
        if (validation != PotionDomainHelper.ValidationResult.VALID) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.potion.feedback.invalid_potion";
        }

        if (forEnemy) {
            // Stack identical potion into the same enemy slot (+5% duration per additional bottle, up to 100%)
            int matchingIdx = potions.findMatchingEnemySlot(candidate);
            if (matchingIdx >= 0) {
                LanternPotionComponent.StoredPotionEntry existing = potions.enemyPotions().get(matchingIdx);
                if (existing.count() >= LanternPotionComponent.MAX_ENEMY_STACK_COUNT) {
                    playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                    return "gui.etherloom.potion.feedback.enemy_stack_max";
                }
                DomainLanternItem.setPotionData(lanternStack, potions.incrementEnemyPotion(matchingIdx));
                if (!player.getAbilities().instabuild) {
                    candidate.shrink(1);
                }
                playSound(player, SoundEvents.BOTTLE_FILL, 0.65f, 1.25f);
                return "gui.etherloom.potion.feedback.stacked";
            }

            int maxEnemy = LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
            if (potions.enemyPotions().size() >= maxEnemy) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                return "gui.etherloom.potion.feedback.slots_full";
            }
            DomainLanternItem.setPotionData(lanternStack, potions.addEnemyPotion(candidate));
        } else {
            int maxPlayer = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel());
            if (potions.playerPotions().size() >= maxPlayer) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                return "gui.etherloom.potion.feedback.slots_full";
            }
            DomainLanternItem.setPotionData(lanternStack, potions.addPlayerPotion(candidate));
        }

        if (!player.getAbilities().instabuild) {
            candidate.shrink(1);
        }
        playSound(player, SoundEvents.BOTTLE_FILL, 0.65f, 1.15f);
        return "gui.etherloom.potion.feedback.added";
    }

    private static String handleRemovePotionSlot(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            int slotIndex,
            boolean forEnemy,
            boolean removeAll
    ) {
        if (!lanternItem.hasPotionModule(lanternStack)) {
            return "";
        }
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);
        List<LanternPotionComponent.StoredPotionEntry> list = forEnemy ? potions.enemyPotions() : potions.playerPotions();
        if (slotIndex < 0 || slotIndex >= list.size()) {
            return "";
        }
        LanternPotionComponent.StoredPotionEntry target = list.get(slotIndex);

        if (forEnemy) {
            if (removeAll || target.count() <= 1) {
                DomainLanternItem.setPotionData(lanternStack, potions.removeEnemyPotion(slotIndex));
                if (!target.stack().isEmpty()) {
                    for (int n = 0; n < target.count(); n++) {
                        player.getInventory().placeItemBackInInventory(target.stack().copyWithCount(1));
                    }
                }
            } else {
                DomainLanternItem.setPotionData(lanternStack, potions.decrementEnemyPotion(slotIndex));
                if (!target.stack().isEmpty()) {
                    player.getInventory().placeItemBackInInventory(target.stack().copyWithCount(1));
                }
            }
        } else {
            DomainLanternItem.setPotionData(lanternStack, potions.removePlayerPotion(slotIndex));
            if (!target.stack().isEmpty()) {
                player.getInventory().placeItemBackInInventory(target.stack().copyWithCount(1));
            }
            if (target.enabled()) {
                cleanupDisabledPlayerEffects(player, List.of(target));
            }
        }

        playSound(player, SoundEvents.BOTTLE_EMPTY, 0.65f, 1.05f);
        return "gui.etherloom.potion.feedback.removed";
    }

    private static String handleTogglePotionSlot(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            int slotIndex,
            boolean forEnemy
    ) {
        if (!lanternItem.hasPotionModule(lanternStack)) {
            return "";
        }
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);
        List<LanternPotionComponent.StoredPotionEntry> list = forEnemy ? potions.enemyPotions() : potions.playerPotions();
        if (slotIndex < 0 || slotIndex >= list.size()) {
            return "";
        }
        LanternPotionComponent.StoredPotionEntry before = list.get(slotIndex);
        LanternPotionComponent updated = forEnemy
                ? potions.toggleEnemyPotion(slotIndex)
                : potions.togglePlayerPotion(slotIndex);
        DomainLanternItem.setPotionData(lanternStack, updated);

        boolean nowEnabled = !before.enabled();
        if (!forEnemy && !nowEnabled) {
            cleanupDisabledPlayerEffects(player, List.of(before));
        }
        playSound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, nowEnabled ? 1.15f : 0.9f);
        return nowEnabled ? "gui.etherloom.potion.feedback.slot_on" : "gui.etherloom.potion.feedback.slot_off";
    }

    private static void cleanupDisabledPlayerEffects(
            ServerPlayer player,
            List<LanternPotionComponent.StoredPotionEntry> disabledEntries
    ) {
        java.util.Set<Holder<MobEffect>> stillSupplied = new java.util.HashSet<>();
        for (ItemStack equipped : LanternDomainTicker.findAllEquippedLanterns(player)) {
            if (!(equipped.getItem() instanceof DomainLanternItem dl) || !DomainLanternItem.isActiveLantern(equipped)) {
                continue;
            }
            if (dl.hasPotionModule(equipped)) {
                LanternPotionComponent pc = DomainLanternItem.getPotionData(equipped);
                if (pc.playerModuleEnabled()) {
                    for (LanternPotionComponent.StoredPotionEntry entry : pc.playerPotions()) {
                        if (!entry.enabled()) {
                            continue;
                        }
                        for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                            stillSupplied.add(inst.getEffect());
                        }
                    }
                }
            }
            if ((dl.isOmniLantern()
                    && DomainLanternItem.getFuelData(equipped).activeEffects().contains("night_vision")
                    && DomainLanternItem.isOmniEffectEnabled(equipped, "night_vision"))
                    || "night_vision".equals(dl.getBoundFuelId())) {
                stillSupplied.add(MobEffects.NIGHT_VISION);
            }
        }

        for (LanternPotionComponent.StoredPotionEntry entry : disabledEntries) {
            for (MobEffectInstance inst : PotionDomainHelper.getPotionEffects(entry.stack())) {
                Holder<MobEffect> eff = inst.getEffect();
                if (stillSupplied.contains(eff)) {
                    continue;
                }
                MobEffectInstance active = player.getEffect(eff);
                if (active != null && active.isAmbient() && active.getDuration() <= 270) {
                    EtherloomEffectAuthority.removeEffectInternally(player, eff);
                }
            }
        }
    }

    private static boolean hasAnyOtherActiveNightVision(ServerPlayer player, ItemStack excluded) {
        for (ItemStack stack : LanternDomainTicker.findAllEquippedLanterns(player)) {
            if (stack == excluded || !DomainLanternItem.isActiveLantern(stack)) {
                continue;
            }
            if (!(stack.getItem() instanceof DomainLanternItem dl)) {
                continue;
            }
            if (dl.isOmniLantern()) {
                if (DomainLanternItem.getFuelData(stack).activeEffects().contains("night_vision")
                        && DomainLanternItem.isOmniEffectEnabled(stack, "night_vision")) {
                    return true;
                }
            } else if ("night_vision".equals(dl.getBoundFuelId())) {
                return true;
            }
        }
        return false;
    }

    private static String handleTuneOmni(
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            java.util.function.UnaryOperator<LanternUpgradeComponent> mutator
    ) {
        if (!lanternItem.isOmniLantern()) {
            return "gui.etherloom.lantern.feedback.omni_only";
        }
        LanternUpgradeComponent current = DomainLanternItem.getUpgradeData(lanternStack);
        DomainLanternItem.setUpgradeData(lanternStack, mutator.apply(current));
        return "";
    }

    private static ItemStack pickFuelStack(
            ServerPlayer player,
            int preferredSlot,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            LanternFuelComponent current
    ) {
        ItemStack preferred = getInventorySlot(player, preferredSlot);
        if (isMatchingForAdd(preferred, lanternItem, fuelType, current)) {
            return preferred;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (isMatchingForAdd(invStack, lanternItem, fuelType, current)) {
                return invStack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isDifferentOmniAmalgamInSlot(ServerPlayer player, int slot, LanternFuelComponent current) {
        ItemStack stack = getInventorySlot(player, slot);
        if (stack.isEmpty() || !(stack.getItem() instanceof EtherAmalgamItem)) {
            return false;
        }
        EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(stack);
        return amalgam.isValid() && !current.activeEffects().equals(amalgam.effects());
    }

    private static boolean isMatchingForAdd(
            ItemStack candidate,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            LanternFuelComponent current
    ) {
        if (candidate.isEmpty() || !lanternItem.supportsFuel(fuelType) || !fuelType.matchesIngredient(candidate)) {
            return false;
        }
        if (lanternItem.isOmniLantern()) {
            if (!(candidate.getItem() instanceof EtherAmalgamItem)) {
                return false;
            }
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(candidate);
            return amalgam.isValid() && (!current.hasFuel() || current.activeEffects().equals(amalgam.effects()));
        }
        return !(candidate.getItem() instanceof EtherAmalgamItem);
    }

    /**
     * Checks whether {@code candidate} is a compatible fuel item to display/select for this lantern:
     * <ul>
     *   <li>Omni lanterns strictly accept valid {@link EtherAmalgamItem} only.</li>
     *   <li>Normal lanterns accept any base (non-Omni) fuel so players can switch lantern types when emptied.</li>
     * </ul>
     */
    public static boolean isStrictlyCompatibleFuel(ItemStack candidate, DomainLanternItem lanternItem, LanternFuelType fuelType) {
        if (candidate.isEmpty() || lanternItem.isSkyLantern()) {
            return false;
        }
        if (lanternItem.isOmniLantern()) {
            return lanternItem.supportsFuel(fuelType)
                    && fuelType.matchesIngredient(candidate)
                    && candidate.getItem() instanceof EtherAmalgamItem
                    && EtherAmalgamItem.getAmalgamData(candidate).isValid();
        }
        if (lanternItem.isPotionLantern()) {
            return lanternItem.supportsFuel(fuelType) && fuelType.matchesIngredient(candidate);
        }
        return findMatchingNormalFuel(candidate).isPresent();
    }

    private static ItemStack getInventorySlot(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= player.getInventory().getContainerSize()) {
            return ItemStack.EMPTY;
        }
        return player.getInventory().getItem(slot);
    }

    private static int countItemInInventory(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item) && !stack.isEmpty()) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void consumeItemFromInventory(ServerPlayer player, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < player.getInventory().getContainerSize() && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item) && !stack.isEmpty()) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
    }

    private static void playSound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    public static void sendSync(ServerPlayer player, boolean openIfClosed, int selectedIndex, String feedbackKey) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        List<ItemStack> copies = equipped.stream().map(ItemStack::copy).toList();
        int clamped = copies.isEmpty() ? 0 : Math.max(0, Math.min(selectedIndex, copies.size() - 1));
        PacketDistributor.sendToPlayer(player, new LanternGuiSyncPayload(openIfClosed, clamped, copies, feedbackKey));
    }

    public enum Action {
        TOGGLE_POWER(0),
        ADD_ONE(1),
        FILL_MAX(2),
        EXTRACT_ONE(3),
        REPLACE_FUEL(4),
        CLEAR_FUEL(5),
        UPGRADE_DOMAIN(6),
        SET_AMETHYST_RADIUS(7),
        TOGGLE_TRACKED_ORE(8),
        SET_PARTICLE_COLOR(9),
        SET_BLAZE_RADIUS(10),
        TOGGLE_BLAZE_DROP_STRING(11),
        SET_SOUL_RADIUS(12),
        SET_SOUL_STRENGTH(13),
        SYNC_POLL(14),
        TOGGLE_AMBIENT_PARTICLES(15),
        SET_ORE_COLOR(16),
        TOGGLE_OMNI_EFFECT(17),
        SET_SKY_OVERFLOW_FALLBACK(18),
        SET_SKY_LAST_QUARTER_PRIORITY(19),
        TOGGLE_POTION_PLAYER_MODULE(20),
        TOGGLE_POTION_ENEMY_MODULE(21),
        ADD_POTION_SLOT(22),
        REMOVE_POTION_SLOT(23),
        TOGGLE_POTION_SLOT(24);

        private final int id;

        Action(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static Action fromId(int id) {
            for (Action action : values()) {
                if (action.id == id) {
                    return action;
                }
            }
            return null;
        }
    }
}
