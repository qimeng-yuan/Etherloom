package com.etherloom;

import com.etherloom.core.ModConstants;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Main Forge 1.20.1 entrypoint for Etherloom.
 */
@Mod(ModConstants.MOD_ID)
public final class EtherloomMod {

    private static final CreativeTabManager CREATIVE_TAB_MANAGER = new CreativeTabManager();

    public EtherloomMod() {
        ModConstants.LOGGER.info("[Etherloom] Starting multi-module Forge 1.20.1 initialization...");

        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        IEventBus gameEventBus = MinecraftForge.EVENT_BUS;

        // 1. Register configuration and initialize shared core services
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, EtherloomConfig.SPEC);
        EtherloomSounds.register(modEventBus);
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

        ModConstants.LOGGER.info("[Etherloom] Forge 1.20.1 initialization complete.");
    }

    public static CreativeTabManager getCreativeTabManager() {
        return CREATIVE_TAB_MANAGER;
    }
}
