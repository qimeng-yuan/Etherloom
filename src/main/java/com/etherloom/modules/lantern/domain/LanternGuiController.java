package com.etherloom.modules.lantern.domain;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.PotionDomainHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.network.LanternControlPayload;
import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
    public static final int BACKPACK_SLOT_BASE = -100;       // Virtual slot index base for synced Sophisticated Backpack fuels

    public static final int DOMAIN_AMETHYST = 0;
    public static final int DOMAIN_BLAZE = 1;
    public static final int DOMAIN_SOUL = 2;
    public static final int DOMAIN_SKY = 3;
    public static final int DOMAIN_POTION_PLAYER = 4;
    public static final int DOMAIN_POTION_ENEMY = 5;
    public static final int DOMAIN_VERDANT = 6;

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
            case DOMAIN_VERDANT -> LanternItems.VERDANT_UPGRADE_CORE.get();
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

    /**
     * Quick-toggle shortcut triggered by the Lantern Toggle keybind (default: G).
     * If any equipped lantern is currently lit, extinguishes all lit lanterns;
     * otherwise ignites all equipped lanterns that have fuel or an installed Sky core.
     */
    public static void toggleEquippedLanterns(ServerPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        if (equipped.isEmpty()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.gui.no_lantern").withStyle(ChatFormatting.GRAY),
                    true
            );
            return;
        }

        boolean anyLit = false;
        for (ItemStack stack : equipped) {
            if (isLanternCurrentlyLit(stack)) {
                anyLit = true;
                break;
            }
        }

        if (anyLit) {
            boolean hadNightVision = false;
            java.util.List<LanternPotionComponent.StoredPotionEntry> disabledPotions = new java.util.ArrayList<>();
            for (ItemStack stack : equipped) {
                if (!(stack.getItem() instanceof DomainLanternItem dl) || !isLanternCurrentlyLit(stack)) {
                    continue;
                }
                LanternFuelComponent data = DomainLanternItem.getFuelData(stack);
                LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(stack);
                if (dl.isSkyLantern()) {
                    int cap = u.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(u.skyLevel());
                    int ticks = u.isSkyPermanent() ? cap : data.fuelTicks();
                    DomainLanternItem.setFuelData(stack, data.withSkyState(ticks, cap, false));
                } else {
                    boolean omniHasSky = dl.isOmniLantern() && u.skyInstalled();
                    if ("night_vision".equals(dl.getBoundFuelId())
                            || (dl.isOmniLantern() && data.activeEffects().contains("night_vision") && u.isEffectEnabled("night_vision"))) {
                        hadNightVision = true;
                    }
                    if (dl.hasPotionModule(stack)) {
                        LanternPotionComponent pc = DomainLanternItem.getPotionData(stack);
                        if (pc.playerModuleEnabled()) {
                            disabledPotions.addAll(pc.playerPotions());
                        }
                    }
                    DomainLanternItem.setFuelData(stack, omniHasSky ? data.withEnabledForce(false) : data.withEnabled(false));
                }
            }
            if (!disabledPotions.isEmpty()) {
                cleanupDisabledPlayerEffects(player, disabledPotions);
            }
            if (hadNightVision && !hasAnyOtherActiveNightVision(player, ItemStack.EMPTY)) {
                MobEffectInstance nv = player.getEffect(MobEffects.NIGHT_VISION);
                if (nv != null && nv.getDuration() <= 270) {
                    EtherloomEffectAuthority.removeEffectInternally(player, MobEffects.NIGHT_VISION);
                }
            }
            playSound(player, EtherloomSounds.LANTERN_EXTINGUISH.get(), 0.75f, 1.0f);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.lantern.disabled").withStyle(ChatFormatting.GRAY),
                    true
            );
            player.inventoryMenu.broadcastChanges();
            return;
        }

        int ignited = 0;
        for (ItemStack stack : equipped) {
            if (!(stack.getItem() instanceof DomainLanternItem dl)) {
                continue;
            }
            LanternFuelComponent data = DomainLanternItem.getFuelData(stack);
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(stack);
            if (dl.isSkyLantern()) {
                if (!data.autoRefuel()) {
                    continue;
                }
                int cap = u.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(u.skyLevel());
                int ticks = u.isSkyPermanent() ? cap : data.fuelTicks();
                DomainLanternItem.setFuelData(stack, data.withSkyState(ticks, cap, true));
                ignited++;
            } else {
                boolean omniHasSky = dl.isOmniLantern() && u.skyInstalled();
                if (!data.hasFuel() && !omniHasSky) {
                    continue;
                }
                DomainLanternItem.setFuelData(stack, omniHasSky ? data.withEnabledForce(true) : data.withEnabled(true));
                ignited++;
            }
        }

        if (ignited > 0) {
            playSound(player, EtherloomSounds.LANTERN_IGNITE.get(), 0.75f, 1.04f);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.lantern.enabled").withStyle(ChatFormatting.GOLD),
                    true
            );
            player.inventoryMenu.broadcastChanges();
        } else {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
            player.displayClientMessage(
                    Component.translatable("message.etherloom.lantern.no_fuel_to_toggle").withStyle(ChatFormatting.GRAY),
                    true
            );
        }
    }

    private static boolean isLanternCurrentlyLit(ItemStack stack) {
        if (!(stack.getItem() instanceof DomainLanternItem dl)) {
            return false;
        }
        LanternFuelComponent data = DomainLanternItem.getFuelData(stack);
        if (!data.enabled()) {
            return false;
        }
        if (dl.isSkyLantern()) {
            return data.autoRefuel();
        }
        if (dl.isOmniLantern() && DomainLanternItem.getUpgradeData(stack).skyInstalled()) {
            return true;
        }
        return data.hasFuel();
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

    /**
     * Opens the standalone modern {@code LanternScreen} bound directly to the lantern mounted
     * on the {@link LanternPedestalBlockEntity} at {@code pedestalPos}.
     */
    public static void openForPedestal(ServerPlayer player, BlockPos pedestalPos) {
        LanternPedestalBlockEntity be = PedestalGuiController.resolveValidPedestal(player, pedestalPos);
        if (be == null || !be.hasLantern()) {
            return;
        }
        sendPedestalSync(player, pedestalPos, be, true, "");
    }

    public static void handleControl(ServerPlayer player, LanternControlPayload payload) {
        Action action = Action.fromId(payload.actionId());
        if (action == null) {
            return;
        }

        // Pedestal-backed Lantern Control mode (Sneak + Right-click on Lantern Pedestal)
        if (payload.pedestalPos().isPresent()) {
            BlockPos pedPos = payload.pedestalPos().get();
            LanternPedestalBlockEntity be = PedestalGuiController.resolveValidPedestal(player, pedPos);
            if (be == null || !be.hasLantern()) {
                PacketDistributor.sendToPlayer(player, new LanternGuiSyncPayload(
                        false, 0, List.of(), "", LanternGuiSyncPayload.BackpackSyncData.EMPTY, Optional.of(pedPos)
                ));
                return;
            }
            if (action == Action.SYNC_POLL) {
                sendPedestalSync(player, pedPos, be, false, "");
                return;
            }
            EquippedSlot pedestalSlot = new EquippedSlot() {
                @Override
                public ItemStack get() {
                    return be.getLantern();
                }

                @Override
                public boolean set(ItemStack newStack) {
                    return be.setLanternFromGui(newStack);
                }
            };
            ItemStack lanternStack = pedestalSlot.get();
            if (!(lanternStack.getItem() instanceof DomainLanternItem lanternItem)) {
                return;
            }
            Optional<LanternFuelType> fuelTypeOpt = lanternItem.getBoundFuelType();
            if (fuelTypeOpt.isEmpty()) {
                return;
            }
            String feedback = executeAction(player, action, payload, pedestalSlot, lanternStack, lanternItem, fuelTypeOpt.get(), be.hasMatchingPermanentCore());
            be.syncBlockStateAndClient();
            player.inventoryMenu.broadcastChanges();
            sendPedestalSync(player, pedPos, be, false, feedback);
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

        String feedback = executeAction(player, action, payload, equippedSlot, lanternStack, lanternItem, fuelTypeOpt.get(), false);

        player.inventoryMenu.broadcastChanges();
        sendSync(player, false, idx, feedback);
    }

    private static String executeAction(
            ServerPlayer player,
            Action action,
            LanternControlPayload payload,
            EquippedSlot equippedSlot,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            boolean pedestalPermanentCore
    ) {
        String result = switch (action) {
            case TOGGLE_POWER -> handleTogglePower(player, lanternStack, lanternItem, pedestalPermanentCore);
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
            case TOGGLE_VERDANT_GROWTH -> handleToggleVerdantFeature(player, lanternStack, lanternItem, 0);
            case TOGGLE_VERDANT_SATIATION -> handleToggleVerdantFeature(player, lanternStack, lanternItem, 1);
            case TOGGLE_VERDANT_HARVEST -> handleToggleVerdantFeature(player, lanternStack, lanternItem, 2);
            case TOGGLE_VERDANT_TRAMPLE -> handleToggleVerdantFeature(player, lanternStack, lanternItem, 3);
            case SET_VERDANT_RADIUS -> handleSetVerdantRadius(lanternStack, lanternItem, payload.arg1());
            case CLEAR_VERDANT_CHEST -> handleClearVerdantChest(player, lanternStack, lanternItem);
            default -> "";
        };
        if (action == Action.ADD_ONE || action == Action.FILL_MAX || action == Action.REPLACE_FUEL
                || action == Action.UPGRADE_DOMAIN || action == Action.ADD_POTION_SLOT) {
            EtherloomTriggers.checkLanternAdvancements(player, equippedSlot.get());
        }
        return result;
    }

    private static String handleTogglePower(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            boolean pedestalPermanentCore
    ) {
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
            playSound(player, next ? EtherloomSounds.LANTERN_IGNITE.get() : EtherloomSounds.LANTERN_EXTINGUISH.get(), 0.72f, next ? 1.08f : 1.0f);
            return next ? "gui.etherloom.lantern.feedback.lit" : "gui.etherloom.lantern.feedback.extinguished";
        }
        boolean allowEmptyToggle = pedestalPermanentCore
                || (lanternItem.isOmniLantern() && DomainLanternItem.getUpgradeData(lanternStack).skyInstalled());
        if (!data.hasFuel() && !allowEmptyToggle) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
            return "gui.etherloom.lantern.feedback.no_fuel";
        }
        boolean next = !data.enabled();
        DomainLanternItem.setFuelData(lanternStack, allowEmptyToggle ? data.withEnabledForce(next) : data.withEnabled(next));
        playSound(player, next ? EtherloomSounds.LANTERN_IGNITE.get() : EtherloomSounds.LANTERN_EXTINGUISH.get(), 0.72f, next ? 1.02f : 1.0f);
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
        LanternFuelComponent initialData = DomainLanternItem.getFuelData(lanternStack);

        boolean prefersBackpack = preferredInvSlot <= BACKPACK_SLOT_BASE && initialData.backpackLink();
        ItemStack selectedBackpackSample = prefersBackpack
                ? resolveBackpackFuelSample(player, preferredInvSlot, lanternItem, fuelType)
                : ItemStack.EMPTY;

        // For normal lanterns (excluding Omni, Potion & Verdant), check if the player selected a DIFFERENT base fuel
        if (!lanternItem.isOmniLantern() && !lanternItem.isPotionLantern() && !lanternItem.isVerdantLantern()) {
            ItemStack preferred = prefersBackpack
                    ? selectedBackpackSample
                    : getInventorySlot(player, preferredInvSlot);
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
                    ItemStack extractedFromBp = ItemStack.EMPTY;
                    if (prefersBackpack && !creative) {
                        final ItemStack sampleToTake = preferred;
                        Optional<ItemStack> ext = SophisticatedBackpackCompat.extractOneMatching(
                                player,
                                s -> ItemStack.isSameItemSameComponents(s, sampleToTake)
                        );
                        if (ext.isEmpty()) {
                            return "gui.etherloom.lantern.feedback.need_fuel";
                        }
                        extractedFromBp = ext.get();
                    }

                    ItemStack transformed = lanternStack.transmuteCopy(targetItem, 1);
                    DomainLanternItem.setFuelData(
                            transformed,
                            current.addFuel(targetFuel.id(), targetFuel.ticksPerIngredient(), targetFuel.maxFuelTicks())
                    );
                    if (!equippedSlot.set(transformed)) {
                        if (!extractedFromBp.isEmpty()) {
                            player.getInventory().placeItemBackInInventory(extractedFromBp);
                        }
                        return "gui.etherloom.lantern.feedback.slot_locked";
                    }
                    if (!creative && !prefersBackpack) {
                        preferred.shrink(1);
                    }
                    lanternStack = transformed;
                    lanternItem = targetItem;
                    fuelType = targetFuel;
                    addedCount++;
                    switchedType = true;
                    if (!fillMax) {
                        playSound(player, EtherloomSounds.LANTERN_TYPE_SWITCH.get(), 0.72f, 1.02f);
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

            ItemStack source = ItemStack.EMPTY;
            boolean pulledFromBackpack = false;

            // If user explicitly selected a synced Sophisticated Backpack fuel entry, draw from it first
            if (prefersBackpack && current.backpackLink() && !selectedBackpackSample.isEmpty()) {
                final ItemStack targetSample = selectedBackpackSample;
                final DomainLanternItem curItem = lanternItem;
                final LanternFuelType curFuelType = fuelType;
                final LanternFuelComponent curData = current;
                if (isMatchingForAdd(targetSample, curItem, curFuelType, curData)) {
                    if (creative) {
                        source = targetSample;
                        pulledFromBackpack = true;
                    } else {
                        Optional<ItemStack> extracted = SophisticatedBackpackCompat.extractOneMatching(
                                player,
                                candidate -> ItemStack.isSameItemSameComponents(candidate, targetSample)
                                        && isMatchingForAdd(candidate, curItem, curFuelType, curData)
                        );
                        if (extracted.isPresent()) {
                            source = extracted.get();
                            pulledFromBackpack = true;
                        }
                    }
                } else if (lanternItem.isOmniLantern() && current.hasFuel() && isDifferentOmniAmalgamStack(targetSample, current)) {
                    return addedCount > 0
                            ? "gui.etherloom.lantern.feedback.added"
                            : "gui.etherloom.lantern.feedback.clear_before_replace";
                }
            }

            // Standard player inventory lookup
            if (source.isEmpty()) {
                source = pickFuelStack(player, prefersBackpack ? -1 : preferredInvSlot, lanternItem, fuelType, current);
            }

            // General Sophisticated Backpack fallback whenever backpackLink is installed
            if (source.isEmpty() && current.backpackLink()) {
                final DomainLanternItem curItem = lanternItem;
                final LanternFuelType curFuelType = fuelType;
                final LanternFuelComponent curData = current;
                if (creative) {
                    List<SophisticatedBackpackCompat.AggregatedStack> bpMatches =
                            SophisticatedBackpackCompat.collectAggregatedMatching(
                                    player,
                                    candidate -> isMatchingForAdd(candidate, curItem, curFuelType, curData)
                            );
                    if (!bpMatches.isEmpty()) {
                        source = bpMatches.getFirst().sample();
                        pulledFromBackpack = true;
                    }
                } else {
                    Optional<ItemStack> extracted = SophisticatedBackpackCompat.extractOneMatching(
                            player,
                            candidate -> isMatchingForAdd(candidate, curItem, curFuelType, curData)
                    );
                    if (extracted.isPresent()) {
                        source = extracted.get();
                        pulledFromBackpack = true;
                    }
                }
            }

            if (source.isEmpty()) {
                if (lanternItem.isOmniLantern() && current.hasFuel()
                        && (isDifferentOmniAmalgamInSlot(player, preferredInvSlot, current)
                                || (prefersBackpack && isDifferentOmniAmalgamStack(selectedBackpackSample, current)))) {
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
                    if (pulledFromBackpack && !creative) {
                        player.getInventory().placeItemBackInInventory(source);
                    }
                    break;
                }
                if (current.hasFuel() && !current.activeEffects().equals(amalgam.effects())) {
                    if (pulledFromBackpack && !creative) {
                        player.getInventory().placeItemBackInInventory(source);
                    }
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
                playSound(player, EtherloomSounds.LANTERN_TYPE_SWITCH.get(), 0.72f, 1.02f);
                return "gui.etherloom.lantern.feedback.type_switched";
            }
            playSound(player, EtherloomSounds.LANTERN_REFUEL.get(), 0.7f, 1.04f);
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

        boolean creative = player.getAbilities().instabuild;
        boolean fromBackpack = selectedInvSlot <= BACKPACK_SLOT_BASE && current.backpackLink();
        ItemStack candidate = fromBackpack
                ? resolveBackpackFuelSample(player, selectedInvSlot, lanternItem, fuelType)
                : getInventorySlot(player, selectedInvSlot);
        if (candidate.isEmpty() || !isStrictlyCompatibleFuel(candidate, lanternItem, fuelType)) {
            return "gui.etherloom.lantern.feedback.select_fuel_first";
        }

        if (lanternItem.isOmniLantern()) {
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(candidate);
            if (!amalgam.isValid()) {
                return "gui.etherloom.lantern.feedback.select_fuel_first";
            }
            if (fromBackpack && !creative) {
                final ItemStack targetSample = candidate;
                if (SophisticatedBackpackCompat.extractOneMatching(player, s -> ItemStack.isSameItemSameComponents(s, targetSample)).isEmpty()) {
                    return "gui.etherloom.lantern.feedback.need_fuel";
                }
            }
            LanternFuelComponent replaced = current.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuelType.maxFuelTicks());
            DomainLanternItem.setFuelData(lanternStack, replaced);
            if (!creative && !fromBackpack) {
                candidate.shrink(1);
            }
            playSound(player, EtherloomSounds.LANTERN_TYPE_SWITCH.get(), 0.72f, 1.0f);
            return "gui.etherloom.lantern.feedback.replaced";
        }

        if (lanternItem.isPotionLantern() || lanternItem.isVerdantLantern()) {
            if (fromBackpack && !creative) {
                final ItemStack targetSample = candidate;
                if (SophisticatedBackpackCompat.extractOneMatching(player, s -> ItemStack.isSameItemSameComponents(s, targetSample)).isEmpty()) {
                    return "gui.etherloom.lantern.feedback.need_fuel";
                }
            }
            LanternFuelComponent replaced = current.addFuel(fuelType.id(), fuelType.ticksPerIngredient(), fuelType.maxFuelTicks());
            DomainLanternItem.setFuelData(lanternStack, replaced);
            if (!creative && !fromBackpack) {
                candidate.shrink(1);
            }
            playSound(player, EtherloomSounds.LANTERN_REFUEL.get(), 0.7f, 1.04f);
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

        ItemStack extractedFromBp = ItemStack.EMPTY;
        if (fromBackpack && !creative) {
            final ItemStack targetSample = candidate;
            Optional<ItemStack> ext = SophisticatedBackpackCompat.extractOneMatching(
                    player,
                    s -> ItemStack.isSameItemSameComponents(s, targetSample)
            );
            if (ext.isEmpty()) {
                return "gui.etherloom.lantern.feedback.need_fuel";
            }
            extractedFromBp = ext.get();
        }

        boolean changedType = targetItem != lanternItem;
        LanternFuelComponent replaced = current.addFuel(targetFuel.id(), targetFuel.ticksPerIngredient(), targetFuel.maxFuelTicks());
        if (changedType) {
            ItemStack transformed = lanternStack.transmuteCopy(targetItem, 1);
            DomainLanternItem.setFuelData(transformed, replaced);
            if (!equippedSlot.set(transformed)) {
                if (!extractedFromBp.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(extractedFromBp);
                }
                return "gui.etherloom.lantern.feedback.slot_locked";
            }
        } else {
            DomainLanternItem.setFuelData(lanternStack, replaced);
        }

        if (!creative && !fromBackpack) {
            candidate.shrink(1);
        }

        playSound(player, changedType ? EtherloomSounds.LANTERN_TYPE_SWITCH.get() : EtherloomSounds.LANTERN_REFUEL.get(), 0.72f, 1.02f);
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
            playSound(player, EtherloomSounds.LANTERN_REFUEL.get(), 0.65f, 0.82f);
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
        playSound(player, EtherloomSounds.LANTERN_REFUEL.get(), 0.65f, 0.82f);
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
        playSound(player, EtherloomSounds.LANTERN_EXTINGUISH.get(), 0.68f, 0.92f);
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
            playSound(player, EtherloomSounds.LANTERN_UPGRADE.get(), 0.72f, 1.04f);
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
            playSound(player, EtherloomSounds.LANTERN_UPGRADE.get(), 0.72f, 1.0f);
            return "gui.etherloom.lantern.feedback.upgraded";
        }

        if (domainId == DOMAIN_VERDANT) {
            if (!lanternItem.hasVerdantModule(lanternStack)) {
                return "";
            }
            LanternVerdantComponent current = DomainLanternItem.getVerdantData(lanternStack);
            if (current.level() >= LanternVerdantComponent.MAX_LEVEL) {
                return "gui.etherloom.lantern.feedback.max_level";
            }
            Item requiredItem = getUpgradeItem(DOMAIN_VERDANT);
            int requiredCount = getUpgradeCost(current.level());
            if (!player.getAbilities().instabuild) {
                if (countItemInInventory(player, requiredItem) < requiredCount) {
                    playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
                    return "gui.etherloom.lantern.feedback.missing_upgrade_mat";
                }
                consumeItemFromInventory(player, requiredItem, requiredCount);
            }
            DomainLanternItem.setVerdantData(lanternStack, current.upgrade());
            playSound(player, EtherloomSounds.LANTERN_UPGRADE.get(), 0.72f, 1.05f);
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
        playSound(player, EtherloomSounds.LANTERN_UPGRADE.get(), 0.72f, 1.0f);
        return "gui.etherloom.lantern.feedback.upgraded";
    }

    private static String handleToggleAmbientParticles(ServerPlayer player, ItemStack lanternStack) {
        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        boolean next = !data.ambientParticles();
        DomainLanternItem.setFuelData(lanternStack, data.withAmbientParticles(next));
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, next ? 1.12f : 0.92f);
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
        if ("verdant".equals(effectId) && !DomainLanternItem.getVerdantData(lanternStack).installed()) {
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
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, nowEnabled ? 1.12f : 0.92f);
        return nowEnabled
                ? "gui.etherloom.lantern.feedback.effect_on"
                : "gui.etherloom.lantern.feedback.effect_off";
    }

    private static String handleSetSkyOverflowFallback(ServerPlayer player, boolean allow) {
        LanternDomainTicker.setPlayerSkyOverflowFallback(player.getUUID(), allow);
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, allow ? 1.12f : 0.92f);
        return "";
    }

    private static String handleSetSkyLastQuarterPriority(ServerPlayer player, String priority) {
        LanternDomainTicker.setPlayerSkyLastQuarterPriority(player.getUUID(), priority);
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, 1.06f);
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
            playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, next ? 1.12f : 0.92f);
            return next ? "gui.etherloom.lantern.feedback.effect_on" : "gui.etherloom.lantern.feedback.effect_off";
        } else {
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(lanternStack);
            if (!u.isPotionEnemyUnlocked()) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                return "gui.etherloom.potion.feedback.enemy_locked";
            }
            boolean next = !current.enemyModuleEnabled();
            DomainLanternItem.setPotionData(lanternStack, current.withEnemyModuleEnabled(next));
            playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, next ? 1.12f : 0.92f);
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
                playSound(player, EtherloomSounds.POTION_INSERT.get(), 0.72f, 1.14f);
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
        playSound(player, EtherloomSounds.POTION_INSERT.get(), 0.72f, 1.0f);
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

        playSound(player, EtherloomSounds.POTION_INSERT.get(), 0.6f, 0.8f);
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
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, nowEnabled ? 1.12f : 0.92f);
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

    private static String handleToggleVerdantFeature(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            int featureIdx
    ) {
        if (!lanternItem.hasVerdantModule(lanternStack)) {
            return "";
        }
        LanternVerdantComponent cur = DomainLanternItem.getVerdantData(lanternStack);
        if (featureIdx == 2 && !cur.isAutoHarvestUnlocked()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.verdant.feedback.harvest_locked";
        }
        LanternVerdantComponent next = switch (featureIdx) {
            case 0 -> cur.withGrowthEnabled(!cur.growthEnabled());
            case 1 -> cur.withSatiationEnabled(!cur.satiationEnabled());
            case 2 -> cur.withAutoHarvestEnabled(!cur.autoHarvestEnabled());
            default -> cur.withPreventTrample(!cur.preventTrample());
        };
        boolean enabled = switch (featureIdx) {
            case 0 -> next.growthEnabled();
            case 1 -> next.satiationEnabled();
            case 2 -> next.autoHarvestEnabled();
            default -> next.preventTrample();
        };
        DomainLanternItem.setVerdantData(lanternStack, next);
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, enabled ? 1.12f : 0.92f);
        return enabled ? "gui.etherloom.lantern.feedback.effect_on" : "gui.etherloom.lantern.feedback.effect_off";
    }

    private static String handleSetVerdantRadius(ItemStack lanternStack, DomainLanternItem lanternItem, int radius) {
        if (!lanternItem.hasVerdantModule(lanternStack)) {
            return "";
        }
        LanternVerdantComponent cur = DomainLanternItem.getVerdantData(lanternStack);
        DomainLanternItem.setVerdantData(lanternStack, cur.withRadius(radius));
        return "";
    }

    private static String handleClearVerdantChest(ServerPlayer player, ItemStack lanternStack, DomainLanternItem lanternItem) {
        if (!lanternItem.hasVerdantModule(lanternStack)) {
            return "";
        }
        LanternVerdantComponent cur = DomainLanternItem.getVerdantData(lanternStack);
        if (!cur.hasBoundChest()) {
            return "";
        }
        DomainLanternItem.setVerdantData(lanternStack, cur.clearBoundChest());
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, 0.92f);
        return "gui.etherloom.verdant.feedback.chest_cleared";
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
        return isDifferentOmniAmalgamStack(getInventorySlot(player, slot), current);
    }

    private static boolean isDifferentOmniAmalgamStack(ItemStack stack, LanternFuelComponent current) {
        if (stack.isEmpty() || !(stack.getItem() instanceof EtherAmalgamItem)) {
            return false;
        }
        EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(stack);
        return amalgam.isValid() && !current.activeEffects().equals(amalgam.effects());
    }

    private static ItemStack resolveBackpackFuelSample(
            ServerPlayer player,
            int virtualSlot,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType
    ) {
        if (virtualSlot > BACKPACK_SLOT_BASE) {
            return ItemStack.EMPTY;
        }
        int bpIdx = BACKPACK_SLOT_BASE - virtualSlot;
        List<SophisticatedBackpackCompat.AggregatedStack> entries = SophisticatedBackpackCompat.collectAggregatedMatching(
                player,
                candidate -> isStrictlyCompatibleFuel(candidate, lanternItem, fuelType)
        );
        if (bpIdx < 0 || bpIdx >= entries.size()) {
            return ItemStack.EMPTY;
        }
        return entries.get(bpIdx).sample();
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
        if (lanternItem.isPotionLantern() || lanternItem.isVerdantLantern()) {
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
        LanternGuiSyncPayload.BackpackSyncData backpackSync = copies.isEmpty()
                ? LanternGuiSyncPayload.BackpackSyncData.EMPTY
                : buildBackpackSync(player, copies.get(clamped));
        PacketDistributor.sendToPlayer(player, new LanternGuiSyncPayload(
                openIfClosed, clamped, copies, feedbackKey, backpackSync, Optional.empty()
        ));
    }

    private static void sendPedestalSync(
            ServerPlayer player,
            BlockPos pedestalPos,
            LanternPedestalBlockEntity be,
            boolean openIfClosed,
            String feedbackKey
    ) {
        ItemStack copy = be.getLantern().copy();
        List<ItemStack> single = copy.isEmpty() ? List.of() : List.of(copy);
        LanternGuiSyncPayload.BackpackSyncData backpackSync = copy.isEmpty()
                ? LanternGuiSyncPayload.BackpackSyncData.EMPTY
                : buildBackpackSync(player, copy);
        PacketDistributor.sendToPlayer(player, new LanternGuiSyncPayload(
                openIfClosed, 0, single, feedbackKey, backpackSync, Optional.of(pedestalPos)
        ));
    }

    private static LanternGuiSyncPayload.BackpackSyncData buildBackpackSync(ServerPlayer player, ItemStack selectedLantern) {
        if (!(selectedLantern.getItem() instanceof DomainLanternItem lanternItem)) {
            return LanternGuiSyncPayload.BackpackSyncData.EMPTY;
        }
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(selectedLantern);
        if (!fuelData.backpackLink() || !SophisticatedBackpackCompat.isLoaded()) {
            return LanternGuiSyncPayload.BackpackSyncData.EMPTY;
        }

        List<LanternGuiSyncPayload.BackpackFuelEntry> syncedFuels = List.of();
        if (!lanternItem.isSkyLantern()) {
            Optional<LanternFuelType> fuelTypeOpt = lanternItem.getBoundFuelType();
            if (fuelTypeOpt.isPresent()) {
                LanternFuelType fuelType = fuelTypeOpt.get();
                List<SophisticatedBackpackCompat.AggregatedStack> matches =
                        SophisticatedBackpackCompat.collectAggregatedMatching(
                                player,
                                candidate -> isStrictlyCompatibleFuel(candidate, lanternItem, fuelType)
                        );
                if (!matches.isEmpty()) {
                    syncedFuels = matches.stream()
                            .map(e -> new LanternGuiSyncPayload.BackpackFuelEntry(e.sample(), e.count()))
                            .toList();
                }
            }
        }

        int feathers = 0;
        int compressedFeathers = 0;
        if (lanternItem.hasSkyFlightModule(selectedLantern)) {
            feathers = SophisticatedBackpackCompat.countMatching(player, s -> s.is(Items.FEATHER));
            compressedFeathers = SophisticatedBackpackCompat.countMatching(player, s -> s.is(LanternItems.COMPRESSED_FEATHER.get()));
        }

        return new LanternGuiSyncPayload.BackpackSyncData(syncedFuels, feathers, compressedFeathers);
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
        TOGGLE_POTION_SLOT(24),
        TOGGLE_VERDANT_GROWTH(25),
        TOGGLE_VERDANT_SATIATION(26),
        TOGGLE_VERDANT_HARVEST(27),
        SET_VERDANT_RADIUS(28),
        CLEAR_VERDANT_CHEST(29),
        TOGGLE_VERDANT_TRAMPLE(30);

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
