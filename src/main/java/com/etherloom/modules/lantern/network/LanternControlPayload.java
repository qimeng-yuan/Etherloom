package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.domain.LanternGuiController;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Optional;
import java.util.function.Supplier;

public record LanternControlPayload(
        int selectedIndex,
        int actionId,
        int arg1,
        String textArg,
        Optional<BlockPos> pedestalPos
) {

    public static void encode(LanternControlPayload msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.selectedIndex());
        buf.writeVarInt(msg.actionId());
        buf.writeVarInt(msg.arg1());
        buf.writeUtf(msg.textArg() == null ? "" : msg.textArg(), 512);
        buf.writeOptional(msg.pedestalPos(), FriendlyByteBuf::writeBlockPos);
    }

    public static LanternControlPayload decode(FriendlyByteBuf buf) {
        return new LanternControlPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf(512),
                buf.readOptional(FriendlyByteBuf::readBlockPos)
        );
    }

    public static void handle(LanternControlPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer serverPlayer = ctx.getSender();
            if (serverPlayer != null) {
                LanternGuiController.handleControl(serverPlayer, payload);
            }
        });
        ctx.setPacketHandled(true);
    }
}
