package com.etherloom.core;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Custom block tags used across Etherloom modules.
 */
public final class ModBlockTags {

    /**
     * Ore blocks excluded from Etherloom's Amethyst domain ore tracking while
     * remaining normal {@code #c:ores} blocks for other mods.
     */
    public static final TagKey<Block> AMETHYST_UNTRACKABLE =
            TagKey.create(Registries.BLOCK, ModConstants.id("amethyst_untrackable"));

    /**
     * Extra modded crop blocks explicitly eligible for Verdant Lantern auto-harvest &amp; replant.
     */
    public static final TagKey<Block> VERDANT_HARVESTABLE =
            TagKey.create(Registries.BLOCK, ModConstants.id("verdant_harvestable"));

    /**
     * Blocks excluded from Verdant Lantern growth boost and auto-harvesting.
     */
    public static final TagKey<Block> VERDANT_BLACKLIST =
            TagKey.create(Registries.BLOCK, ModConstants.id("verdant_blacklist"));

    /**
     * Common NeoForge convention crop tag ({@code #c:crops}) for automatic modded crop compatibility.
     */
    public static final TagKey<Block> COMMON_CROPS =
            TagKey.create(Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", "crops"));

    private ModBlockTags() {
    }
}
