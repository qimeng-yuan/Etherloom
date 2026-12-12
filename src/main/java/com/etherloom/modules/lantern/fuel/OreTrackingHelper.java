package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModBlockTags;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic ore discovery and filter matching supporting BOTH vanilla and modded ores
 * registered under NeoForge's {@code #c:ores} tag hierarchy.
 */
public final class OreTrackingHelper {

    private OreTrackingHelper() {
    }

    /**
     * Collects all selectable ore categories from {@code #c:ores}.
     * Blocks sharing a conventional sub-tag (such as {@code #c:ores/diamond} or {@code #c:ores/osmium})
     * are grouped cleanly into a single selectable entry; standalone modded ores fall back to their block ID.
     */
    public static List<OreOption> collectAvailableOreOptions() {
        Map<String, OreOption> grouped = new LinkedHashMap<>();

        for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(Tags.Blocks.ORES)) {
            if (holder.is(ModBlockTags.AMETHYST_UNTRACKABLE)) {
                continue; // Etherloom upgrade ores cannot be tracked by Amethyst
            }
            Block block = holder.value();
            ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
            if (blockId == null) {
                continue;
            }

            String subTagKey = holder.tags()
                    .map(TagKey::location)
                    .filter(loc -> "c".equals(loc.getNamespace()) && loc.getPath().startsWith("ores/"))
                    .map(loc -> "#" + loc)
                    .sorted()
                    .findFirst()
                    .orElse(null);

            String key = subTagKey != null ? subTagKey : blockId.toString();
            ItemStack icon = new ItemStack(block);
            Component name = block.getName();

            if (!grouped.containsKey(key)) {
                grouped.put(key, new OreOption(key, name, icon));
            } else if (!blockId.getPath().contains("deepslate")) {
                // Prefer regular stone variant as the representative icon/title over deepslate variant
                grouped.put(key, new OreOption(key, name, icon));
            }
        }

        List<OreOption> result = new ArrayList<>(grouped.values());
        result.sort(Comparator.comparing(opt -> opt.key().startsWith("#c:ores/") ? "0_" + opt.key() : "1_" + opt.key()));
        return result;
    }

    /**
     * Returns true if {@code state} matches the active ore filter list.
     * An empty filter list matches every block in {@code #c:ores}.
     */
    public static boolean matchesFilter(BlockState state, List<String> trackedOres) {
        if (!state.is(Tags.Blocks.ORES) || state.is(ModBlockTags.AMETHYST_UNTRACKABLE)) {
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

    public record OreOption(String key, Component displayName, ItemStack icon) {
    }
}
