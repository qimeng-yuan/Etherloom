package com.etherloom;

import com.etherloom.core.ModConstants;
import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.command.EtherloomCommands;
import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.event.PlayerTickBus;
import com.etherloom.core.module.ModuleManager;
import com.etherloom.core.registry.CreativeTabManager;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.general.GeneralModule;
import com.etherloom.modules.lantern.LanternModule;
import com.etherloom.modules.weaving.WeavingModule;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Main NeoForge entrypoint for Etherloom (灵织万象).
 * <p>
 * To add a new theme/feature later:
 * <ol>
 *   <li>Create a new package under {@code com.etherloom.modules.<theme>}</li>
 *   <li>Implement {@link com.etherloom.core.module.ModModule} (with its own Creative Tab if desired)</li>
 *   <li>Register it below via {@link ModuleManager#register}</li>
 * </ol>
 */
@Mod(ModConstants.MOD_ID)
public final class EtherloomMod {

    private static final CreativeTabManager CREATIVE_TAB_MANAGER = new CreativeTabManager();

    public EtherloomMod(IEventBus modEventBus, ModContainer modContainer) {
        ModConstants.LOGGER.info("[Etherloom] Starting multi-module NeoForge initialization...");

        IEventBus gameEventBus = NeoForge.EVENT_BUS;

        // 1. Register configuration and initialize shared core services
        modContainer.registerConfig(ModConfig.Type.COMMON, EtherloomConfig.SPEC);
        EtherloomSounds.register(modEventBus);
        EtherloomTriggers.register(modEventBus);
        EtherloomTriggers.registerGameEvents(gameEventBus);
        AccessoryCompat.initialize();
        SophisticatedBackpackCompat.initialize();
        PlayerTickBus.initialize(gameEventBus);
        EtherloomCommands.initialize(gameEventBus);

        // 2. Register feature modules (order determines Creative Mode tab order)
        ModuleManager.register(new GeneralModule());
        ModuleManager.register(new LanternModule());
        ModuleManager.register(new WeavingModule());

        // 3. Register DeferredRegisters, game events, and all Creative Mode tabs
        ModuleManager.initializeAll(modEventBus, gameEventBus, CREATIVE_TAB_MANAGER);

        ModConstants.LOGGER.info("[Etherloom] NeoForge initialization complete.");
    }

    public static CreativeTabManager getCreativeTabManager() {
        return CREATIVE_TAB_MANAGER;
    }
}
