package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.weaving.network.LawShuttleBackpackSyncPayload;
import com.etherloom.modules.weaving.network.LawShuttleControlPayload;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * Registers Forge 1.20.1 SimpleChannel messages for Lantern, Pedestal, Config, and Law Weaving modules.
 */
public final class LanternNetwork {

    private static final String PROTOCOL = "10";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ModConstants.id("main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );

    private static boolean registered = false;

    private LanternNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EventPriority.NORMAL, false, FMLCommonSetupEvent.class, event -> registerMessages());
    }

    private static synchronized void registerMessages() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;

        CHANNEL.registerMessage(id++, OpenLanternGuiPayload.class,
                OpenLanternGuiPayload::encode, OpenLanternGuiPayload::decode,
                OpenLanternGuiPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, ToggleLanternPayload.class,
                ToggleLanternPayload::encode, ToggleLanternPayload::decode,
                ToggleLanternPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, LanternControlPayload.class,
                LanternControlPayload::encode, LanternControlPayload::decode,
                LanternControlPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, LanternGuiSyncPayload.class,
                LanternGuiSyncPayload::encode, LanternGuiSyncPayload::decode,
                LanternGuiSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, PedestalControlPayload.class,
                PedestalControlPayload::encode, PedestalControlPayload::decode,
                PedestalControlPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, PedestalGuiSyncPayload.class,
                PedestalGuiSyncPayload::encode, PedestalGuiSyncPayload::decode,
                PedestalGuiSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, SoulstoneCharmActivatePayload.class,
                SoulstoneCharmActivatePayload::encode, SoulstoneCharmActivatePayload::decode,
                SoulstoneCharmActivatePayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, LawWeaveBlockSyncPayload.class,
                LawWeaveBlockSyncPayload::encode, LawWeaveBlockSyncPayload::decode,
                LawWeaveBlockSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, LawWeaveChunkSyncPayload.class,
                LawWeaveChunkSyncPayload::encode, LawWeaveChunkSyncPayload::decode,
                LawWeaveChunkSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, LawShuttleControlPayload.class,
                LawShuttleControlPayload::encode, LawShuttleControlPayload::decode,
                LawShuttleControlPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, LawShuttleBackpackSyncPayload.class,
                LawShuttleBackpackSyncPayload::encode, LawShuttleBackpackSyncPayload::decode,
                LawShuttleBackpackSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, ServerConfigSyncPayload.class,
                ServerConfigSyncPayload::encode, ServerConfigSyncPayload::decode,
                ServerConfigSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, SkyChargePrefsSyncPayload.class,
                SkyChargePrefsSyncPayload::encode, SkyChargePrefsSyncPayload::decode,
                SkyChargePrefsSyncPayload::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendToServer(Object msg) {
        CHANNEL.sendToServer(msg);
    }

    public static void sendToPlayer(ServerPlayer player, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    public static void sendToAllPlayers(Object msg) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), msg);
    }
}
