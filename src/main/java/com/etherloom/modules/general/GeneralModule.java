package com.etherloom.modules.general;

import com.etherloom.core.compat.CuriosTotemSlotCompat;
import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Core/general module that owns shared crafting components, ores, ingots,
 * and the "General" creative inventory tab.
 */
public final class GeneralModule implements ModModule {

    public static final String TAB_ID = "general";

    @Override
    public String id() {
        return "general";
    }

    @Override
    public void register(IEventBus modEventBus) {
        GeneralComponents.register(modEventBus);
        GeneralBlocks.register(modEventBus);
        GeneralItems.register(modEventBus);
    }

    @Override
    public void registerGameEvents(IEventBus gameEventBus) {
        SoulstoneCharmHandler.registerGameEvents(gameEventBus);
        CuriosTotemSlotCompat.registerGameEvents(gameEventBus);
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        tabManager.defineTab(TAB_ID, () -> new ItemStack(GeneralItems.PRISM_CORE.get()));
        tabManager.addItems(
                TAB_ID,
                GeneralItems.PRISM_CORE,
                GeneralItems.ASTRAL_ORE,
                GeneralItems.DEEPSLATE_ASTRAL_ORE,
                GeneralItems.RAW_ASTRAL_CRYSTAL,
                GeneralItems.ASTRAL_INGOT,
                GeneralItems.EMBER_ORE,
                GeneralItems.DEEPSLATE_EMBER_ORE,
                GeneralItems.RAW_EMBER_ORE,
                GeneralItems.EMBER_INGOT,
                GeneralItems.SOULSTONE_ORE,
                GeneralItems.DEEPSLATE_SOULSTONE_ORE,
                GeneralItems.RAW_SOULSTONE,
                GeneralItems.SOULSTONE_INGOT,
                GeneralItems.SKY_ORE,
                GeneralItems.DEEPSLATE_SKY_ORE,
                GeneralItems.RAW_SKY_CRYSTAL,
                GeneralItems.SKY_INGOT,
                GeneralItems.SOULSTONE_CHARM
        );
        tabManager.addStack(TAB_ID, SoulstoneCharmItem::createChargedStack);
    }
}
