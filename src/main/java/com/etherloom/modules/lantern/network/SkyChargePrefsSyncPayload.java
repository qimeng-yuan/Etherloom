package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record SkyChargePrefsSyncPayload(
        boolean allowCompressedOverflowFallback,
        String lastQuarterPriority
) {

    public static void encode(SkyChargePrefsSyncPayload msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.allowCompressedOverflowFallback());
        buf.writeUtf(msg.lastQuarterPriority() == null ? "" : msg.lastQuarterPriority(), 64);
    }

    public static SkyChargePrefsSyncPayload decode(FriendlyByteBuf buf) {
        return new SkyChargePrefsSyncPayload(buf.readBoolean(), buf.readUtf(64));
    }

    public static void handle(SkyChargePrefsSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer serverPlayer = ctx.getSender();
            if (serverPlayer != null) {
                LanternDomainTicker.setPlayerSkyChargePrefs(
                        serverPlayer.getUUID(),
                        payload.allowCompressedOverflowFallback(),
                        payload.lastQuarterPriority()
                );
            }
        });
        ctx.setPacketHandled(true);
    }
}
