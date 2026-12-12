package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Permanent per-lantern upgrades and dynamic tuning parameters stored on a Domain Lantern.
 * Upgrades and settings stay bound to the lantern even when fuel is cleared or replaced.
 */
public record LanternUpgradeComponent(
        int amethystLevel,
        int amethystRadius,
        List<String> trackedOres,
        int customParticleColor,
        int blazeLevel,
        int blazeRadius,
        boolean blazeDropString,
        int soulLevel,
        int soulRadius,
        int soulStrength
) {
    public static final int MAX_LEVEL = 3;
    public static final int AUTO_PARTICLE_COLOR = -1;

    public static final LanternUpgradeComponent DEFAULT = new LanternUpgradeComponent(
            0, 7, List.of(), AUTO_PARTICLE_COLOR,
            0, 4, false,
            0, 9, 2
    );

    public LanternUpgradeComponent {
        amethystLevel = Mth.clamp(amethystLevel, 0, MAX_LEVEL);
        amethystRadius = Mth.clamp(amethystRadius, 4, maxAmethystRadius(amethystLevel));
        trackedOres = trackedOres == null ? List.of() : List.copyOf(trackedOres.stream().distinct().toList());
        customParticleColor = customParticleColor < 0 ? AUTO_PARTICLE_COLOR : (customParticleColor & 0xFFFFFF);

        blazeLevel = Mth.clamp(blazeLevel, 0, MAX_LEVEL);
        blazeRadius = Mth.clamp(blazeRadius, 2, maxBlazeRadius(blazeLevel));

        soulLevel = Mth.clamp(soulLevel, 0, MAX_LEVEL);
        soulRadius = Mth.clamp(soulRadius, 4, maxSoulRadius(soulLevel));
        soulStrength = Mth.clamp(soulStrength, 1, maxSoulStrength(soulLevel));
    }

    public static int maxAmethystRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 11;
            case 2 -> 15;
            case 3 -> 20;
            default -> 7;
        };
    }

    public static int maxBlazeRadius(int level) {
        return 4 + Mth.clamp(level, 0, MAX_LEVEL) * 2; // 4, 6, 8, 10
    }

    public static int maxSoulRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 13;
            case 2 -> 17;
            case 3 -> 22;
            default -> 9;
        };
    }

    public static int maxSoulStrength(int level) {
        return 2 + Mth.clamp(level, 0, MAX_LEVEL); // Slowness II, III, IV, V
    }

    public static final Codec<LanternUpgradeComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("amethyst_level", 0).forGetter(LanternUpgradeComponent::amethystLevel),
            Codec.INT.optionalFieldOf("amethyst_radius", 7).forGetter(LanternUpgradeComponent::amethystRadius),
            Codec.STRING.listOf().optionalFieldOf("tracked_ores", List.of()).forGetter(LanternUpgradeComponent::trackedOres),
            Codec.INT.optionalFieldOf("custom_particle_color", AUTO_PARTICLE_COLOR).forGetter(LanternUpgradeComponent::customParticleColor),
            Codec.INT.optionalFieldOf("blaze_level", 0).forGetter(LanternUpgradeComponent::blazeLevel),
            Codec.INT.optionalFieldOf("blaze_radius", 4).forGetter(LanternUpgradeComponent::blazeRadius),
            Codec.BOOL.optionalFieldOf("blaze_drop_string", false).forGetter(LanternUpgradeComponent::blazeDropString),
            Codec.INT.optionalFieldOf("soul_level", 0).forGetter(LanternUpgradeComponent::soulLevel),
            Codec.INT.optionalFieldOf("soul_radius", 9).forGetter(LanternUpgradeComponent::soulRadius),
            Codec.INT.optionalFieldOf("soul_strength", 2).forGetter(LanternUpgradeComponent::soulStrength)
    ).apply(instance, LanternUpgradeComponent::new));

    public static final StreamCodec<ByteBuf, LanternUpgradeComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LanternUpgradeComponent decode(ByteBuf buf) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            int aLvl = fbuf.readVarInt();
            int aRad = fbuf.readVarInt();
            int oreCount = fbuf.readVarInt();
            List<String> ores = new ArrayList<>(Math.min(oreCount, 256));
            for (int i = 0; i < oreCount; i++) {
                ores.add(fbuf.readUtf(128));
            }
            int color = fbuf.readInt();
            int bLvl = fbuf.readVarInt();
            int bRad = fbuf.readVarInt();
            boolean bDrop = fbuf.readBoolean();
            int sLvl = fbuf.readVarInt();
            int sRad = fbuf.readVarInt();
            int sStr = fbuf.readVarInt();
            return new LanternUpgradeComponent(aLvl, aRad, ores, color, bLvl, bRad, bDrop, sLvl, sRad, sStr);
        }

        @Override
        public void encode(ByteBuf buf, LanternUpgradeComponent val) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            fbuf.writeVarInt(val.amethystLevel());
            fbuf.writeVarInt(val.amethystRadius());
            fbuf.writeVarInt(val.trackedOres().size());
            for (String ore : val.trackedOres()) {
                fbuf.writeUtf(ore, 128);
            }
            fbuf.writeInt(val.customParticleColor());
            fbuf.writeVarInt(val.blazeLevel());
            fbuf.writeVarInt(val.blazeRadius());
            fbuf.writeBoolean(val.blazeDropString());
            fbuf.writeVarInt(val.soulLevel());
            fbuf.writeVarInt(val.soulRadius());
            fbuf.writeVarInt(val.soulStrength());
        }
    };

    public LanternUpgradeComponent upgradeAmethyst() {
        if (amethystLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = amethystLevel + 1;
        return new LanternUpgradeComponent(
                nextLvl, maxAmethystRadius(nextLvl), trackedOres, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent withAmethystRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, newRadius, trackedOres, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent toggleTrackedOre(String oreKey) {
        if ("ALL".equals(oreKey) || oreKey == null || oreKey.isEmpty()) {
            return new LanternUpgradeComponent(
                    amethystLevel, amethystRadius, List.of(), customParticleColor,
                    blazeLevel, blazeRadius, blazeDropString,
                    soulLevel, soulRadius, soulStrength
            );
        }
        List<String> updated = new ArrayList<>(trackedOres);
        if (updated.contains(oreKey)) {
            updated.remove(oreKey);
        } else {
            updated.add(oreKey);
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, updated, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent withCustomParticleColor(int color) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, color,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent upgradeBlaze() {
        if (blazeLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = blazeLevel + 1;
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                nextLvl, maxBlazeRadius(nextLvl), blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent withBlazeRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                blazeLevel, newRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent withBlazeDropString(boolean dropString) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                blazeLevel, blazeRadius, dropString,
                soulLevel, soulRadius, soulStrength
        );
    }

    public LanternUpgradeComponent upgradeSoul() {
        if (soulLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = soulLevel + 1;
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                nextLvl, maxSoulRadius(nextLvl), maxSoulStrength(nextLvl)
        );
    }

    public LanternUpgradeComponent withSoulRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, newRadius, soulStrength
        );
    }

    public LanternUpgradeComponent withSoulStrength(int newStrength) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, newStrength
        );
    }
}
