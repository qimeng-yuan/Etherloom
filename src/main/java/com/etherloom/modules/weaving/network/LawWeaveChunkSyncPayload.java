package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-player S2C payload syncing all woven block entries within a chunk when a player starts tracking it,
 * with server-computed concealment visibility per block.
 */
public record LawWeaveChunkSyncPayload(
        int chunkX,
        int chunkZ,
        List<SyncEntry> entries,
        boolean veilAffectsOps
) implements CustomPacketPayload {

    public static final Type<LawWeaveChunkSyncPayload> TYPE = new Type<>(ModConstants.id("law_weave_chunk_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LawWeaveChunkSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LawWeaveChunkSyncPayload decode(RegistryFriendlyByteBuf buf) {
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

        @Override
        public void encode(RegistryFriendlyByteBuf buf, LawWeaveChunkSyncPayload payload) {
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
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LawWeaveChunkSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleLawWeaveChunkSync(payload));
    }

    public record SyncEntry(long packedPos, int traitMask, byte veilState) {
    }
}
