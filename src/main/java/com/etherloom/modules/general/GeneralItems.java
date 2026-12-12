package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Shared cross-module materials and utility items.
 */
public final class GeneralItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModConstants.MOD_ID);

    /**
     * Universal crafting core shared across multiple Etherloom modules.
     */
    public static final DeferredItem<Item> PRISM_CORE = ITEMS.registerSimpleItem("prism_core");

    private GeneralItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
