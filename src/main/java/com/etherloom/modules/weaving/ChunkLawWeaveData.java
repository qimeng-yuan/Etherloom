package com.etherloom.modules.weaving;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact per-chunk persisted storage of woven block laws using a bitmask per {@link BlockPos#asLong()}.
 * Empty chunks allocate zero entries and serialize cleanly to empty lists.
 */
public final class ChunkLawWeaveData {

    public static final Codec<Entry> ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("pos").forGetter(Entry::packedPos),
            Codec.INT.fieldOf("mask").forGetter(Entry::traitMask)
    ).apply(instance, Entry::new));

    public static final Codec<ChunkLawWeaveData> CODEC = ENTRY_CODEC.listOf()
            .xmap(ChunkLawWeaveData::fromEntries, ChunkLawWeaveData::toEntries);

    private final Long2IntOpenHashMap entries = new Long2IntOpenHashMap();

    public ChunkLawWeaveData() {
        entries.defaultReturnValue(0);
    }

    public static ChunkLawWeaveData fromEntries(List<Entry> list) {
        ChunkLawWeaveData data = new ChunkLawWeaveData();
        for (Entry e : list) {
            if (e.traitMask() != 0) {
                data.entries.put(e.packedPos(), e.traitMask());
            }
        }
        return data;
    }

    public List<Entry> toEntries() {
        if (entries.isEmpty()) {
            return List.of();
        }
        List<Entry> out = new ArrayList<>(entries.size());
        for (Long2IntMap.Entry e : entries.long2IntEntrySet()) {
            if (e.getIntValue() != 0) {
                out.add(new Entry(e.getLongKey(), e.getIntValue()));
            }
        }
        return out;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int getMask(long packedPos) {
        return entries.get(packedPos);
    }

    public int getMask(BlockPos pos) {
        return entries.get(pos.asLong());
    }

    public void setMask(long packedPos, int mask) {
        if (mask == 0) {
            entries.remove(packedPos);
        } else {
            entries.put(packedPos, mask);
        }
    }

    public int remove(long packedPos) {
        return entries.remove(packedPos);
    }

    public record Entry(long packedPos, int traitMask) {
    }
}
