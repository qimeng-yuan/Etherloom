package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Permanent per-lantern upgrades and dynamic tuning parameters stored on a Domain Lantern.
 * Upgrades and settings stay bound to the lantern even when fuel is cleared or replaced.
 */
public record LanternUpgradeComponent(
        int amethystLevel,
        int amethystRadius,
        List<String> trackedOres,
        int customParticleColor,
        Map<String, Integer> oreColors,
        int blazeLevel,
        int blazeRadius,
        boolean blazeDropString,
        int soulLevel,
        int soulRadius,
        int soulStrength,
        List<String> disabledEffects,
        int skyLevel,
        boolean skyInstalled,
        int potionPlayerLevel,
        int potionEnemyLevel,
        boolean potionInstalled
) {
    public static final int MAX_LEVEL = 4;
    public static final int SKY_MAX_LEVEL = 3; // 0=20s, 1=60s, 2=240s, 3=Permanent
    public static final int AUTO_PARTICLE_COLOR = -1;

    public static final LanternUpgradeComponent DEFAULT = new LanternUpgradeComponent(
            0, 7, List.of(), AUTO_PARTICLE_COLOR, Map.of(),
            0, 4, false,
            0, 8, 1,
            List.of(),
            0,
            false,
            0,
            0,
            false
    );

    public LanternUpgradeComponent {
        amethystLevel = Mth.clamp(amethystLevel, 0, MAX_LEVEL);
        amethystRadius = Mth.clamp(amethystRadius, 4, maxAmethystRadius(amethystLevel));
        trackedOres = trackedOres == null ? List.of() : List.copyOf(trackedOres.stream().distinct().toList());
        customParticleColor = customParticleColor < 0 ? AUTO_PARTICLE_COLOR : (customParticleColor & 0xFFFFFF);

        if (oreColors == null || oreColors.isEmpty()) {
            oreColors = Map.of();
        } else {
            Map<String, Integer> cleaned = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : oreColors.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isEmpty() && entry.getValue() != null && entry.getValue() >= 0) {
                    cleaned.put(entry.getKey(), entry.getValue() & 0xFFFFFF);
                }
            }
            oreColors = Collections.unmodifiableMap(cleaned);
        }

        blazeLevel = Mth.clamp(blazeLevel, 0, MAX_LEVEL);
        blazeRadius = Mth.clamp(blazeRadius, 2, maxBlazeRadius(blazeLevel));

        soulLevel = Mth.clamp(soulLevel, 0, MAX_LEVEL);
        soulRadius = Mth.clamp(soulRadius, 4, maxSoulRadius(soulLevel));
        soulStrength = Mth.clamp(soulStrength, 1, maxSoulStrength(soulLevel));

        disabledEffects = disabledEffects == null
                ? List.of()
                : List.copyOf(disabledEffects.stream().filter(s -> s != null && !s.isEmpty()).distinct().toList());

        skyLevel = Mth.clamp(skyLevel, 0, SKY_MAX_LEVEL);
        potionPlayerLevel = Mth.clamp(potionPlayerLevel, 0, MAX_LEVEL);
        potionEnemyLevel = Mth.clamp(potionEnemyLevel, 0, MAX_LEVEL);
    }

    public static int maxAmethystRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 10;
            case 2 -> 13;
            case 3 -> 16;
            case 4 -> 20;
            default -> 7;
        };
    }

    public static int maxBlazeRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 5;
            case 2 -> 7;
            case 3 -> 9;
            case 4 -> 11;
            default -> 4;
        };
    }

    public static int maxSoulRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 11;
            case 2 -> 14;
            case 3 -> 18;
            case 4 -> 21;
            default -> 8;
        };
    }

    /**
     * Soul Ward suppression tiers (progression across Lv.0..4: Slow I / I / I / II+Weak I / II+Weak II):
     * 1 = Slowness I
     * 2 = Slowness II
     * 3 = Slowness II + Weakness I
     * 4 = Slowness II + Weakness II
     */
    public static int maxSoulStrength(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 3 -> 3;
            case 4 -> 4;
            default -> 1;
        };
    }

    /** Slowness MobEffect amplifier (0 = Slowness I, 1 = Slowness II). */
    public static int soulSlownessAmplifier(int strength) {
        return strength >= 2 ? 1 : 0;
    }

    /** Weakness MobEffect amplifier (-1 = none, 0 = Weakness I, 1 = Weakness II). */
    public static int soulWeaknessAmplifier(int strength) {
        if (strength >= 4) {
            return 1;
        }
        if (strength >= 3) {
            return 0;
        }
        return -1;
    }

    /**
     * Flight time cap (in ticks) per Sky Lantern tier:
     * Lv.0 = 20s (400t), Lv.1 = 60s (1200t), Lv.2 = 240s (4800t), Lv.3 = Permanent (-1).
     */
    public static int maxSkyFlightTicks(int level) {
        return switch (Mth.clamp(level, 0, SKY_MAX_LEVEL)) {
            case 1 -> 1_200; // 60s
            case 2 -> 4_800; // 240s
            case 3 -> -1;    // Permanent
            default -> 400;  // 20s
        };
    }

    /**
     * Player potion slot count per tier: Lv.0=2, Lv.1=4, Lv.2=6, Lv.3=8, Lv.4=10.
     */
    public static int maxPotionPlayerSlots(int level) {
        return 2 + Mth.clamp(level, 0, MAX_LEVEL) * 2;
    }

    /**
     * Enemy potion aura radius (blocks) per tier: Lv.0=disabled (0), Lv.1=4, Lv.2=7, Lv.3=12, Lv.4=18.
     */
    public static int potionEnemyRadius(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 4;
            case 2 -> 7;
            case 3 -> 12;
            case 4 -> 18;
            default -> 0;
        };
    }

    /**
     * Enemy potion slot count per tier: Lv.0=0, Lv.1=1, Lv.2=2, Lv.3=3, Lv.4=5.
     */
    public static int maxPotionEnemySlots(int level) {
        return switch (Mth.clamp(level, 0, MAX_LEVEL)) {
            case 1 -> 1;
            case 2 -> 2;
            case 3 -> 3;
            case 4 -> 5;
            default -> 0;
        };
    }

    public boolean isPotionEnemyUnlocked() {
        return potionEnemyLevel >= 1;
    }

    public boolean isSkyPermanent() {
        return skyLevel >= SKY_MAX_LEVEL;
    }

    public boolean hasAmethystXray() {
        return amethystLevel >= MAX_LEVEL;
    }

    public boolean isEffectEnabled(String effectId) {
        return effectId != null && !effectId.isEmpty() && !disabledEffects.contains(effectId);
    }

    private record CoreUpgrades(
            int amethystLevel,
            int amethystRadius,
            List<String> trackedOres,
            int customParticleColor,
            Map<String, Integer> oreColors,
            int blazeLevel,
            int blazeRadius,
            boolean blazeDropString,
            int soulLevel,
            int soulRadius,
            int soulStrength,
            List<String> disabledEffects,
            int skyLevel,
            boolean skyInstalled
    ) {
    }

    private static final MapCodec<CoreUpgrades> CORE_MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.optionalFieldOf("amethyst_level", 0).forGetter(CoreUpgrades::amethystLevel),
            Codec.INT.optionalFieldOf("amethyst_radius", 7).forGetter(CoreUpgrades::amethystRadius),
            Codec.STRING.listOf().optionalFieldOf("tracked_ores", List.of()).forGetter(CoreUpgrades::trackedOres),
            Codec.INT.optionalFieldOf("custom_particle_color", AUTO_PARTICLE_COLOR).forGetter(CoreUpgrades::customParticleColor),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("ore_colors", Map.of()).forGetter(CoreUpgrades::oreColors),
            Codec.INT.optionalFieldOf("blaze_level", 0).forGetter(CoreUpgrades::blazeLevel),
            Codec.INT.optionalFieldOf("blaze_radius", 4).forGetter(CoreUpgrades::blazeRadius),
            Codec.BOOL.optionalFieldOf("blaze_drop_string", false).forGetter(CoreUpgrades::blazeDropString),
            Codec.INT.optionalFieldOf("soul_level", 0).forGetter(CoreUpgrades::soulLevel),
            Codec.INT.optionalFieldOf("soul_radius", 8).forGetter(CoreUpgrades::soulRadius),
            Codec.INT.optionalFieldOf("soul_strength", 1).forGetter(CoreUpgrades::soulStrength),
            Codec.STRING.listOf().optionalFieldOf("disabled_effects", List.of()).forGetter(CoreUpgrades::disabledEffects),
            Codec.INT.optionalFieldOf("sky_level", 0).forGetter(CoreUpgrades::skyLevel),
            Codec.BOOL.optionalFieldOf("sky_installed", false).forGetter(CoreUpgrades::skyInstalled)
    ).apply(instance, CoreUpgrades::new));

    public static final Codec<LanternUpgradeComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            CORE_MAP_CODEC.forGetter(c -> new CoreUpgrades(
                    c.amethystLevel, c.amethystRadius, c.trackedOres, c.customParticleColor, c.oreColors,
                    c.blazeLevel, c.blazeRadius, c.blazeDropString,
                    c.soulLevel, c.soulRadius, c.soulStrength, c.disabledEffects,
                    c.skyLevel, c.skyInstalled
            )),
            Codec.INT.optionalFieldOf("potion_player_level", 0).forGetter(LanternUpgradeComponent::potionPlayerLevel),
            Codec.INT.optionalFieldOf("potion_enemy_level", 0).forGetter(LanternUpgradeComponent::potionEnemyLevel),
            Codec.BOOL.optionalFieldOf("potion_installed", false).forGetter(LanternUpgradeComponent::potionInstalled)
    ).apply(instance, (core, ppLvl, peLvl, pInst) -> new LanternUpgradeComponent(
            core.amethystLevel, core.amethystRadius, core.trackedOres, core.customParticleColor, core.oreColors,
            core.blazeLevel, core.blazeRadius, core.blazeDropString,
            core.soulLevel, core.soulRadius, core.soulStrength, core.disabledEffects,
            core.skyLevel, core.skyInstalled,
            ppLvl, peLvl, pInst
    )));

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
            int colorMapSize = fbuf.readVarInt();
            Map<String, Integer> oreColorMap = new LinkedHashMap<>(Math.min(colorMapSize, 256));
            for (int i = 0; i < colorMapSize; i++) {
                String key = fbuf.readUtf(128);
                int rgb = fbuf.readInt();
                oreColorMap.put(key, rgb);
            }
            int bLvl = fbuf.readVarInt();
            int bRad = fbuf.readVarInt();
            boolean bDrop = fbuf.readBoolean();
            int sLvl = fbuf.readVarInt();
            int sRad = fbuf.readVarInt();
            int sStr = fbuf.readVarInt();
            int disabledCount = fbuf.readVarInt();
            List<String> disabled = new ArrayList<>(Math.min(disabledCount, 32));
            for (int i = 0; i < disabledCount; i++) {
                disabled.add(fbuf.readUtf(64));
            }
            int skyLvl = fbuf.readVarInt();
            boolean skyInst = fbuf.readBoolean();
            int potPLvl = fbuf.readVarInt();
            int potELvl = fbuf.readVarInt();
            boolean potInst = fbuf.readBoolean();
            return new LanternUpgradeComponent(aLvl, aRad, ores, color, oreColorMap, bLvl, bRad, bDrop, sLvl, sRad, sStr, disabled, skyLvl, skyInst, potPLvl, potELvl, potInst);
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
            fbuf.writeVarInt(val.oreColors().size());
            for (Map.Entry<String, Integer> entry : val.oreColors().entrySet()) {
                fbuf.writeUtf(entry.getKey(), 128);
                fbuf.writeInt(entry.getValue());
            }
            fbuf.writeVarInt(val.blazeLevel());
            fbuf.writeVarInt(val.blazeRadius());
            fbuf.writeBoolean(val.blazeDropString());
            fbuf.writeVarInt(val.soulLevel());
            fbuf.writeVarInt(val.soulRadius());
            fbuf.writeVarInt(val.soulStrength());
            fbuf.writeVarInt(val.disabledEffects().size());
            for (String eff : val.disabledEffects()) {
                fbuf.writeUtf(eff, 64);
            }
            fbuf.writeVarInt(val.skyLevel());
            fbuf.writeBoolean(val.skyInstalled());
            fbuf.writeVarInt(val.potionPlayerLevel());
            fbuf.writeVarInt(val.potionEnemyLevel());
            fbuf.writeBoolean(val.potionInstalled());
        }
    };

    public LanternUpgradeComponent withSkyInstalled(boolean installed, int mergedSkyLevel) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects,
                Math.max(skyLevel, Mth.clamp(mergedSkyLevel, 0, SKY_MAX_LEVEL)),
                installed,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withPotionInstalled(boolean installed, int mergedPlayerLvl, int mergedEnemyLvl) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects,
                skyLevel, skyInstalled,
                Math.max(potionPlayerLevel, Mth.clamp(mergedPlayerLvl, 0, MAX_LEVEL)),
                Math.max(potionEnemyLevel, Mth.clamp(mergedEnemyLvl, 0, MAX_LEVEL)),
                installed
        );
    }

    public LanternUpgradeComponent upgradePotionPlayer() {
        if (potionPlayerLevel >= MAX_LEVEL) {
            return this;
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects,
                skyLevel, skyInstalled,
                potionPlayerLevel + 1, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent upgradePotionEnemy() {
        if (potionEnemyLevel >= MAX_LEVEL) {
            return this;
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects,
                skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel + 1, potionInstalled
        );
    }

    public LanternUpgradeComponent upgradeSky() {
        if (skyLevel >= SKY_MAX_LEVEL) {
            return this;
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel + 1, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent toggleEffectEnabled(String effectId) {
        if (effectId == null || effectId.isEmpty() || "omni".equals(effectId)) {
            return this;
        }
        List<String> updated = new ArrayList<>(disabledEffects);
        if (updated.contains(effectId)) {
            updated.remove(effectId);
        } else {
            updated.add(effectId);
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, updated, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent upgradeAmethyst() {
        if (amethystLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = amethystLevel + 1;
        return new LanternUpgradeComponent(
                nextLvl, maxAmethystRadius(nextLvl), trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withAmethystRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, newRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent toggleTrackedOre(String oreKey) {
        if ("ALL".equals(oreKey) || oreKey == null || oreKey.isEmpty()) {
            return new LanternUpgradeComponent(
                    amethystLevel, amethystRadius, List.of(), customParticleColor, oreColors,
                    blazeLevel, blazeRadius, blazeDropString,
                    soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                    potionPlayerLevel, potionEnemyLevel, potionInstalled
            );
        }
        List<String> updated = new ArrayList<>(trackedOres);
        if (updated.contains(oreKey)) {
            updated.remove(oreKey);
        } else {
            updated.add(oreKey);
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, updated, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withCustomParticleColor(int color) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, color, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withOreColor(String oreKey, int rgb) {
        if (oreKey == null || oreKey.isEmpty()) {
            return this;
        }
        Map<String, Integer> updated = new LinkedHashMap<>(oreColors);
        if (rgb < 0) {
            updated.remove(oreKey);
        } else {
            updated.put(oreKey, rgb & 0xFFFFFF);
        }
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, updated,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent upgradeBlaze() {
        if (blazeLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = blazeLevel + 1;
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                nextLvl, maxBlazeRadius(nextLvl), blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withBlazeRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, newRadius, blazeDropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withBlazeDropString(boolean dropString) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, dropString,
                soulLevel, soulRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent upgradeSoul() {
        if (soulLevel >= MAX_LEVEL) {
            return this;
        }
        int nextLvl = soulLevel + 1;
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                nextLvl, maxSoulRadius(nextLvl), maxSoulStrength(nextLvl), disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withSoulRadius(int newRadius) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, newRadius, soulStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }

    public LanternUpgradeComponent withSoulStrength(int newStrength) {
        return new LanternUpgradeComponent(
                amethystLevel, amethystRadius, trackedOres, customParticleColor, oreColors,
                blazeLevel, blazeRadius, blazeDropString,
                soulLevel, soulRadius, newStrength, disabledEffects, skyLevel, skyInstalled,
                potionPlayerLevel, potionEnemyLevel, potionInstalled
        );
    }
}
