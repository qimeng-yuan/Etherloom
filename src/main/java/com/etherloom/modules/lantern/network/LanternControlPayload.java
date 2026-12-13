package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/**
 * C2S payload executing fuel management, domain upgrades, and dynamic tuning controls
 * from the standalone {@code LanternScreen} (supporting both equipped lanterns and pedestal-mounted lanterns).
 */
public record LanternControlPayload(
        int selectedIndex,
        int actionId,
        int arg1,
        String textArg,
        Optional<BlockPos> pedestalPos
) implements CustomPacketPayload {

    public static final Type<LanternControlPayload> TYPE = new Type<>(ModConstants.id("lantern_control"));

    public static final StreamCodec<ByteBuf, LanternControlPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LanternControlPayload::selectedIndex,
            ByteBufCodecs.VAR_INT, LanternControlPayload::actionId,
            ByteBufCodecs.VAR_INT, LanternControlPayload::arg1,
            ByteBufCodecs.STRING_UTF8, LanternControlPayload::textArg,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), LanternControlPayload::pedestalPos,
            LanternControlPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(LanternControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                LanternGuiController.handleControl(serverPlayer, payload);
            }
        });
    }
}
