package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent when pressing the Lantern Toggle keybind (default: G).
 */
public record ToggleLanternPayload() implements CustomPacketPayload {

    public static final Type<ToggleLanternPayload> TYPE = new Type<>(ModConstants.id("toggle_lantern"));

    public static final StreamCodec<ByteBuf, ToggleLanternPayload> STREAM_CODEC =
            StreamCodec.unit(new ToggleLanternPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(ToggleLanternPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                LanternGuiController.toggleEquippedLanterns(serverPlayer);
            }
        });
    }
}
