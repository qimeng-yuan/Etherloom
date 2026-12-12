package com.etherloom;

import com.etherloom.core.ClientModuleManager;
import com.etherloom.modules.lantern.LanternClientModule;
import net.fabricmc.api.ClientModInitializer;

/**
 * Client entrypoint for Etherloom.
 */
public final class EtherloomClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientModuleManager.register(new LanternClientModule());
        ClientModuleManager.initializeAll();
    }
}
