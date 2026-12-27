package com.etherloom.modules.weaving.recipe;

import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Shapeless 3x3 crafting recipe:
 * {@code 4× Emerald Law Thread} + {@code 4× String} + {@code 1× Law Shuttle} → {@code 1× Emerald String}.
 * Preserves the {@code Law Shuttle} intact in the crafting grid with all components.
 */
public class EmeraldStringRecipe extends CustomRecipe {

    public EmeraldStringRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return findShuttleSlot(input) >= 0;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (findShuttleSlot(input) < 0) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(WeavingItems.EMERALD_STRING.get());
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        int shuttleSlot = findShuttleSlot(input);
        if (shuttleSlot >= 0) {
            remaining.set(shuttleSlot, input.getItem(shuttleSlot).copyWithCount(1));
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 9;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WeavingRecipes.EMERALD_STRING_CRAFTING.get();
    }

    private static int findShuttleSlot(CraftingInput input) {
        int shuttleSlot = -1;
        int emeraldThreads = 0;
        int strings = 0;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(WeavingItems.LAW_SHUTTLE.get())) {
                if (shuttleSlot != -1) {
                    return -1;
                }
                shuttleSlot = i;
            } else if (stack.is(WeavingItems.EMERALD_LAW_THREAD.get())) {
                emeraldThreads++;
            } else if (stack.is(Items.STRING)) {
                strings++;
            } else {
                return -1;
            }
        }

        if (shuttleSlot == -1 || emeraldThreads != 4 || strings != 4) {
            return -1;
        }
        return shuttleSlot;
    }
}
