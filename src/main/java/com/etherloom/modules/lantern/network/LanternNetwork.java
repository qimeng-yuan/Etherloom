package com.etherloom.modules.lantern.network;

import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.weaving.network.LawShuttleBackpackSyncPayload;
import com.etherloom.modules.weaving.network.LawShuttleControlPayload;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import com.etherloom.modules.weaving.network.WeaveVisionFilterNotifyPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers NeoForge 1.21.1 custom payloads for Lantern, Pedestal, and Law Weaving modules.
 */
public final class LanternNetwork {

    private LanternNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("11");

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

            registrar.playToServer(
                    PedestalControlPayload.TYPE,
                    PedestalControlPayload.STREAM_CODEC,
                    PedestalControlPayload::handleOnServer
            );

            registrar.playToClient(
                    PedestalGuiSyncPayload.TYPE,
                    PedestalGuiSyncPayload.STREAM_CODEC,
                    PedestalGuiSyncPayload::handleOnClient
            );

            registrar.playToClient(
                    SoulstoneCharmActivatePayload.TYPE,
                    SoulstoneCharmActivatePayload.STREAM_CODEC,
                    SoulstoneCharmActivatePayload::handleOnClient
            );

            registrar.playToClient(
                    LawWeaveBlockSyncPayload.TYPE,
                    LawWeaveBlockSyncPayload.STREAM_CODEC,
                    LawWeaveBlockSyncPayload::handleOnClient
            );

            registrar.playToClient(
                    LawWeaveChunkSyncPayload.TYPE,
                    LawWeaveChunkSyncPayload.STREAM_CODEC,
                    LawWeaveChunkSyncPayload::handleOnClient
            );

            registrar.playToServer(
                    LawShuttleControlPayload.TYPE,
                    LawShuttleControlPayload.STREAM_CODEC,
                    LawShuttleControlPayload::handleOnServer
            );

            registrar.playToClient(
                    LawShuttleBackpackSyncPayload.TYPE,
                    LawShuttleBackpackSyncPayload.STREAM_CODEC,
                    LawShuttleBackpackSyncPayload::handleOnClient
            );

            registrar.playToClient(
                    ServerConfigSyncPayload.TYPE,
                    ServerConfigSyncPayload.STREAM_CODEC,
                    ServerConfigSyncPayload::handleOnClient
            );

            registrar.playToServer(
                    SkyChargePrefsSyncPayload.TYPE,
                    SkyChargePrefsSyncPayload.STREAM_CODEC,
                    SkyChargePrefsSyncPayload::handleOnServer
            );

            registrar.playToServer(
                    WeaveVisionFilterNotifyPayload.TYPE,
                    WeaveVisionFilterNotifyPayload.STREAM_CODEC,
                    WeaveVisionFilterNotifyPayload::handleOnServer
            );
        });
    }
}
