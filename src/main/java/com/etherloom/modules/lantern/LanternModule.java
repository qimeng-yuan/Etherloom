package com.etherloom.modules.lantern;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.recipe.LanternRecipes;
import net.minecraft.item.ItemStack;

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
    public void onInitialize() {
        LanternComponents.initialize();
        LanternFuelRegistry.registerDefaults();
        LanternItems.initialize();
        LanternRecipes.initialize();
        LanternDomainTicker.initialize();
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        // Use a pre-fueled Soul lantern as the tab icon
        tabManager.defineTab(TAB_ID, () -> LanternFuelRegistry.findById("soul")
                .map(fuel -> DomainLanternItem.createPrefilledStack(fuel, true))
                .orElseGet(() -> new ItemStack(LanternItems.DOMAIN_LANTERN)));

        // Standard Domain Lantern (empty + pre-filled base variants)
        tabManager.addItems(TAB_ID, LanternItems.DOMAIN_LANTERN);
        for (LanternFuelType fuel : LanternFuelRegistry.standardFuels()) {
            tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(fuel, false));
        }

        // Special Omni-Domain Lantern (empty + pre-filled omni variant)
        tabManager.addItems(TAB_ID, LanternItems.OMNI_DOMAIN_LANTERN);
        for (LanternFuelType fuel : LanternFuelRegistry.omniFuels()) {
            tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(fuel, false));
        }

        // Lantern upgrade module & composite fuel
        tabManager.addItems(TAB_ID, LanternItems.AUTO_REFUEL_CORE, LanternItems.ETHER_AMALGAM);
    }
}
