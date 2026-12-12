package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Custom crafting recipe that installs an {@link LanternItems#AUTO_REFUEL_CORE}
 * onto any attuned Domain Lantern, preserving its current fuel state.
 */
public class LanternAutoRefuelUpgradeRecipe extends CustomRecipe {

    public LanternAutoRefuelUpgradeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return findTargetLantern(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack lanternStack = findTargetLantern(input);
        if (lanternStack == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = lanternStack.copyWithCount(1);
        LanternFuelComponent current = DomainLanternItem.getFuelData(result);
        DomainLanternItem.setFuelData(result, current.withAutoRefuel(true));
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_AUTO_REFUEL_UPGRADE.get();
    }

    private static ItemStack findTargetLantern(CraftingInput input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        boolean hasCore = false;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem) {
                if (!lanternStack.isEmpty()) {
                    return null;
                }
                lanternStack = stack;
            } else if (stack.is(LanternItems.AUTO_REFUEL_CORE.get())) {
                if (hasCore) {
                    return null;
                }
                hasCore = true;
            } else {
                return null;
            }
        }

        if (lanternStack.isEmpty() || !hasCore) {
            return null;
        }

        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        if (data.autoRefuel()) {
            return null;
        }

        return lanternStack;
    }
}
