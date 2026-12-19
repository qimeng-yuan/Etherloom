package com.etherloom.modules.weaving.network;

import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record LawWeaveChunkSyncPayload(
        int chunkX,
        int chunkZ,
        List<SyncEntry> entries,
        boolean veilAffectsOps
) {

    public static void encode(LawWeaveChunkSyncPayload payload, FriendlyByteBuf buf) {
        buf.writeInt(payload.chunkX());
        buf.writeInt(payload.chunkZ());
        buf.writeBoolean(payload.veilAffectsOps());
        List<SyncEntry> list = payload.entries();
        buf.writeVarInt(list.size());
        for (SyncEntry e : list) {
            buf.writeLong(e.packedPos());
            buf.writeVarInt(e.traitMask());
            buf.writeByte(e.veilState());
        }
    }

    public static LawWeaveChunkSyncPayload decode(FriendlyByteBuf buf) {
        int cx = buf.readInt();
        int cz = buf.readInt();
        boolean affectsOps = buf.readBoolean();
        int count = buf.readVarInt();
        List<SyncEntry> list = new ArrayList<>(Math.min(count, 4096));
        for (int i = 0; i < count; i++) {
            long packed = buf.readLong();
            int mask = buf.readVarInt();
            byte veilState = buf.readByte();
            list.add(new SyncEntry(packed, mask, veilState));
        }
        return new LawWeaveChunkSyncPayload(cx, cz, list, affectsOps);
    }

    public static void handle(LawWeaveChunkSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handleLawWeaveChunkSync(payload)));
        ctx.setPacketHandled(true);
    }

    public record SyncEntry(long packedPos, int traitMask, byte veilState) {
    }
}
