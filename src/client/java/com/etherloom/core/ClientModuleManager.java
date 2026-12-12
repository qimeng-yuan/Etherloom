package com.etherloom.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates client-side initialization for all registered {@link ClientModModule}s.
 */
public final class ClientModuleManager {
    private static final List<ClientModModule> MODULES = new ArrayList<>();
    private static boolean initialized = false;

    private ClientModuleManager() {
    }

    public static void register(ClientModModule module) {
        if (initialized) {
            throw new IllegalStateException("Cannot register client module '" + module.id() + "' after init.");
        }
        MODULES.add(module);
    }

    public static void initializeAll() {
        if (initialized) {
            return;
        }
        initialized = true;

        for (ClientModModule module : MODULES) {
            ModConstants.LOGGER.info("[Etherloom] Initializing client module: {}", module.id());
            module.onInitializeClient();
        }
    }
}
