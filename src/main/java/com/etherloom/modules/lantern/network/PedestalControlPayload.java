package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.domain.PedestalGuiController;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record PedestalControlPayload(
        BlockPos pedestalPos,
        int actionId,
        int arg1
) {

    public static void encode(PedestalControlPayload msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pedestalPos());
        buf.writeVarInt(msg.actionId());
        buf.writeVarInt(msg.arg1());
    }

    public static PedestalControlPayload decode(FriendlyByteBuf buf) {
        return new PedestalControlPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(PedestalControlPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer serverPlayer = ctx.getSender();
            if (serverPlayer != null) {
                PedestalGuiController.handleControl(serverPlayer, payload);
            }
        });
        ctx.setPacketHandled(true);
    }
}
