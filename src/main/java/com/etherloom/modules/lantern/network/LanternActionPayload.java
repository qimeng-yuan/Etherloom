package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.menu.LanternMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload dispatching button actions inside {@link LanternMenu}.
 */
public record LanternActionPayload(int actionId) implements CustomPacketPayload {

    public static final Type<LanternActionPayload> TYPE = new Type<>(ModConstants.id("lantern_action"));

    public static final StreamCodec<ByteBuf, LanternActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LanternActionPayload::actionId,
            LanternActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(LanternActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer
                    && serverPlayer.containerMenu instanceof LanternMenu menu) {
                LanternMenu.Action action = LanternMenu.Action.fromId(payload.actionId());
                if (action != null) {
                    menu.handleAction(serverPlayer, action);
                }
            }
        });
    }
}
