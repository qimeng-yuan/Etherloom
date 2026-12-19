package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModBlockTags;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.general.GeneralBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic ore discovery, filter matching, and per-ore color resolution supporting BOTH
 * vanilla and modded ores registered under NeoForge's {@code #c:ores} tag hierarchy.
 */
public final class OreTrackingHelper {

    public static final int DEFAULT_AMETHYST_RGB = 0xB366FF;

    private OreTrackingHelper() {
    }

    /**
     * Collects all selectable ore categories from {@code #c:ores}, excluding blocks marked
     * {@code etherloom:amethyst_untrackable}.
     */
    public static List<OreOption> collectAvailableOreOptions() {
        Map<String, OreOption> grouped = new LinkedHashMap<>();

        boolean allowUpgradeOres = EtherloomConfig.isAmethystDetectUpgradeOres();
        for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(Tags.Blocks.ORES)) {
            if (!allowUpgradeOres && holder.is(ModBlockTags.AMETHYST_UNTRACKABLE)) {
                continue; // Etherloom upgrade ores are excluded unless developer mode enables them
            }
            Block block = holder.value();
            ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
            if (blockId == null) {
                continue;
            }

            String subTagKey = holder.tags()
                    .map(TagKey::location)
                    .filter(loc -> ("forge".equals(loc.getNamespace()) || "c".equals(loc.getNamespace()))
                            && loc.getPath().startsWith("ores/"))
                    .map(loc -> "#" + loc)
                    .sorted()
                    .findFirst()
                    .orElse(null);

            String key = subTagKey != null ? subTagKey : blockId.toString();
            ItemStack icon = new ItemStack(block);
            Component name = block.getName();
            int defaultColor = resolveStaticOreColorRgb(block);

            if (!grouped.containsKey(key)) {
                grouped.put(key, new OreOption(key, name, icon, defaultColor));
            } else if (!blockId.getPath().contains("deepslate")) {
                // Prefer regular stone variant as representative icon/title over deepslate variant
                grouped.put(key, new OreOption(key, name, icon, defaultColor));
            }
        }

        List<OreOption> result = new ArrayList<>(grouped.values());
        result.sort(Comparator.comparing(opt ->
                (opt.key().startsWith("#forge:ores/") || opt.key().startsWith("#c:ores/"))
                        ? "0_" + opt.key()
                        : "1_" + opt.key()));
        return result;
    }

    /**
     * Returns true if {@code state} matches the active ore filter list.
     * An empty filter list matches every trackable block in {@code #c:ores}.
     */
    public static boolean matchesFilter(BlockState state, List<String> trackedOres) {
        if (!state.is(Tags.Blocks.ORES)) {
            return false;
        }
        if (!EtherloomConfig.isAmethystDetectUpgradeOres() && state.is(ModBlockTags.AMETHYST_UNTRACKABLE)) {
            return false;
        }
        if (trackedOres == null || trackedOres.isEmpty()) {
            return true;
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String blockIdStr = blockId != null ? blockId.toString() : "";

        for (String filter : trackedOres) {
            if (filter.startsWith("#")) {
                ResourceLocation tagLoc = ResourceLocation.tryParse(filter.substring(1));
                if (tagLoc != null) {
                    TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagLoc);
                    if (state.is(tagKey)) {
                        return true;
                    }
                }
            } else if (filter.equals(blockIdStr)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves a custom per-ore RGB color from {@code oreColors} for {@code state},
     * checking exact block ID first and then conventional ore tags (e.g. {@code #c:ores/diamond}).
     *
     * @return {@code 0x000000..0xFFFFFF} if matched, or {@code -1} if no custom override exists
     */
    public static int resolveCustomOreColor(BlockState state, Map<String, Integer> oreColors) {
        if (oreColors == null || oreColors.isEmpty()) {
            return -1;
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId != null) {
            Integer direct = oreColors.get(blockId.toString());
            if (direct != null && direct >= 0) {
                return direct & 0xFFFFFF;
            }
        }

        for (Map.Entry<String, Integer> entry : oreColors.entrySet()) {
            String key = entry.getKey();
            Integer rgb = entry.getValue();
            if (key == null || !key.startsWith("#") || rgb == null || rgb < 0) {
                continue;
            }
            ResourceLocation tagLoc = ResourceLocation.tryParse(key.substring(1));
            if (tagLoc != null && state.is(TagKey.create(Registries.BLOCK, tagLoc))) {
                return rgb & 0xFFFFFF;
            }
        }
        return -1;
    }

    /**
     * Resolves the automatic natural RGB color for an ore block in the world (client &amp; server safe).
     */
    public static int resolveDefaultOreColorRgb(BlockGetter level, BlockPos pos, BlockState state) {
        int known = resolveKnownVanillaColor(state.getBlock());
        if (known >= 0) {
            return known;
        }
        int mapColor = state.getMapColor(level, pos).col;
        if (mapColor != 0 && mapColor != 0x707070 && mapColor != 0x646464) {
            return mapColor;
        }
        return DEFAULT_AMETHYST_RGB;
    }

    /**
     * Client-safe natural color lookup (without requiring a world BlockPos) for UI swatches.
     */
    public static int resolveStaticOreColorRgb(Block block) {
        int known = resolveKnownVanillaColor(block);
        if (known >= 0) {
            return known;
        }
        int mapColor = block.defaultMapColor().col;
        if (mapColor != 0 && mapColor != 0x707070 && mapColor != 0x646464) {
            return mapColor;
        }
        return DEFAULT_AMETHYST_RGB;
    }

    private static int resolveKnownVanillaColor(Block block) {
        if (block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE) return 0x2E2E32;
        if (block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE) return 0xDFB89B;
        if (block == Blocks.COPPER_ORE || block == Blocks.DEEPSLATE_COPPER_ORE) return 0xE37C4C;
        if (block == Blocks.GOLD_ORE || block == Blocks.DEEPSLATE_GOLD_ORE || block == Blocks.NETHER_GOLD_ORE) return 0xFCEE4B;
        if (block == Blocks.REDSTONE_ORE || block == Blocks.DEEPSLATE_REDSTONE_ORE) return 0xFF2424;
        if (block == Blocks.LAPIS_ORE || block == Blocks.DEEPSLATE_LAPIS_ORE) return 0x265BE6;
        if (block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE) return 0x4AEEDD;
        if (block == Blocks.EMERALD_ORE || block == Blocks.DEEPSLATE_EMERALD_ORE) return 0x17DD62;
        if (block == Blocks.NETHER_QUARTZ_ORE) return 0xF0ECE4;
        if (block == Blocks.ANCIENT_DEBRIS) return 0x8C583A;
        if (block == GeneralBlocks.ASTRAL_ORE.get() || block == GeneralBlocks.DEEPSLATE_ASTRAL_ORE.get()) return 0xC084FC;
        if (block == GeneralBlocks.EMBER_ORE.get() || block == GeneralBlocks.DEEPSLATE_EMBER_ORE.get()) return 0xFB923C;
        if (block == GeneralBlocks.SOULSTONE_ORE.get() || block == GeneralBlocks.DEEPSLATE_SOULSTONE_ORE.get()) return 0x22D3EE;
        if (block == GeneralBlocks.SKY_ORE.get() || block == GeneralBlocks.DEEPSLATE_SKY_ORE.get()) return 0x38BDF8;
        return -1;
    }

    public record OreOption(String key, Component displayName, ItemStack icon, int defaultColorRgb) {
    }
}
