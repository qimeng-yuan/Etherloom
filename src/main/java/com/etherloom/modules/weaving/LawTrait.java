package com.etherloom.modules.weaving;

import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The 12 extractable physical/behavioral Block Laws that can be stripped from vanilla/modded
 * source blocks into Law Threads and grafted onto any target block in the world.
 */
public enum LawTrait {

    BOUNCY("bouncy", 0x4ADE80, List.of(Blocks.SLIME_BLOCK)),
    SLIPPERY("slippery", 0x38BDF8, List.of(Blocks.BLUE_ICE, Blocks.PACKED_ICE, Blocks.ICE)),
    BLASTPROOF("blastproof", 0x8B5CF6, List.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.NETHERITE_BLOCK)),
    GLOWING("glowing", 0xFACC15, List.of(
            Blocks.GLOWSTONE, Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT,
            Blocks.OCHRE_FROGLIGHT, Blocks.VERDANT_FROGLIGHT, Blocks.PEARLESCENT_FROGLIGHT,
            Blocks.LANTERN, Blocks.SOUL_LANTERN
    )),
    THORNS("thorns", 0xF97316, List.of(Blocks.CACTUS, Blocks.MAGMA_BLOCK, Blocks.SWEET_BERRY_BUSH)),
    PHANTOM("phantom", 0x2DD4BF, List.of(Blocks.COBWEB, Blocks.SCAFFOLDING, Blocks.POWDER_SNOW, Blocks.CHORUS_FLOWER, Blocks.CHORUS_PLANT)),
    CLIMBABLE("climbable", 0xA3E635, List.of(
            Blocks.LADDER, Blocks.VINE, Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT,
            Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, Blocks.GLOW_LICHEN
    )),
    SPEEDY("speedy", 0xEC4899, List.of(Blocks.POWERED_RAIL, Blocks.REDSTONE_BLOCK)),
    STICKY("sticky", 0xF59E0B, List.of(Blocks.HONEY_BLOCK, Blocks.SOUL_SAND, Blocks.MUD)),
    CUSHION("cushion", 0xF472B6, List.of(Blocks.HAY_BLOCK, Blocks.WHITE_WOOL, Blocks.WHITE_BED, Blocks.MOSS_BLOCK)),
    FIREPROOF("fireproof", 0xEF4444, List.of(
            Blocks.NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.BASALT, Blocks.POLISHED_BASALT, Blocks.BLACKSTONE
    )),
    UPDRAFT("updraft", 0x60A5FA, List.of(Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.END_ROD));

    public static final int MAX_TRAITS_PER_BLOCK = 3;

    private final String id;
    private final int colorRgb;
    private final List<Block> sourceBlocks;

    LawTrait(String id, int colorRgb, List<Block> sourceBlocks) {
        this.id = id;
        this.colorRgb = colorRgb;
        this.sourceBlocks = sourceBlocks;
    }

    public String id() {
        return id;
    }

    public int colorRgb() {
        return colorRgb;
    }

    public List<Block> sourceBlocks() {
        return sourceBlocks;
    }

    public List<ItemStack> sourceItemStacks() {
        return sourceBlocks.stream()
                .map(Block::asItem)
                .filter(item -> item != Items.AIR)
                .distinct()
                .map(ItemStack::new)
                .toList();
    }

    public Component displayName() {
        return Component.translatable("law_trait.etherloom." + id + ".name");
    }

    public Component shortName() {
        return Component.translatable("law_trait.etherloom." + id + ".short");
    }

    public Component description() {
        return Component.translatable("law_trait.etherloom." + id + ".desc");
    }

    public Component sourceHint() {
        return Component.translatable("law_trait.etherloom." + id + ".sources");
    }

    public Item threadItem() {
        return switch (this) {
            case BOUNCY -> WeavingItems.BOUNCY_LAW_THREAD.get();
            case SLIPPERY -> WeavingItems.SLIPPERY_LAW_THREAD.get();
            case BLASTPROOF -> WeavingItems.BLASTPROOF_LAW_THREAD.get();
            case GLOWING -> WeavingItems.GLOWING_LAW_THREAD.get();
            case THORNS -> WeavingItems.THORNS_LAW_THREAD.get();
            case PHANTOM -> WeavingItems.PHANTOM_LAW_THREAD.get();
            case CLIMBABLE -> WeavingItems.CLIMBABLE_LAW_THREAD.get();
            case SPEEDY -> WeavingItems.SPEEDY_LAW_THREAD.get();
            case STICKY -> WeavingItems.STICKY_LAW_THREAD.get();
            case CUSHION -> WeavingItems.CUSHION_LAW_THREAD.get();
            case FIREPROOF -> WeavingItems.FIREPROOF_LAW_THREAD.get();
            case UPDRAFT -> WeavingItems.UPDRAFT_LAW_THREAD.get();
        };
    }

    /**
     * Checks explicit source block list and block tags (does NOT include generic modded light fallback).
     */
    public boolean matchesExplicitSource(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        for (Block src : sourceBlocks) {
            if (block == src) {
                return true;
            }
        }
        if (this == CUSHION && (state.is(BlockTags.WOOL) || state.is(BlockTags.BEDS))) {
            return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    public boolean matchesSource(BlockState state) {
        if (matchesExplicitSource(state)) {
            return true;
        }
        // Generic modded light-source fallback for GLOWING (uses static state light, never woven light)
        return this == GLOWING && state != null && !state.isAir() && state.getLightEmission() >= 14;
    }

    @Nullable
    @SuppressWarnings("deprecation")
    public static LawTrait fromSourceBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return null;
        }
        // Pass 1: explicit sources & tags take priority (e.g. Campfire -> UPDRAFT, not GLOWING)
        for (LawTrait trait : values()) {
            if (trait.matchesExplicitSource(state)) {
                return trait;
            }
        }
        // Pass 2: generic modded bright light-block fallback -> GLOWING
        if (state.getLightEmission() >= 14) {
            return GLOWING;
        }
        return null;
    }

    @Nullable
    public static LawTrait byId(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (LawTrait trait : values()) {
            if (trait.id.equals(norm)) {
                return trait;
            }
        }
        return null;
    }

    public int bitMask() {
        return 1 << ordinal();
    }

    public static int allTraitsBitMask() {
        int mask = 0;
        for (LawTrait t : values()) {
            mask |= t.bitMask();
        }
        return mask;
    }

    public static int toMask(Iterable<LawTrait> traits) {
        int mask = 0;
        for (LawTrait t : traits) {
            mask |= t.bitMask();
        }
        return mask;
    }

    public static List<LawTrait> fromMask(int mask) {
        if (mask == 0) {
            return List.of();
        }
        ArrayList<LawTrait> out = new ArrayList<>();
        for (LawTrait t : values()) {
            if ((mask & t.bitMask()) != 0) {
                out.add(t);
            }
        }
        return out;
    }
}
