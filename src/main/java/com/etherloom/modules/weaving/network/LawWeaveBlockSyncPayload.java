package com.etherloom.modules.weaving.network;

import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LawWeaveBlockSyncPayload(
        BlockPos pos,
        int traitMask,
        byte veilState,
        boolean veilAffectsOps
) {

    public static void encode(LawWeaveBlockSyncPayload msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pos());
        buf.writeVarInt(msg.traitMask());
        buf.writeByte(msg.veilState());
        buf.writeBoolean(msg.veilAffectsOps());
    }

    public static LawWeaveBlockSyncPayload decode(FriendlyByteBuf buf) {
        return new LawWeaveBlockSyncPayload(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readByte(),
                buf.readBoolean()
        );
    }

    public static void handle(LawWeaveBlockSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handleLawWeaveBlockSync(payload)));
        ctx.setPacketHandled(true);
    }
}
