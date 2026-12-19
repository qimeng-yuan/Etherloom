package com.etherloom.modules.weaving;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Compact per-chunk persisted storage of woven block laws using a bitmask per {@link BlockPos#asLong()},
 * plus optional {@link UUID} ownership when concealed by a Weave Veil.
 * Empty chunks allocate zero entries and serialize cleanly to empty lists, remaining backward-compatible
 * with older saves that lack the optional {@code veil} field.
 */
public final class ChunkLawWeaveData {

    public static final Codec<Entry> ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("pos").forGetter(Entry::packedPos),
            Codec.INT.fieldOf("mask").forGetter(Entry::traitMask),
            UUIDUtil.CODEC.optionalFieldOf("veil").forGetter(Entry::veilOwner)
    ).apply(instance, Entry::new));

    public static final Codec<ChunkLawWeaveData> CODEC = ENTRY_CODEC.listOf()
            .xmap(ChunkLawWeaveData::fromEntries, ChunkLawWeaveData::toEntries);

    private final Long2IntOpenHashMap entries = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<UUID> veilOwners = new Long2ObjectOpenHashMap<>();

    public ChunkLawWeaveData() {
        entries.defaultReturnValue(0);
    }

    public static ChunkLawWeaveData fromEntries(List<Entry> list) {
        ChunkLawWeaveData data = new ChunkLawWeaveData();
        for (Entry e : list) {
            if (e.traitMask() != 0) {
                data.entries.put(e.packedPos(), e.traitMask());
                e.veilOwner().ifPresent(uuid -> data.veilOwners.put(e.packedPos(), uuid));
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
                long packed = e.getLongKey();
                out.add(new Entry(packed, e.getIntValue(), Optional.ofNullable(veilOwners.get(packed))));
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

    @Nullable
    public UUID getVeilOwner(long packedPos) {
        return veilOwners.get(packedPos);
    }

    public void setMask(long packedPos, int mask) {
        if (mask == 0) {
            entries.remove(packedPos);
            veilOwners.remove(packedPos);
        } else {
            entries.put(packedPos, mask);
        }
    }

    public void setVeilOwner(long packedPos, @Nullable UUID owner) {
        if (owner == null || entries.get(packedPos) == 0) {
            veilOwners.remove(packedPos);
        } else {
            veilOwners.put(packedPos, owner);
        }
    }

    public int remove(long packedPos) {
        veilOwners.remove(packedPos);
        return entries.remove(packedPos);
    }

    public record Entry(long packedPos, int traitMask, Optional<UUID> veilOwner) {
        public Entry(long packedPos, int traitMask) {
            this(packedPos, traitMask, Optional.empty());
        }
    }
}
