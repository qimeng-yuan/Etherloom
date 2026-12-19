package com.etherloom.core.network;

import com.etherloom.core.ModConstants;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload synchronizing server-authoritative gameplay rules (upgrade core costs and
 * Amethyst upgrade-ore detection) to connected clients after login or admin command changes.
 */
public record ServerConfigSyncPayload(
        int upgradeCostLv1,
        int upgradeCostLv2,
        int upgradeCostLv3,
        int upgradeCostLv4,
        boolean amethystDetectUpgradeOres
) implements CustomPacketPayload {

    public static final Type<ServerConfigSyncPayload> TYPE = new Type<>(ModConstants.id("server_config_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, ServerConfigSyncPayload::upgradeCostLv1,
                    ByteBufCodecs.VAR_INT, ServerConfigSyncPayload::upgradeCostLv2,
                    ByteBufCodecs.VAR_INT, ServerConfigSyncPayload::upgradeCostLv3,
                    ByteBufCodecs.VAR_INT, ServerConfigSyncPayload::upgradeCostLv4,
                    ByteBufCodecs.BOOL, ServerConfigSyncPayload::amethystDetectUpgradeOres,
                    ServerConfigSyncPayload::new
            );

    public static ServerConfigSyncPayload fromCurrentConfig() {
        return new ServerConfigSyncPayload(
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3),
                EtherloomConfig.isAmethystDetectUpgradeOres()
        );
    }

    public static void sendToPlayer(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, fromCurrentConfig());
    }

    public static void broadcastAll() {
        PacketDistributor.sendToAllPlayers(fromCurrentConfig());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(ServerConfigSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleServerConfigSync(payload));
    }
}
