package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.modules.weaving.WeaveGogglesItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Lightweight C2S notification sent when a player customizes the client-side Weave Vision filter
 * so the server can validate Weave Goggles equipment and award the corresponding advancement.
 */
public record WeaveVisionFilterNotifyPayload() implements CustomPacketPayload {

    public static final WeaveVisionFilterNotifyPayload INSTANCE = new WeaveVisionFilterNotifyPayload();

    public static final Type<WeaveVisionFilterNotifyPayload> TYPE =
            new Type<>(ModConstants.id("weave_vision_filter_notify"));

    public static final StreamCodec<ByteBuf, WeaveVisionFilterNotifyPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(WeaveVisionFilterNotifyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer && WeaveGogglesItem.isWornBy(serverPlayer)) {
                EtherloomTriggers.award(serverPlayer, EtherloomTriggers.WEAVE_GOGGLES_FILTER);
            }
        });
    }
}
