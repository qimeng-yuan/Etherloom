package com.etherloom.core.network;

import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import com.etherloom.modules.lantern.network.LanternNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C packet synchronizing server-authoritative gameplay rules (upgrade core costs and
 * Amethyst upgrade-ore detection) to connected clients after login or admin command changes.
 */
public record ServerConfigSyncPayload(
        int upgradeCostLv1,
        int upgradeCostLv2,
        int upgradeCostLv3,
        int upgradeCostLv4,
        boolean amethystDetectUpgradeOres
) {

    public static void encode(ServerConfigSyncPayload p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.upgradeCostLv1);
        buf.writeVarInt(p.upgradeCostLv2);
        buf.writeVarInt(p.upgradeCostLv3);
        buf.writeVarInt(p.upgradeCostLv4);
        buf.writeBoolean(p.amethystDetectUpgradeOres);
    }

    public static ServerConfigSyncPayload decode(FriendlyByteBuf buf) {
        return new ServerConfigSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean()
        );
    }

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
        LanternNetwork.sendToPlayer(player, fromCurrentConfig());
    }

    public static void broadcastAll() {
        LanternNetwork.sendToAllPlayers(fromCurrentConfig());
    }

    public static void handle(ServerConfigSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handleServerConfigSync(payload)));
        ctx.setPacketHandled(true);
    }
}
