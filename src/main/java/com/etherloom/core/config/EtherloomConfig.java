package com.etherloom.core.config;

import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common NeoForge configuration ({@code config/etherloom-common.toml}).
 * Intentionally uses {@code define(...)} without comments so the generated TOML stays comment-free.
 */
public final class EtherloomConfig {

    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.ConfigValue<Integer> UPGRADE_COST_LV1;
    private static final ModConfigSpec.ConfigValue<Integer> UPGRADE_COST_LV2;
    private static final ModConfigSpec.ConfigValue<Integer> UPGRADE_COST_LV3;
    private static final ModConfigSpec.ConfigValue<Integer> UPGRADE_COST_LV4;

    private static final ModConfigSpec.BooleanValue DEV_AMETHYST_DETECT_UPGRADE_ORES;

    private static final ModConfigSpec.ConfigValue<Integer> FLIGHT_HUD_POS_X;
    private static final ModConfigSpec.ConfigValue<Integer> FLIGHT_HUD_POS_Y;
    private static final ModConfigSpec.ConfigValue<Integer> FLIGHT_HUD_SCALE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("upgrade_core_cost");
        UPGRADE_COST_LV1 = builder.define("level_1", 1, EtherloomConfig::isValidCost);
        UPGRADE_COST_LV2 = builder.define("level_2", 4, EtherloomConfig::isValidCost);
        UPGRADE_COST_LV3 = builder.define("level_3", 16, EtherloomConfig::isValidCost);
        UPGRADE_COST_LV4 = builder.define("level_4", 32, EtherloomConfig::isValidCost);
        builder.pop();

        builder.push("developer_mode");
        DEV_AMETHYST_DETECT_UPGRADE_ORES = builder.define("amethyst_detect_upgrade_ores", false);
        builder.pop();

        builder.push("flight_hud");
        FLIGHT_HUD_POS_X = builder.define("pos_x", 50, EtherloomConfig::isValidPercent);
        FLIGHT_HUD_POS_Y = builder.define("pos_y", 82, EtherloomConfig::isValidPercent);
        FLIGHT_HUD_SCALE = builder.define("scale", 100, EtherloomConfig::isValidScale);
        builder.pop();

        SPEC = builder.build();
    }

    private EtherloomConfig() {
    }

    private static boolean isValidCost(Object value) {
        return value instanceof Integer i && i >= 1 && i <= 6400;
    }

    private static boolean isValidPercent(Object value) {
        return value instanceof Integer i && i >= 0 && i <= 100;
    }

    private static boolean isValidScale(Object value) {
        return value instanceof Integer i && i >= 50 && i <= 200;
    }

    public static int getUpgradeCost(int currentLevel) {
        if (!SPEC.isLoaded()) {
            return defaultUpgradeCost(currentLevel);
        }
        int val = switch (currentLevel) {
            case 0 -> UPGRADE_COST_LV1.get();
            case 1 -> UPGRADE_COST_LV2.get();
            case 2 -> UPGRADE_COST_LV3.get();
            case 3 -> UPGRADE_COST_LV4.get();
            default -> UPGRADE_COST_LV4.get();
        };
        return Math.max(1, val);
    }

    private static int defaultUpgradeCost(int currentLevel) {
        return switch (currentLevel) {
            case 0 -> 1;
            case 1 -> 4;
            case 2 -> 16;
            case 3 -> 32;
            default -> 32;
        };
    }

    public static boolean isAmethystDetectUpgradeOres() {
        return SPEC.isLoaded() && DEV_AMETHYST_DETECT_UPGRADE_ORES.get();
    }

    public static int getFlightHudX() {
        return SPEC.isLoaded() ? Mth.clamp(FLIGHT_HUD_POS_X.get(), 0, 100) : 50;
    }

    public static int getFlightHudY() {
        return SPEC.isLoaded() ? Mth.clamp(FLIGHT_HUD_POS_Y.get(), 0, 100) : 82;
    }

    public static int getFlightHudScale() {
        return SPEC.isLoaded() ? Mth.clamp(FLIGHT_HUD_SCALE.get(), 50, 200) : 100;
    }

    public static float getFlightHudScaleFactor() {
        return getFlightHudScale() / 100.0f;
    }

    /**
     * Updates flight HUD coordinates in memory and persists them directly to
     * {@code config/etherloom-common.toml} (bidirectional sync between file and in-game UI).
     */
    public static void setFlightHudPosition(int xPercent, int yPercent) {
        int cx = Mth.clamp(xPercent, 0, 100);
        int cy = Mth.clamp(yPercent, 0, 100);
        if (SPEC.isLoaded()) {
            boolean changed = FLIGHT_HUD_POS_X.get() != cx || FLIGHT_HUD_POS_Y.get() != cy;
            if (changed) {
                FLIGHT_HUD_POS_X.set(cx);
                FLIGHT_HUD_POS_Y.set(cy);
                SPEC.save();
            }
        }
    }

    /**
     * Updates flight HUD scale percentage (50..200) in memory and persists directly to
     * {@code config/etherloom-common.toml}.
     */
    public static void setFlightHudScale(int scalePercent) {
        int cs = Mth.clamp(scalePercent, 50, 200);
        if (SPEC.isLoaded() && FLIGHT_HUD_SCALE.get() != cs) {
            FLIGHT_HUD_SCALE.set(cs);
            SPEC.save();
        }
    }
}
