package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload syncing an individual player's local Sky Lantern charging preferences
 * (last-25% priority and overflow compressed fallback) strictly to that player's own UUID on the server.
 */
public record SkyChargePrefsSyncPayload(
        boolean allowCompressedOverflowFallback,
        String lastQuarterPriority
) implements CustomPacketPayload {

    public static final Type<SkyChargePrefsSyncPayload> TYPE =
            new Type<>(ModConstants.id("sky_charge_prefs_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SkyChargePrefsSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL, SkyChargePrefsSyncPayload::allowCompressedOverflowFallback,
                    ByteBufCodecs.STRING_UTF8, SkyChargePrefsSyncPayload::lastQuarterPriority,
                    SkyChargePrefsSyncPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(SkyChargePrefsSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                LanternDomainTicker.setPlayerSkyChargePrefs(
                        serverPlayer.getUUID(),
                        payload.allowCompressedOverflowFallback(),
                        payload.lastQuarterPriority()
                );
            }
        });
    }
}
