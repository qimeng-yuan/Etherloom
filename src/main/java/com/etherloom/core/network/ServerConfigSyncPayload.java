package com.etherloom.core.network;

import com.etherloom.core.ModConstants;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload synchronizing server-authoritative gameplay configuration values to connected clients
 * so remote multiplayer clients stay aligned with server rules after login or command changes.
 */
public record ServerConfigSyncPayload(
        int upgradeCostLv1,
        int upgradeCostLv2,
        int upgradeCostLv3,
        int upgradeCostLv4,
        boolean amethystDetectUpgradeOres,
        boolean skyOverflowCompressedFallback,
        String skyLastQuarterPriority
) implements CustomPacketPayload {

    public static final Type<ServerConfigSyncPayload> TYPE = new Type<>(ModConstants.id("server_config_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigSyncPayload> STREAM_CODEC =
            StreamCodec.of(ServerConfigSyncPayload::encode, ServerConfigSyncPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, ServerConfigSyncPayload p) {
        buf.writeVarInt(p.upgradeCostLv1);
        buf.writeVarInt(p.upgradeCostLv2);
        buf.writeVarInt(p.upgradeCostLv3);
        buf.writeVarInt(p.upgradeCostLv4);
        buf.writeBoolean(p.amethystDetectUpgradeOres);
        buf.writeBoolean(p.skyOverflowCompressedFallback);
        buf.writeUtf(p.skyLastQuarterPriority, 64);
    }

    private static ServerConfigSyncPayload decode(RegistryFriendlyByteBuf buf) {
        return new ServerConfigSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readUtf(64)
        );
    }

    public static ServerConfigSyncPayload fromCurrentConfig() {
        return new ServerConfigSyncPayload(
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3),
                EtherloomConfig.isAmethystDetectUpgradeOres(),
                EtherloomConfig.isSkyOverflowCompressedFallback(),
                EtherloomConfig.getSkyLastQuarterPriority()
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
