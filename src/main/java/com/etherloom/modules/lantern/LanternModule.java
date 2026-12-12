package com.etherloom.modules.lantern;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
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
        LanternDomainTicker.initialize();
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        // Use a pre-fueled Soul lantern as the tab icon so it visually stands out
        tabManager.defineTab(TAB_ID, () -> LanternFuelRegistry.findById("soul")
                .map(fuel -> DomainLanternItem.createPrefilledStack(fuel, true))
                .orElseGet(() -> new ItemStack(LanternItems.DOMAIN_LANTERN)));

        // Empty lantern first
        tabManager.addItems(TAB_ID, LanternItems.DOMAIN_LANTERN);

        // One pre-filled lantern for every registered fuel type for easy Creative testing
        for (LanternFuelType fuel : LanternFuelRegistry.all()) {
            tabManager.addStack(TAB_ID, () -> DomainLanternItem.createPrefilledStack(fuel, false));
        }
    }
}
