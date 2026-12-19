package com.etherloom.modules.weaving;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Per-dimension {@link SavedData} storing all woven block law traits and optional Weave Veil owners
 * indexed by chunk key ({@link ChunkPos#asLong(int, int)}) on Forge 1.20.1.
 */
public final class DimensionLawWeaveSavedData extends SavedData {

    private static final String DATA_NAME = "etherloom_law_weave";

    private final Long2ObjectOpenHashMap<ChunkLawWeaveData> chunks = new Long2ObjectOpenHashMap<>();

    public static DimensionLawWeaveSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                DimensionLawWeaveSavedData::load,
                DimensionLawWeaveSavedData::new,
                DATA_NAME
        );
    }

    public static DimensionLawWeaveSavedData load(CompoundTag root) {
        DimensionLawWeaveSavedData saved = new DimensionLawWeaveSavedData();
        ListTag chunkList = root.getList("chunks", Tag.TAG_COMPOUND);
        for (int i = 0; i < chunkList.size(); i++) {
            CompoundTag cTag = chunkList.getCompound(i);
            long chunkKey = cTag.getLong("chunk");
            ListTag entriesTag = cTag.getList("entries", Tag.TAG_COMPOUND);
            if (entriesTag.isEmpty()) {
                continue;
            }
            ChunkLawWeaveData data = new ChunkLawWeaveData();
            for (int j = 0; j < entriesTag.size(); j++) {
                CompoundTag eTag = entriesTag.getCompound(j);
                long packed = eTag.getLong("pos");
                int mask = eTag.getInt("mask");
                if (mask != 0) {
                    data.setMask(packed, mask);
                    if (eTag.hasUUID("veil")) {
                        data.setVeilOwner(packed, eTag.getUUID("veil"));
                    }
                }
            }
            if (!data.isEmpty()) {
                saved.chunks.put(chunkKey, data);
            }
        }
        return saved;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        ListTag chunkList = new ListTag();
        for (Long2ObjectMap.Entry<ChunkLawWeaveData> entry : chunks.long2ObjectEntrySet()) {
            ChunkLawWeaveData data = entry.getValue();
            if (data == null || data.isEmpty()) {
                continue;
            }
            List<ChunkLawWeaveData.Entry> entries = data.toEntries();
            if (entries.isEmpty()) {
                continue;
            }
            CompoundTag cTag = new CompoundTag();
            cTag.putLong("chunk", entry.getLongKey());
            ListTag entriesTag = new ListTag();
            for (ChunkLawWeaveData.Entry e : entries) {
                CompoundTag eTag = new CompoundTag();
                eTag.putLong("pos", e.packedPos());
                eTag.putInt("mask", e.traitMask());
                e.veilOwner().ifPresent(uuid -> eTag.putUUID("veil", uuid));
                entriesTag.add(eTag);
            }
            cTag.put("entries", entriesTag);
            chunkList.add(cTag);
        }
        root.put("chunks", chunkList);
        return root;
    }

    @Nullable
    public ChunkLawWeaveData getChunk(ChunkPos pos) {
        return chunks.get(pos.toLong());
    }

    public ChunkLawWeaveData getOrCreateChunk(ChunkPos pos) {
        long key = pos.toLong();
        ChunkLawWeaveData existing = chunks.get(key);
        if (existing == null) {
            existing = new ChunkLawWeaveData();
            chunks.put(key, existing);
        }
        return existing;
    }

    public void cleanupIfEmpty(ChunkPos pos) {
        long key = pos.toLong();
        ChunkLawWeaveData data = chunks.get(key);
        if (data != null && data.isEmpty()) {
            chunks.remove(key);
        }
        setDirty();
    }
}
