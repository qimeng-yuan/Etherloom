package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.domain.PedestalGuiController;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload executing mount/remove lantern, insert/remove Pedestal Power Core,
 * and open-mounted-lantern-GUI actions from {@code LanternPedestalScreen}.
 */
public record PedestalControlPayload(
        BlockPos pedestalPos,
        int actionId,
        int arg1
) implements CustomPacketPayload {

    public static final Type<PedestalControlPayload> TYPE = new Type<>(ModConstants.id("pedestal_control"));

    public static final StreamCodec<ByteBuf, PedestalControlPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PedestalControlPayload::pedestalPos,
            ByteBufCodecs.VAR_INT, PedestalControlPayload::actionId,
            ByteBufCodecs.VAR_INT, PedestalControlPayload::arg1,
            PedestalControlPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(PedestalControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                PedestalGuiController.handleControl(serverPlayer, payload);
            }
        });
    }
}
