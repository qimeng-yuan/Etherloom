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

    private ModBlockTags() {
    }
}
