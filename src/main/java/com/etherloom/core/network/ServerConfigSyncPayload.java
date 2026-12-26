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
 * S2C payload synchronizing server-authoritative gameplay rules (upgrade core costs,
 * Amethyst upgrade-ore detection, and Fake Emerald / Money Hammer probabilities)
 * to connected clients after login or admin command changes.
 */
public record ServerConfigSyncPayload(
        int upgradeCostLv1,
        int upgradeCostLv2,
        int upgradeCostLv3,
        int upgradeCostLv4,
        boolean amethystDetectUpgradeOres,
        double fakeEmeraldDetectionChance,
        double moneyHammerDiscountChance
) implements CustomPacketPayload {

    public static final Type<ServerConfigSyncPayload> TYPE = new Type<>(ModConstants.id("server_config_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.upgradeCostLv1());
                buf.writeVarInt(payload.upgradeCostLv2());
                buf.writeVarInt(payload.upgradeCostLv3());
                buf.writeVarInt(payload.upgradeCostLv4());
                buf.writeBoolean(payload.amethystDetectUpgradeOres());
                buf.writeDouble(payload.fakeEmeraldDetectionChance());
                buf.writeDouble(payload.moneyHammerDiscountChance());
            },
            buf -> new ServerConfigSyncPayload(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readDouble(),
                    buf.readDouble()
            )
    );

    public static ServerConfigSyncPayload fromCurrentConfig() {
        return new ServerConfigSyncPayload(
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3),
                EtherloomConfig.isAmethystDetectUpgradeOres(),
                EtherloomConfig.getFakeEmeraldDetectionChancePercent(),
                EtherloomConfig.getMoneyHammerDiscountChancePercent()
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
