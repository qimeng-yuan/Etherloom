package com.etherloom.modules.lantern.item;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Rarity;

/**
 * Registers all items belonging to the Lantern &amp; Light Domain module.
 */
public final class LanternItems {

    public static final Item DOMAIN_LANTERN = register(
            "domain_lantern",
            new DomainLanternItem(new Item.Settings()
                    .maxCount(1)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    public static final Item OMNI_DOMAIN_LANTERN = register(
            "omni_domain_lantern",
            new OmniDomainLanternItem(new Item.Settings()
                    .maxCount(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    public static final Item AUTO_REFUEL_CORE = register(
            "auto_refuel_core",
            new AutoRefuelCoreItem(new Item.Settings().maxCount(16).rarity(Rarity.UNCOMMON))
    );

    public static final Item ETHER_AMALGAM = register(
            "ether_amalgam",
            new EtherAmalgamItem(new Item.Settings().rarity(Rarity.UNCOMMON))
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
