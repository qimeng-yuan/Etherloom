package com.etherloom.modules.weaving;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * The 6 extractable physical/behavioral Block Laws that can be stripped from vanilla/modded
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
    PHANTOM("phantom", 0x2DD4BF, List.of(Blocks.COBWEB, Blocks.SCAFFOLDING, Blocks.POWDER_SNOW, Blocks.CHORUS_FLOWER, Blocks.CHORUS_PLANT));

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
        };
    }

    public boolean matchesSource(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        for (Block src : sourceBlocks) {
            if (block == src) {
                return true;
            }
        }
        // Also support generic modded light sources for GLOWING
        if (this == GLOWING && state.getLightEmission() >= 14) {
            return true;
        }
        return false;
    }

    @Nullable
    public static LawTrait fromSourceBlock(BlockState state) {
        for (LawTrait trait : values()) {
            if (trait.matchesSource(state)) {
                return trait;
            }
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
        java.util.ArrayList<LawTrait> out = new java.util.ArrayList<>();
        for (LawTrait t : values()) {
            if ((mask & t.bitMask()) != 0) {
                out.add(t);
            }
        }
        return out;
    }
}
