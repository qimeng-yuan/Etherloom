package com.etherloom.modules.lantern;

import com.etherloom.core.ClientModModule;
import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.client.item.ModelPredicateProviderRegistry;
import net.minecraft.item.Item;

/**
 * Client-side registrations for the Lantern &amp; Light Domain module.
 */
public final class LanternClientModule implements ClientModModule {

    @Override
    public String id() {
        return "lantern";
    }

    @Override
    public void onInitializeClient() {
        registerLitPredicate(LanternItems.SOUL_DOMAIN_LANTERN);
        registerLitPredicate(LanternItems.AMETHYST_DOMAIN_LANTERN);
        registerLitPredicate(LanternItems.BLAZE_DOMAIN_LANTERN);
        registerLitPredicate(LanternItems.OMNI_DOMAIN_LANTERN);
    }

    private static void registerLitPredicate(Item lanternItem) {
        ModelPredicateProviderRegistry.register(
                lanternItem,
                ModConstants.id("lit"),
                (stack, world, entity, seed) -> DomainLanternItem.isActiveLantern(stack) ? 1.0f : 0.0f
        );
    }
}
