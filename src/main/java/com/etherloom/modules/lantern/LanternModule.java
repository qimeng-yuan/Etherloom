package com.etherloom.modules.lantern;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.network.LanternNetwork;
import com.etherloom.modules.lantern.recipe.LanternRecipes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;

/**
 * Feature module #1: Lanterns &amp; Light Domains (提灯与光域).
 * Owns its own dedicated Creative Mode inventory tab ("lanterns").
 */
public final class LanternModule implements ModModule {

    public static final String TAB_ID = "lanterns";

    @Override
    public String id() {
        return "lantern";
    }

    @Override
    public void register(IEventBus modEventBus) {
        LanternFuelRegistry.registerDefaults();
        LanternComponents.register(modEventBus);
        LanternItems.register(modEventBus);
        LanternRecipes.register(modEventBus);
        LanternNetwork.register(modEventBus);
    }

    @Override
    public void registerGameEvents(IEventBus gameEventBus) {
        LanternDomainTicker.registerGameEvents(gameEventBus);
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        tabManager.defineTab(TAB_ID, () -> DomainLanternItem.createPrefilledStack(
                LanternItems.SOUL_DOMAIN_LANTERN.get(), true, false
        ));

        // Blank unattuned base lantern
        tabManager.addItems(TAB_ID, LanternItems.DOMAIN_LANTERN);

        // Full-tank attuned lanterns (Soul, Amethyst, Blaze, Night Vision)
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.SOUL_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.AMETHYST_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.BLAZE_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.NIGHT_VISION_DOMAIN_LANTERN.get(), false, false));

        // Sky Flight Lantern (base + core-installed charged showcase)
        tabManager.addItems(TAB_ID, LanternItems.SKY_DOMAIN_LANTERN);
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.SKY_DOMAIN_LANTERN.get(), false, true));

        // Elixir / Potion Domain Lantern (empty + fueled showcase)
        tabManager.addItems(TAB_ID, LanternItems.POTION_DOMAIN_LANTERN);
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.POTION_DOMAIN_LANTERN.get(), false, false));

        // Omni-Domain Lantern (empty + full ALL-effects showcase stack)
        tabManager.addItems(TAB_ID, LanternItems.OMNI_DOMAIN_LANTERN);
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.OMNI_DOMAIN_LANTERN.get(), false, false));

        // Auto-Refuel Cores, specialized fuels, processed domain upgrade cores, and sample 4-effect Ether Amalgam
        tabManager.addItems(
                TAB_ID,
                LanternItems.AUTO_REFUEL_CORE,
                LanternItems.SKY_AUTO_REFUEL_CORE,
                LanternItems.COMPRESSED_FEATHER,
                LanternItems.ALCHEMY_FUEL,
                LanternItems.ASTRAL_UPGRADE_CORE,
                LanternItems.EMBER_UPGRADE_CORE,
                LanternItems.SOULSTONE_UPGRADE_CORE,
                LanternItems.SKY_UPGRADE_CORE,
                LanternItems.ELIXIR_VESSEL_CORE,
                LanternItems.ELIXIR_MIASMA_CORE
        );
        tabManager.addEntries(TAB_ID, output -> {
            if (ModList.get().isLoaded("sophisticatedbackpacks")) {
                output.accept(LanternItems.BACKPACK_FEED_MODULE.get());
            }
        });
        tabManager.addStack(TAB_ID, () -> EtherAmalgamItem.createStack(LanternFuelRegistry.allBaseFuelIds(), 46_800));
    }
}
