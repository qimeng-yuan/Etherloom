package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import com.etherloom.modules.weaving.ChunkLawWeaveData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C payload syncing all woven block entries within a chunk when a player starts tracking it.
 */
public record LawWeaveChunkSyncPayload(
        int chunkX,
        int chunkZ,
        List<ChunkLawWeaveData.Entry> entries
) implements CustomPacketPayload {

    public static final Type<LawWeaveChunkSyncPayload> TYPE = new Type<>(ModConstants.id("law_weave_chunk_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LawWeaveChunkSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LawWeaveChunkSyncPayload decode(RegistryFriendlyByteBuf buf) {
            int cx = buf.readInt();
            int cz = buf.readInt();
            int count = buf.readVarInt();
            List<ChunkLawWeaveData.Entry> list = new ArrayList<>(Math.min(count, 4096));
            for (int i = 0; i < count; i++) {
                long packed = buf.readLong();
                int mask = buf.readVarInt();
                list.add(new ChunkLawWeaveData.Entry(packed, mask));
            }
            return new LawWeaveChunkSyncPayload(cx, cz, list);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, LawWeaveChunkSyncPayload payload) {
            buf.writeInt(payload.chunkX());
            buf.writeInt(payload.chunkZ());
            List<ChunkLawWeaveData.Entry> list = payload.entries();
            buf.writeVarInt(list.size());
            for (ChunkLawWeaveData.Entry e : list) {
                buf.writeLong(e.packedPos());
                buf.writeVarInt(e.traitMask());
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
}
