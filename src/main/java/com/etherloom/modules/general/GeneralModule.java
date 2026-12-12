package com.etherloom.modules.general;

import com.etherloom.core.module.ModModule;
import com.etherloom.core.registry.CreativeTabManager;
import net.minecraft.item.ItemStack;

/**
 * Core/general module that owns shared crafting components and the
 * "General" creative inventory tab.
 */
public final class GeneralModule implements ModModule {

    public static final String TAB_ID = "general";

    @Override
    public String id() {
        return "general";
    }

    @Override
    public void onInitialize() {
        GeneralItems.initialize();
    }

    @Override
    public void registerCreativeTabs(CreativeTabManager tabManager) {
        tabManager.defineTab(TAB_ID, () -> new ItemStack(GeneralItems.PRISM_CORE));
        tabManager.addItems(TAB_ID, GeneralItems.PRISM_CORE);
    }
}
