package com.etherloom;

import com.etherloom.core.ModConstants;
import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.core.module.ModuleManager;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.modules.general.GeneralModule;
import com.etherloom.modules.lantern.LanternModule;
import net.fabricmc.api.ModInitializer;

/**
 * Main entrypoint for Etherloom (灵织万象).
 * <p>
 * To add a new theme/feature later:
 * <ol>
 *   <li>Create a new package under {@code com.etherloom.modules.<theme>}</li>
 *   <li>Implement {@link com.etherloom.core.module.ModModule} (with its own Creative Tab if desired)</li>
 *   <li>Register it below via {@link ModuleManager#register}</li>
 * </ol>
 */
public final class EtherloomMod implements ModInitializer {

    private static final CreativeTabManager CREATIVE_TAB_MANAGER = new CreativeTabManager();

    @Override
    public void onInitialize() {
        ModConstants.LOGGER.info("[Etherloom] Starting multi-module initialization...");

        // 1. Initialize shared core services
        AccessoryCompat.initialize();
        PlayerTickBus.initialize();

        // 2. Register feature modules (order determines Creative Mode tab order)
        ModuleManager.register(new GeneralModule());
        ModuleManager.register(new LanternModule());

        // 3. Initialize all modules and register all Creative Mode tabs
        ModuleManager.initializeAll(CREATIVE_TAB_MANAGER);

        ModConstants.LOGGER.info("[Etherloom] Initialization complete.");
    }

    public static CreativeTabManager getCreativeTabManager() {
        return CREATIVE_TAB_MANAGER;
    }
}
