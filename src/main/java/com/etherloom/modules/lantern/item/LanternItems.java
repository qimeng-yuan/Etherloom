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

    /**
     * Unattuned blank lantern frame — cannot be fueled directly.
     */
    public static final Item DOMAIN_LANTERN = register(
            "domain_lantern",
            new BaseLanternItem(new Item.Settings().maxCount(1))
    );

    public static final DomainLanternItem SOUL_DOMAIN_LANTERN = register(
            "soul_domain_lantern",
            new DomainLanternItem("soul", new Item.Settings()
                    .maxCount(1)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    public static final DomainLanternItem AMETHYST_DOMAIN_LANTERN = register(
            "amethyst_domain_lantern",
            new DomainLanternItem("amethyst", new Item.Settings()
                    .maxCount(1)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    public static final DomainLanternItem BLAZE_DOMAIN_LANTERN = register(
            "blaze_domain_lantern",
            new DomainLanternItem("blaze", new Item.Settings()
                    .maxCount(1)
                    .component(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY))
    );

    public static final DomainLanternItem OMNI_DOMAIN_LANTERN = register(
            "omni_domain_lantern",
            new DomainLanternItem("omni", new Item.Settings()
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

    private static <T extends Item> T register(String name, T item) {
        return Registry.register(Registries.ITEM, ModConstants.id(name), item);
    }

    public static void initialize() {
        ModConstants.LOGGER.debug("[Etherloom] Registered lantern items.");
    }
}
