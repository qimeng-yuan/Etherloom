package com.etherloom.modules.lantern.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers NeoForge 1.21.1 custom payloads for the Lantern GUI.
 */
public final class LanternNetwork {

    private LanternNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("1");

            registrar.playToServer(
                    OpenLanternGuiPayload.TYPE,
                    OpenLanternGuiPayload.STREAM_CODEC,
                    OpenLanternGuiPayload::handleOnServer
            );

            registrar.playToServer(
                    LanternActionPayload.TYPE,
                    LanternActionPayload.STREAM_CODEC,
                    LanternActionPayload::handleOnServer
            );

            registrar.playToClient(
                    LanternStateSyncPayload.TYPE,
                    LanternStateSyncPayload.STREAM_CODEC,
                    LanternStateSyncPayload::handleOnClient
            );
        });
    }
}
