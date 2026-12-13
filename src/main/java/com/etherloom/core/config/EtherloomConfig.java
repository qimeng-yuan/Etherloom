package com.etherloom.core.config;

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

        SPEC = builder.build();
    }

    private EtherloomConfig() {
    }

    private static boolean isValidCost(Object value) {
        return value instanceof Integer i && i >= 1 && i <= 6400;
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
}
