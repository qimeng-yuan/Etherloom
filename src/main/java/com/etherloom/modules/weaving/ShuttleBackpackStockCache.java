package com.etherloom.modules.weaving;

import net.minecraft.world.item.Item;

import java.util.Arrays;

/**
 * Client-side mirror of server-resolved Sophisticated Backpack thread quantities
 * for a backpack-linked {@link LawShuttleItem}. Safe to load on both sides.
 */
public final class ShuttleBackpackStockCache {

    private static volatile int blankCount = 0;
    private static volatile int[] traitCounts = new int[LawTrait.values().length];

    private ShuttleBackpackStockCache() {
    }

    public static void update(int blank, int[] traits) {
        blankCount = Math.max(0, blank);
        int len = LawTrait.values().length;
        int[] copy = new int[len];
        if (traits != null) {
            int n = Math.min(len, traits.length);
            for (int i = 0; i < n; i++) {
                copy[i] = Math.max(0, traits[i]);
            }
        }
        traitCounts = copy;
    }

    public static void clear() {
        blankCount = 0;
        int[] zeros = new int[LawTrait.values().length];
        Arrays.fill(zeros, 0);
        traitCounts = zeros;
    }

    public static int getBlankCount() {
        return blankCount;
    }

    public static int getTraitCount(LawTrait trait) {
        int[] arr = traitCounts;
        int idx = trait.ordinal();
        return idx >= 0 && idx < arr.length ? arr[idx] : 0;
    }

    public static int getItemCount(Item item) {
        if (item == WeavingItems.BLANK_LAW_THREAD.get()) {
            return blankCount;
        }
        if (item instanceof LawThreadItem lt && lt.trait() != null) {
            return getTraitCount(lt.trait());
        }
        return 0;
    }
}
