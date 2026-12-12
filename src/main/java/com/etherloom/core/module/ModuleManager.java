package com.etherloom.core.module;

import com.etherloom.core.ModConstants;
import com.etherloom.core.registry.CreativeTabManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Coordinates lifecycle initialization across all registered {@link ModModule}s.
 */
public final class ModuleManager {
    private static final List<ModModule> MODULES = new ArrayList<>();
    private static boolean initialized = false;

    private ModuleManager() {
    }

    public static void register(ModModule module) {
        if (initialized) {
            throw new IllegalStateException("Cannot register module '" + module.id() + "' after initialization.");
        }
        MODULES.add(module);
    }

    public static void initializeAll(CreativeTabManager tabManager) {
        if (initialized) {
            return;
        }
        initialized = true;

        for (ModModule module : MODULES) {
            ModConstants.LOGGER.info("[Etherloom] Initializing module: {}", module.id());
            module.onInitialize();
        }

        for (ModModule module : MODULES) {
            module.registerCreativeTabs(tabManager);
        }

        tabManager.registerAll();
    }

    public static List<ModModule> getModules() {
        return Collections.unmodifiableList(MODULES);
    }
}
