package com.etherloom.core.advancement;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Etherloom's advancement criterion trigger and centralizes all advancement action IDs
 * and shared state checks.
 */
public final class EtherloomTriggers {

    public static final String LANTERN_AUTO_REFUEL = "lantern_auto_refuel";
    public static final String SKY_LANTERN_FLY = "sky_lantern_fly";
    public static final String POTION_LANTERN_BREW = "potion_lantern_brew";
    public static final String VERDANT_PEDESTAL_CHEST = "verdant_pedestal_chest";
    public static final String PEDESTAL_ETERNAL = "pedestal_eternal";
    public static final String OMNI_ALL_FOUR = "omni_all_four";
    public static final String SKY_PERMANENT = "sky_permanent";
    public static final String OMNI_MAXED = "omni_maxed";

    public static final String SOULSTONE_CHARM_SAVE = "soulstone_charm_save";

    public static final String LAW_EXTRACT = "law_extract";
    public static final String LAW_WEAVE = "law_weave";
    public static final String LAW_TRINITY = "law_trinity";
    public static final String LAW_STRIP = "law_strip";
    public static final String WEAVE_GOGGLES_FILTER = "weave_goggles_filter";
    public static final String WEAVE_VEIL_HIDE = "weave_veil_hide";
    public static final String PHYSICS_ENRAGED = "physics_enraged";

    public static final String FAKE_EMERALD_TRADE = "fake_emerald_trade";
    public static final String EMERALD_THREAD_WORN_OUT = "emerald_thread_worn_out";
    public static final String FAKE_EMERALD_CAUGHT = "fake_emerald_caught";
    public static final String MONEY_HAMMER_LUCKY = "money_hammer_lucky";
    public static final String MONEY_HAMMER_UNLUCKY = "money_hammer_unlucky";
    public static final String MONEY_HAMMER_KILL_LUCKY = "money_hammer_kill_lucky";
    public static final String MONEY_HAMMER_KILL_SURGE = "money_hammer_kill_surge";

    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS =
            DeferredRegister.create(Registries.TRIGGER_TYPE, ModConstants.MOD_ID);

    public static final DeferredHolder<CriterionTrigger<?>, EtherloomActionTrigger> ACTION =
            TRIGGERS.register("action", EtherloomActionTrigger::new);

    private EtherloomTriggers() {
    }

    public static void register(IEventBus modEventBus) {
        TRIGGERS.register(modEventBus);
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        gameEventBus.addListener(EtherloomTriggers::onItemCrafted);
    }

    public static void award(Player player, String actionId) {
        if (player instanceof ServerPlayer serverPlayer) {
            ACTION.get().trigger(serverPlayer, actionId);
        }
    }

    private static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        ItemStack crafted = event.getCrafting();
        if (crafted.getItem() instanceof DomainLanternItem) {
            checkLanternAdvancements(serverPlayer, crafted);
        }
    }

    /**
     * Checks all component-backed Domain Lantern milestones (auto-refuel, potion loaded + fueled,
     * Omni all-4 amalgam, permanent Sky flight, and fully maxed Omni Lantern).
     */
    public static void checkLanternAdvancements(ServerPlayer player, ItemStack stack) {
        if (player == null || stack.isEmpty() || !(stack.getItem() instanceof DomainLanternItem lanternItem)) {
            return;
        }
        LanternFuelComponent fuel = DomainLanternItem.getFuelData(stack);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(stack);
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(stack);

        if (fuel.autoRefuel()) {
            award(player, LANTERN_AUTO_REFUEL);
        }

        if (lanternItem.hasPotionModule(stack) && fuel.hasFuel()) {
            LanternPotionComponent potions = DomainLanternItem.getPotionData(stack);
            if (!potions.playerPotions().isEmpty() || !potions.enemyPotions().isEmpty()) {
                award(player, POTION_LANTERN_BREW);
            }
        }

        if (lanternItem.hasSkyFlightModule(stack) && upgrades.isSkyPermanent()) {
            award(player, SKY_PERMANENT);
        }

        if (lanternItem.isOmniLantern()) {
            if (fuel.hasFuel() && fuel.activeEffects().containsAll(LanternFuelRegistry.allBaseFuelIds())) {
                award(player, OMNI_ALL_FOUR);
            }
            if (isOmniFullyMaxed(upgrades, verdant)) {
                award(player, OMNI_MAXED);
            }
        }
    }

    public static boolean isOmniFullyMaxed(LanternUpgradeComponent u, LanternVerdantComponent v) {
        return u.skyInstalled()
                && u.potionInstalled()
                && v.installed()
                && u.amethystLevel() >= LanternUpgradeComponent.MAX_LEVEL
                && u.blazeLevel() >= LanternUpgradeComponent.MAX_LEVEL
                && u.soulLevel() >= LanternUpgradeComponent.MAX_LEVEL
                && u.skyLevel() >= LanternUpgradeComponent.SKY_MAX_LEVEL
                && u.potionPlayerLevel() >= LanternUpgradeComponent.MAX_LEVEL
                && u.potionEnemyLevel() >= LanternUpgradeComponent.MAX_LEVEL
                && v.level() >= LanternVerdantComponent.MAX_LEVEL;
    }
}
