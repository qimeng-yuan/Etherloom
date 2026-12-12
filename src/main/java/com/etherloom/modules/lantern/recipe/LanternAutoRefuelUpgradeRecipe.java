package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.World;

/**
 * Special crafting recipe that installs an {@link LanternItems#AUTO_REFUEL_CORE}
 * onto any Domain Lantern (including the Omni-Domain Lantern), preserving fuel state.
 */
public class LanternAutoRefuelUpgradeRecipe extends SpecialCraftingRecipe {

    public LanternAutoRefuelUpgradeRecipe(CraftingRecipeCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingRecipeInput input, World world) {
        return findTargetLantern(input) != null;
    }

    @Override
    public ItemStack craft(CraftingRecipeInput input, RegistryWrapper.WrapperLookup lookup) {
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
    public boolean fits(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_AUTO_REFUEL_UPGRADE;
    }

    private static ItemStack findTargetLantern(CraftingRecipeInput input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        boolean hasCore = false;

        for (int i = 0; i < input.getSize(); i++) {
            ItemStack stack = input.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem) {
                if (!lanternStack.isEmpty()) {
                    return null;
                }
                lanternStack = stack;
            } else if (stack.isOf(LanternItems.AUTO_REFUEL_CORE)) {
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
            return null; // Already upgraded
        }

        return lanternStack;
    }
}
