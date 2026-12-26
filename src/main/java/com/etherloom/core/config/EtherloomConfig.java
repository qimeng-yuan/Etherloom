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

    private static final ModConfigSpec.ConfigValue<Double> FAKE_EMERALD_DETECTION_CHANCE;
    private static final ModConfigSpec.ConfigValue<Double> MONEY_HAMMER_DISCOUNT_CHANCE;

    public static final String PRIORITY_COMPRESSED_FIRST = "compressed_first";
    public static final String PRIORITY_FEATHER_FIRST = "feather_first";

    public static final String GUI_THEME_AUTO = "auto";
    public static final String GUI_THEME_DAY = "day";
    public static final String GUI_THEME_NIGHT = "night";

    private static volatile RemoteServerSnapshot remoteServerSnapshot = null;

    private record RemoteServerSnapshot(
            int lv1,
            int lv2,
            int lv3,
            int lv4,
            boolean amethystDetectUpgradeOres,
            double fakeEmeraldDetectionChance,
            double moneyHammerDiscountChance
    ) {
    }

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
        WEAVE_VISION_MASK = builder.define("visible_traits_mask", 65535, EtherloomConfig::isValidVisionMask);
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

        builder.push("fake_emerald");
        FAKE_EMERALD_DETECTION_CHANCE = builder.define("detection_chance", 3.0, EtherloomConfig::isValidChancePercent);
        MONEY_HAMMER_DISCOUNT_CHANCE = builder.define("money_hammer_discount_chance", 50.0, EtherloomConfig::isValidChancePercent);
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

    private static boolean isValidChancePercent(Object value) {
        return value instanceof Number n
                && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= 0.0
                && n.doubleValue() <= 100.0;
    }

    public static void applyRemoteServerSync(
            int lv1,
            int lv2,
            int lv3,
            int lv4,
            boolean amethystDetectUpgradeOres,
            double fakeEmeraldDetectionChance,
            double moneyHammerDiscountChance
    ) {
        remoteServerSnapshot = new RemoteServerSnapshot(
                Mth.clamp(lv1, 1, 6400),
                Mth.clamp(lv2, 1, 6400),
                Mth.clamp(lv3, 1, 6400),
                Mth.clamp(lv4, 1, 6400),
                amethystDetectUpgradeOres,
                clampChancePercent(fakeEmeraldDetectionChance),
                clampChancePercent(moneyHammerDiscountChance)
        );
    }

    public static void clearRemoteServerSync() {
        remoteServerSnapshot = null;
    }

    public static int getUpgradeCost(int currentLevel) {
        RemoteServerSnapshot remote = remoteServerSnapshot;
        if (remote != null) {
            return switch (currentLevel) {
                case 0 -> remote.lv1();
                case 1 -> remote.lv2();
                case 2 -> remote.lv3();
                default -> remote.lv4();
            };
        }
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

    public static void setUpgradeCost(int currentLevel, int cost) {
        int clamped = Mth.clamp(cost, 1, 6400);
        if (!SPEC.isLoaded()) {
            return;
        }
        ModConfigSpec.ConfigValue<Integer> target = switch (currentLevel) {
            case 0 -> UPGRADE_COST_LV1;
            case 1 -> UPGRADE_COST_LV2;
            case 2 -> UPGRADE_COST_LV3;
            default -> UPGRADE_COST_LV4;
        };
        if (target.get() != clamped) {
            target.set(clamped);
            SPEC.save();
        }
    }

    public static void setAllUpgradeCosts(int lv1, int lv2, int lv3, int lv4) {
        int c1 = Mth.clamp(lv1, 1, 6400);
        int c2 = Mth.clamp(lv2, 1, 6400);
        int c3 = Mth.clamp(lv3, 1, 6400);
        int c4 = Mth.clamp(lv4, 1, 6400);
        if (!SPEC.isLoaded()) {
            return;
        }
        boolean changed = UPGRADE_COST_LV1.get() != c1
                || UPGRADE_COST_LV2.get() != c2
                || UPGRADE_COST_LV3.get() != c3
                || UPGRADE_COST_LV4.get() != c4;
        if (changed) {
            UPGRADE_COST_LV1.set(c1);
            UPGRADE_COST_LV2.set(c2);
            UPGRADE_COST_LV3.set(c3);
            UPGRADE_COST_LV4.set(c4);
            SPEC.save();
        }
    }

    public static void resetUpgradeCosts() {
        setAllUpgradeCosts(1, 4, 16, 32);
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
        RemoteServerSnapshot remote = remoteServerSnapshot;
        if (remote != null) {
            return remote.amethystDetectUpgradeOres();
        }
        return SPEC.isLoaded() && DEV_AMETHYST_DETECT_UPGRADE_ORES.get();
    }

    public static void setAmethystDetectUpgradeOres(boolean allow) {
        if (SPEC.isLoaded() && DEV_AMETHYST_DETECT_UPGRADE_ORES.get() != allow) {
            DEV_AMETHYST_DETECT_UPGRADE_ORES.set(allow);
            SPEC.save();
        }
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
        return SPEC.isLoaded() ? Math.max(0, WEAVE_VISION_MASK.get()) : 65535;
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

    public static void setWeaveVeilAffectsOps(boolean affectsOps) {
        if (SPEC.isLoaded() && WEAVE_VEIL_AFFECTS_OPS.get() != affectsOps) {
            WEAVE_VEIL_AFFECTS_OPS.set(affectsOps);
            SPEC.save();
        }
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

    private static double clampChancePercent(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        double clamped = Math.max(0.0, Math.min(100.0, value));
        return Math.round(clamped * 100.0) / 100.0;
    }

    public static String formatPercent(double percent) {
        double rounded = clampChancePercent(percent);
        long whole = Math.round(rounded);
        if (Math.abs(rounded - whole) < 1.0e-6) {
            return Long.toString(whole);
        }
        String text = String.format(java.util.Locale.ROOT, "%.2f", rounded);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    public static double getFakeEmeraldDetectionChancePercent() {
        RemoteServerSnapshot remote = remoteServerSnapshot;
        if (remote != null) {
            return remote.fakeEmeraldDetectionChance();
        }
        if (!SPEC.isLoaded()) {
            return 3.0;
        }
        Number val = FAKE_EMERALD_DETECTION_CHANCE.get();
        return val != null ? clampChancePercent(val.doubleValue()) : 3.0;
    }

    public static float getFakeEmeraldDetectionChance() {
        return (float) (getFakeEmeraldDetectionChancePercent() / 100.0);
    }

    public static void setFakeEmeraldDetectionChancePercent(double percent) {
        double clamped = clampChancePercent(percent);
        if (SPEC.isLoaded()) {
            Number cur = FAKE_EMERALD_DETECTION_CHANCE.get();
            if (cur == null || Math.abs(cur.doubleValue() - clamped) > 1.0e-6) {
                FAKE_EMERALD_DETECTION_CHANCE.set(clamped);
                SPEC.save();
            }
        }
    }

    public static double getMoneyHammerDiscountChancePercent() {
        RemoteServerSnapshot remote = remoteServerSnapshot;
        if (remote != null) {
            return remote.moneyHammerDiscountChance();
        }
        if (!SPEC.isLoaded()) {
            return 50.0;
        }
        Number val = MONEY_HAMMER_DISCOUNT_CHANCE.get();
        return val != null ? clampChancePercent(val.doubleValue()) : 50.0;
    }

    public static double getMoneyHammerSurgeChancePercent() {
        return clampChancePercent(100.0 - getMoneyHammerDiscountChancePercent());
    }

    public static float getMoneyHammerDiscountChance() {
        return (float) (getMoneyHammerDiscountChancePercent() / 100.0);
    }

    public static void setMoneyHammerDiscountChancePercent(double percent) {
        double clamped = clampChancePercent(percent);
        if (SPEC.isLoaded()) {
            Number cur = MONEY_HAMMER_DISCOUNT_CHANCE.get();
            if (cur == null || Math.abs(cur.doubleValue() - clamped) > 1.0e-6) {
                MONEY_HAMMER_DISCOUNT_CHANCE.set(clamped);
                SPEC.save();
            }
        }
    }

    public static void resetServerGameplayConfigs() {
        if (!SPEC.isLoaded()) {
            return;
        }
        UPGRADE_COST_LV1.set(1);
        UPGRADE_COST_LV2.set(4);
        UPGRADE_COST_LV3.set(16);
        UPGRADE_COST_LV4.set(32);
        DEV_AMETHYST_DETECT_UPGRADE_ORES.set(false);
        WEAVE_VEIL_AFFECTS_OPS.set(false);
        FAKE_EMERALD_DETECTION_CHANCE.set(3.0);
        MONEY_HAMMER_DISCOUNT_CHANCE.set(50.0);
        SPEC.save();
    }
}
