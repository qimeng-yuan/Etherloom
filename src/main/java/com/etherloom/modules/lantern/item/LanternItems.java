package com.etherloom.modules.lantern.item;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/**
 * Registers all items belonging to the Lantern & Light Domain module.
 */
public final class LanternItems {

    public static final Item DOMAIN_LANTERN = register(
            "domain_lantern",
            new DomainLanternItem(new Item.Settings()
                    .maxCount(1)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    private LanternItems() {
    }

    private static Item register(String name, Item item) {
        return Registry.register(Registries.ITEM, ModConstants.id(name), item);
    }

    public static void initialize() {
        ModConstants.LOGGER.debug("[Etherloom] Registered lantern items.");
    }
}
