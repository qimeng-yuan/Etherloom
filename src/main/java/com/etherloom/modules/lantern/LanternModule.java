package com.etherloom.modules.lantern;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.recipe.LanternRecipes;
import net.neoforged.bus.api.IEventBus;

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

        tabManager.addItems(TAB_ID, LanternItems.DOMAIN_LANTERN);

        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.SOUL_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.AMETHYST_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.BLAZE_DOMAIN_LANTERN.get(), false, false));
        tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(LanternItems.OMNI_DOMAIN_LANTERN.get(), false, false));

        tabManager.addItems(TAB_ID, LanternItems.AUTO_REFUEL_CORE, LanternItems.ETHER_AMALGAM);
    }
}
