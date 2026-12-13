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
 * Installs {@link LanternItems#BACKPACK_FEED_MODULE} onto any attuned {@link DomainLanternItem},
 * enabling the lantern to pull fuel directly from Sophisticated Backpacks carried by the player.
 */
public class LanternBackpackUpgradeRecipe extends CustomRecipe {

    public LanternBackpackUpgradeRecipe(CraftingBookCategory category) {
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
        DomainLanternItem.setFuelData(result, current.withBackpackLink(true));
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_BACKPACK_UPGRADE.get();
    }

    private static ItemStack findTargetLantern(CraftingInput input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        boolean hasModule = false;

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
            } else if (stack.is(LanternItems.BACKPACK_FEED_MODULE.get())) {
                if (hasModule) {
                    return null;
                }
                hasModule = true;
            } else {
                return null;
            }
        }

        if (lanternStack.isEmpty() || !hasModule) {
            return null;
        }
        if (DomainLanternItem.getFuelData(lanternStack).backpackLink()) {
            return null;
        }
        return lanternStack;
    }
}
