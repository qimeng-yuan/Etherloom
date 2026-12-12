package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/**
 * Shared cross-module materials and utility items.
 */
public final class GeneralItems {

    /**
     * Universal crafting core shared across multiple Etherloom modules.
     */
    public static final Item PRISM_CORE = register("prism_core", new Item(new Item.Settings()));

    private GeneralItems() {
    }

    private static Item register(String name, Item item) {
        return Registry.register(Registries.ITEM, ModConstants.id(name), item);
    }

    public static void initialize() {
        ModConstants.LOGGER.debug("[Etherloom] Registered general module items.");
    }
}
