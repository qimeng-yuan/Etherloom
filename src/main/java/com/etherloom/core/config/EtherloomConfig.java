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

    private static final ModConfigSpec.BooleanValue SKY_OVERFLOW_COMPRESSED_FALLBACK;
    private static final ModConfigSpec.ConfigValue<String> SKY_LAST_QUARTER_PRIORITY;

    private static final ModConfigSpec.BooleanValue WEAVE_VISION_ENABLED;
    private static final ModConfigSpec.ConfigValue<Integer> WEAVE_VISION_MASK;
    private static final ModConfigSpec.BooleanValue WEAVE_VEIL_AFFECTS_OPS;
    private static final ModConfigSpec.BooleanValue WEAVE_HUD_ENABLED;
    private static final ModConfigSpec.ConfigValue<Integer> WEAVE_HUD_POS_X;
    private static final ModConfigSpec.ConfigValue<Integer> WEAVE_HUD_POS_Y;
    private static final ModConfigSpec.ConfigValue<Integer> WEAVE_HUD_SCALE;

    private static final ModConfigSpec.ConfigValue<String> GUI_THEME_MODE;

    public static final String PRIORITY_COMPRESSED_FIRST = "compressed_first";
    public static final String PRIORITY_FEATHER_FIRST = "feather_first";

    public static final String GUI_THEME_AUTO = "auto";
    public static final String GUI_THEME_DAY = "day";
    public static final String GUI_THEME_NIGHT = "night";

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

        builder.push("sky_charging");
        SKY_OVERFLOW_COMPRESSED_FALLBACK = builder.define("allow_compressed_overflow_fallback", false);
        SKY_LAST_QUARTER_PRIORITY = builder.define("last_quarter_priority", PRIORITY_COMPRESSED_FIRST, EtherloomConfig::isValidLastQuarterPriority);
        builder.pop();

        builder.push("weaving_vision");
        WEAVE_VISION_ENABLED = builder.define("goggles_enabled", true);
        WEAVE_VISION_MASK = builder.define("visible_traits_mask", 4095, EtherloomConfig::isValidVisionMask);
        builder.pop();

        builder.push("weaving_veil");
        WEAVE_VEIL_AFFECTS_OPS = builder.define("affects_ops", false);
        builder.pop();

        builder.push("weaving_hud");
        WEAVE_HUD_ENABLED = builder.define("enabled", true);
        WEAVE_HUD_POS_X = builder.define("pos_x", 50, EtherloomConfig::isValidPercent);
        WEAVE_HUD_POS_Y = builder.define("pos_y", 56, EtherloomConfig::isValidPercent);
        WEAVE_HUD_SCALE = builder.define("scale", 100, EtherloomConfig::isValidScale);
        builder.pop();

        builder.push("gui_theme");
        GUI_THEME_MODE = builder.define("mode", GUI_THEME_AUTO, EtherloomConfig::isValidGuiThemeMode);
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

    private static boolean isValidVisionMask(Object value) {
        return value instanceof Integer i && i >= 0 && i <= 65535;
    }

    private static boolean isValidLastQuarterPriority(Object value) {
        return value instanceof String s
                && (PRIORITY_COMPRESSED_FIRST.equals(s) || PRIORITY_FEATHER_FIRST.equals(s));
    }

    private static boolean isValidGuiThemeMode(Object value) {
        return value instanceof String s
                && (GUI_THEME_AUTO.equals(s) || GUI_THEME_DAY.equals(s) || GUI_THEME_NIGHT.equals(s));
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

    public static boolean isSkyOverflowCompressedFallback() {
        return SPEC.isLoaded() && SKY_OVERFLOW_COMPRESSED_FALLBACK.get();
    }

    public static void setSkyOverflowCompressedFallback(boolean allow) {
        if (SPEC.isLoaded() && SKY_OVERFLOW_COMPRESSED_FALLBACK.get() != allow) {
            SKY_OVERFLOW_COMPRESSED_FALLBACK.set(allow);
            SPEC.save();
        }
    }

    public static String getSkyLastQuarterPriority() {
        if (!SPEC.isLoaded()) {
            return PRIORITY_COMPRESSED_FIRST;
        }
        String val = SKY_LAST_QUARTER_PRIORITY.get();
        return PRIORITY_FEATHER_FIRST.equals(val) ? PRIORITY_FEATHER_FIRST : PRIORITY_COMPRESSED_FIRST;
    }

    public static boolean isSkyLastQuarterFeatherFirst() {
        return PRIORITY_FEATHER_FIRST.equals(getSkyLastQuarterPriority());
    }

    public static void setSkyLastQuarterPriority(String priority) {
        String normalized = PRIORITY_FEATHER_FIRST.equals(priority)
                ? PRIORITY_FEATHER_FIRST
                : PRIORITY_COMPRESSED_FIRST;
        if (SPEC.isLoaded() && !normalized.equals(SKY_LAST_QUARTER_PRIORITY.get())) {
            SKY_LAST_QUARTER_PRIORITY.set(normalized);
            SPEC.save();
        }
    }

    public static boolean isWeaveVisionEnabled() {
        return !SPEC.isLoaded() || WEAVE_VISION_ENABLED.get();
    }

    public static void setWeaveVisionEnabled(boolean enabled) {
        if (SPEC.isLoaded() && WEAVE_VISION_ENABLED.get() != enabled) {
            WEAVE_VISION_ENABLED.set(enabled);
            SPEC.save();
        }
    }

    public static int getWeaveVisionMask() {
        return SPEC.isLoaded() ? Math.max(0, WEAVE_VISION_MASK.get()) : 4095;
    }

    public static void setWeaveVisionMask(int mask) {
        int clamped = Math.max(0, mask & 65535);
        if (SPEC.isLoaded() && WEAVE_VISION_MASK.get() != clamped) {
            WEAVE_VISION_MASK.set(clamped);
            SPEC.save();
        }
    }

    public static boolean isWeaveVeilAffectsOps() {
        return SPEC.isLoaded() && WEAVE_VEIL_AFFECTS_OPS.get();
    }

    public static boolean isWeaveHudEnabled() {
        return !SPEC.isLoaded() || WEAVE_HUD_ENABLED.get();
    }

    public static void setWeaveHudEnabled(boolean enabled) {
        if (SPEC.isLoaded() && WEAVE_HUD_ENABLED.get() != enabled) {
            WEAVE_HUD_ENABLED.set(enabled);
            SPEC.save();
        }
    }

    public static int getWeaveHudX() {
        return SPEC.isLoaded() ? Mth.clamp(WEAVE_HUD_POS_X.get(), 0, 100) : 50;
    }

    public static int getWeaveHudY() {
        return SPEC.isLoaded() ? Mth.clamp(WEAVE_HUD_POS_Y.get(), 0, 100) : 56;
    }

    public static int getWeaveHudScale() {
        return SPEC.isLoaded() ? Mth.clamp(WEAVE_HUD_SCALE.get(), 50, 200) : 100;
    }

    public static float getWeaveHudScaleFactor() {
        return getWeaveHudScale() / 100.0f;
    }

    public static void setWeaveHudPosition(int xPercent, int yPercent) {
        int cx = Mth.clamp(xPercent, 0, 100);
        int cy = Mth.clamp(yPercent, 0, 100);
        if (SPEC.isLoaded()) {
            boolean changed = WEAVE_HUD_POS_X.get() != cx || WEAVE_HUD_POS_Y.get() != cy;
            if (changed) {
                WEAVE_HUD_POS_X.set(cx);
                WEAVE_HUD_POS_Y.set(cy);
                SPEC.save();
            }
        }
    }

    public static void setWeaveHudScale(int scalePercent) {
        int cs = Mth.clamp(scalePercent, 50, 200);
        if (SPEC.isLoaded() && WEAVE_HUD_SCALE.get() != cs) {
            WEAVE_HUD_SCALE.set(cs);
            SPEC.save();
        }
    }

    public static String getGuiThemeMode() {
        if (!SPEC.isLoaded()) {
            return GUI_THEME_AUTO;
        }
        String val = GUI_THEME_MODE.get();
        if (GUI_THEME_DAY.equals(val) || GUI_THEME_NIGHT.equals(val)) {
            return val;
        }
        return GUI_THEME_AUTO;
    }

    public static void setGuiThemeMode(String mode) {
        String normalized = switch (mode == null ? "" : mode) {
            case GUI_THEME_DAY -> GUI_THEME_DAY;
            case GUI_THEME_NIGHT -> GUI_THEME_NIGHT;
            default -> GUI_THEME_AUTO;
        };
        if (SPEC.isLoaded() && !normalized.equals(GUI_THEME_MODE.get())) {
            GUI_THEME_MODE.set(normalized);
            SPEC.save();
        }
    }

    public static String cycleGuiThemeMode() {
        String next = switch (getGuiThemeMode()) {
            case GUI_THEME_AUTO -> GUI_THEME_DAY;
            case GUI_THEME_DAY -> GUI_THEME_NIGHT;
            default -> GUI_THEME_AUTO;
        };
        setGuiThemeMode(next);
        return next;
    }
}
