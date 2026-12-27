package com.etherloom.modules.weaving;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.weaving.recipe.WeavingRecipes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;

/**
 * Independent Law Weaving ("织法梭") module with its own Creative Mode tab.
 * Lets players extract block physical laws into Law Threads and graft them onto arbitrary blocks.
 */
public final class WeavingModule implements ModModule {

    public static final String TAB_ID = "weaving";

    @Override
    public String id() {
        return "weaving";
    }

    @Override
    public void register(IEventBus modEventBus) {
        WeavingComponents.register(modEventBus);
        WeavingBlocks.register(modEventBus);
        WeavingItems.register(modEventBus);
        WeavingRecipes.register(modEventBus);
    }

    @Override
    public void registerGameEvents(IEventBus gameEventBus) {
        LawWeaveManager.registerGameEvents(gameEventBus);
        CounterfeitEmeraldTradeHandler.registerGameEvents(gameEventBus);
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        tabManager.defineTab(TAB_ID, () -> new ItemStack(WeavingItems.LAW_SHUTTLE.get()));
        tabManager.addItems(
                TAB_ID,
                WeavingItems.LAW_SHUTTLE,
                WeavingItems.WEAVE_GOGGLES,
                WeavingItems.WEAVE_VEIL,
                WeavingItems.BLANK_LAW_THREAD,
                WeavingItems.BOUNCY_LAW_THREAD,
                WeavingItems.SLIPPERY_LAW_THREAD,
                WeavingItems.BLASTPROOF_LAW_THREAD,
                WeavingItems.GLOWING_LAW_THREAD,
                WeavingItems.THORNS_LAW_THREAD,
                WeavingItems.PHANTOM_LAW_THREAD,
                WeavingItems.CLIMBABLE_LAW_THREAD,
                WeavingItems.SPEEDY_LAW_THREAD,
                WeavingItems.STICKY_LAW_THREAD,
                WeavingItems.CUSHION_LAW_THREAD,
                WeavingItems.FIREPROOF_LAW_THREAD,
                WeavingItems.UPDRAFT_LAW_THREAD,
                WeavingItems.EMERALD_LAW_THREAD,
                WeavingItems.FAKE_EMERALD,
                WeavingItems.FAKE_EMERALD_BLOCK,
                WeavingItems.MONEY_HAMMER,
                WeavingItems.EMERALD_STRING,
                WeavingItems.EMERALD_FISHING_ROD
        );
    }
}
