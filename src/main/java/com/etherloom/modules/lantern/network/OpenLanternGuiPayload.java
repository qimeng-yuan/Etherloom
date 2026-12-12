package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.menu.LanternMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent when the player presses the Lantern GUI keybind (default: V)
 * to open the modern GUI for any equipped lantern (including Curios/Accessories belt slots).
 */
public record OpenLanternGuiPayload() implements CustomPacketPayload {

    public static final Type<OpenLanternGuiPayload> TYPE = new Type<>(ModConstants.id("open_lantern_gui"));

    public static final StreamCodec<ByteBuf, OpenLanternGuiPayload> STREAM_CODEC =
            StreamCodec.unit(new OpenLanternGuiPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(OpenLanternGuiPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                LanternMenu.openFirstEquipped(serverPlayer);
            }
        });
    }
}
