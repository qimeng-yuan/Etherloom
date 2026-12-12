package com.etherloom.modules.lantern;

import com.etherloom.core.ClientModModule;
import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.client.item.ModelPredicateProviderRegistry;
import net.minecraft.item.Item;

/**
 * Client-side registrations for the Lantern &amp; Light Domain module.
 * Registers model predicates so both standard and Omni lanterns visually reflect their fuel state.
 */
public final class LanternClientModule implements ClientModModule {

    @Override
    public String id() {
        return "lantern";
    }

    @Override
    public void onInitializeClient() {
        registerLanternPredicates(LanternItems.DOMAIN_LANTERN);
        registerLanternPredicates(LanternItems.OMNI_DOMAIN_LANTERN);
    }

    private static void registerLanternPredicates(Item lanternItem) {
        // Exposes fuel visual state in [0.0, 1.0]: 0.0 = empty, 0.1 = soul, 0.2 = amethyst, 0.3 = blaze, 0.4 = omni
        ModelPredicateProviderRegistry.register(
                lanternItem,
                ModConstants.id("fuel_type"),
                (stack, world, entity, seed) -> {
                    LanternFuelComponent data = DomainLanternItem.getFuelData(stack);
                    if (!data.hasFuel()) {
                        return 0.0f;
                    }
                    return LanternFuelRegistry.findById(data.fuelId())
                            .map(fuel -> fuel.modelIndex() * 0.1f)
                            .orElse(0.0f);
                }
        );

        // Exposes active/lit state: 1.0 when active, 0.0 otherwise
        ModelPredicateProviderRegistry.register(
                lanternItem,
                ModConstants.id("lit"),
                (stack, world, entity, seed) -> DomainLanternItem.isActiveLantern(stack) ? 1.0f : 0.0f
        );
    }
}
