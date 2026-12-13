package com.etherloom.modules.lantern.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers NeoForge 1.21.1 custom payloads for the standalone Lantern GUI.
 */
public final class LanternNetwork {

    private LanternNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("3");

            registrar.playToServer(
                    OpenLanternGuiPayload.TYPE,
                    OpenLanternGuiPayload.STREAM_CODEC,
                    OpenLanternGuiPayload::handleOnServer
            );

            registrar.playToServer(
                    ToggleLanternPayload.TYPE,
                    ToggleLanternPayload.STREAM_CODEC,
                    ToggleLanternPayload::handleOnServer
            );

            registrar.playToServer(
                    LanternControlPayload.TYPE,
                    LanternControlPayload.STREAM_CODEC,
                    LanternControlPayload::handleOnServer
            );

            registrar.playToClient(
                    LanternGuiSyncPayload.TYPE,
                    LanternGuiSyncPayload.STREAM_CODEC,
                    LanternGuiSyncPayload::handleOnClient
            );
        });
    }
}
