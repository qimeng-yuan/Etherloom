package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * Data Component storing Verdant / Fertility domain upgrades, independent feature switches,
 * and bound storage container coordinates for {@code verdant_domain_lantern} and
 * Verdant-fused {@code omni_domain_lantern}.
 */
public record LanternVerdantComponent(
        boolean installed,
        int level,
        int radius,
        boolean growthEnabled,
        boolean satiationEnabled,
        boolean autoHarvestEnabled,
        boolean preventTrample,
        String boundDim,
        boolean hasBoundChest,
        BlockPos boundPos,
        int boundFaceOrdinal
) {
    public static final int MAX_LEVEL = 4;
    public static final int AUTO_HARVEST_UNLOCK_LEVEL = 2;

    public static final LanternVerdantComponent DEFAULT = new LanternVerdantComponent(
            false,
            0,
            4,
            true,
            true,
            true,
            true,
            "",
            false,
            BlockPos.ZERO,
            -1
    );

    public LanternVerdantComponent {
        level = Mth.clamp(level, 0, MAX_LEVEL);
        radius = Mth.clamp(radius, 4, maxRadius(level));
        boundDim = boundDim == null ? "" : boundDim;
        boundPos = boundPos == null ? BlockPos.ZERO : boundPos;
        if (!hasBoundChest || boundDim.isEmpty()) {
            hasBoundChest = false;
            boundDim = "";
            boundPos = BlockPos.ZERO;
            boundFaceOrdinal = -1;
        } else {
            boundFaceOrdinal = (boundFaceOrdinal >= 0 && boundFaceOrdinal < Direction.values().length)
                    ? boundFaceOrdinal
                    : -1;
        }
    }

    /**
     * Maximum effective Verdant domain radius per upgrade tier:
     * Lv.0 = 4, Lv.1 = 6, Lv.2 = 8 (auto-harvest unlocks), Lv.3 = 10, Lv.4 = 12.
     */
    public static int maxRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 6;
            case 2 -> 8;
            case 3 -> 10;
            case 4 -> 12;
            default -> 4;
        };
    }

    public boolean isAutoHarvestUnlocked() {
        return level >= AUTO_HARVEST_UNLOCK_LEVEL;
    }

    public boolean isAutoHarvestActive() {
        return isAutoHarvestUnlocked() && autoHarvestEnabled;
    }

    @Nullable
    public Direction boundFace() {
        if (!hasBoundChest || boundFaceOrdinal < 0 || boundFaceOrdinal >= Direction.values().length) {
            return null;
        }
        return Direction.values()[boundFaceOrdinal];
    }

    public boolean hasAnyFeatureEnabled() {
        return growthEnabled || satiationEnabled || isAutoHarvestActive() || preventTrample;
    }

    public static final Codec<LanternVerdantComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("installed", false).forGetter(LanternVerdantComponent::installed),
            Codec.INT.optionalFieldOf("level", 0).forGetter(LanternVerdantComponent::level),
            Codec.INT.optionalFieldOf("radius", 4).forGetter(LanternVerdantComponent::radius),
            Codec.BOOL.optionalFieldOf("growth_enabled", true).forGetter(LanternVerdantComponent::growthEnabled),
            Codec.BOOL.optionalFieldOf("satiation_enabled", true).forGetter(LanternVerdantComponent::satiationEnabled),
            Codec.BOOL.optionalFieldOf("auto_harvest_enabled", true).forGetter(LanternVerdantComponent::autoHarvestEnabled),
            Codec.BOOL.optionalFieldOf("prevent_trample", true).forGetter(LanternVerdantComponent::preventTrample),
            Codec.STRING.optionalFieldOf("bound_dim", "").forGetter(LanternVerdantComponent::boundDim),
            Codec.BOOL.optionalFieldOf("has_bound_chest", false).forGetter(LanternVerdantComponent::hasBoundChest),
            BlockPos.CODEC.optionalFieldOf("bound_pos", BlockPos.ZERO).forGetter(LanternVerdantComponent::boundPos),
            Codec.INT.optionalFieldOf("bound_face", -1).forGetter(LanternVerdantComponent::boundFaceOrdinal)
    ).apply(instance, LanternVerdantComponent::new));

    public static final StreamCodec<ByteBuf, LanternVerdantComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LanternVerdantComponent decode(ByteBuf buf) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            boolean inst = fbuf.readBoolean();
            int lvl = fbuf.readVarInt();
            int rad = fbuf.readVarInt();
            boolean growth = fbuf.readBoolean();
            boolean sat = fbuf.readBoolean();
            boolean harvest = fbuf.readBoolean();
            boolean trample = fbuf.readBoolean();
            String dim = fbuf.readUtf(128);
            boolean hasBound = fbuf.readBoolean();
            BlockPos pos = hasBound ? fbuf.readBlockPos() : BlockPos.ZERO;
            int face = hasBound ? fbuf.readByte() : -1;
            return new LanternVerdantComponent(inst, lvl, rad, growth, sat, harvest, trample, dim, hasBound, pos, face);
        }

        @Override
        public void encode(ByteBuf buf, LanternVerdantComponent val) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            fbuf.writeBoolean(val.installed());
            fbuf.writeVarInt(val.level());
            fbuf.writeVarInt(val.radius());
            fbuf.writeBoolean(val.growthEnabled());
            fbuf.writeBoolean(val.satiationEnabled());
            fbuf.writeBoolean(val.autoHarvestEnabled());
            fbuf.writeBoolean(val.preventTrample());
            fbuf.writeUtf(val.boundDim(), 128);
            fbuf.writeBoolean(val.hasBoundChest());
            if (val.hasBoundChest()) {
                fbuf.writeBlockPos(val.boundPos());
                fbuf.writeByte(val.boundFaceOrdinal());
            }
        }
    };

    public LanternVerdantComponent withInstalled(boolean newInstalled) {
        return new LanternVerdantComponent(
                newInstalled, level, radius, growthEnabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent upgrade() {
        if (level >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = level + 1;
        return new LanternVerdantComponent(
                installed, nextLvl, maxRadius(nextLvl), growthEnabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withRadius(int newRadius) {
        return new LanternVerdantComponent(
                installed, level, newRadius, growthEnabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withGrowthEnabled(boolean enabled) {
        return new LanternVerdantComponent(
                installed, level, radius, enabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withSatiationEnabled(boolean enabled) {
        return new LanternVerdantComponent(
                installed, level, radius, growthEnabled, enabled, autoHarvestEnabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withAutoHarvestEnabled(boolean enabled) {
        return new LanternVerdantComponent(
                installed, level, radius, growthEnabled, satiationEnabled, enabled, preventTrample,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withPreventTrample(boolean enabled) {
        return new LanternVerdantComponent(
                installed, level, radius, growthEnabled, satiationEnabled, autoHarvestEnabled, enabled,
                boundDim, hasBoundChest, boundPos, boundFaceOrdinal
        );
    }

    public LanternVerdantComponent withBoundChest(String dimensionId, BlockPos pos, @Nullable Direction face) {
        int faceOrd = face != null ? face.ordinal() : -1;
        return new LanternVerdantComponent(
                installed, level, radius, growthEnabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                dimensionId, true, pos.immutable(), faceOrd
        );
    }

    public LanternVerdantComponent clearBoundChest() {
        return new LanternVerdantComponent(
                installed, level, radius, growthEnabled, satiationEnabled, autoHarvestEnabled, preventTrample,
                "", false, BlockPos.ZERO, -1
        );
    }

    public LanternVerdantComponent mergedForOmniFusion(LanternVerdantComponent source) {
        int mergedLvl = Math.max(this.level, source.level);
        int mergedRad = Math.max(this.radius, source.radius);
        boolean useSourceChest = !this.hasBoundChest && source.hasBoundChest;
        return new LanternVerdantComponent(
                true,
                mergedLvl,
                Math.min(mergedRad, maxRadius(mergedLvl)),
                source.growthEnabled,
                source.satiationEnabled,
                source.autoHarvestEnabled,
                source.preventTrample,
                useSourceChest ? source.boundDim : this.boundDim,
                useSourceChest ? source.hasBoundChest : this.hasBoundChest,
                useSourceChest ? source.boundPos : this.boundPos,
                useSourceChest ? source.boundFaceOrdinal : this.boundFaceOrdinal
        );
    }
}
