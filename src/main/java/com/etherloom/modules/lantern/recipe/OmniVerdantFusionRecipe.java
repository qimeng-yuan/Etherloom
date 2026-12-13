package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Fuses {@code verdant_domain_lantern} into {@code omni_domain_lantern}.
 * Produces the SAME {@code omni_domain_lantern} item with the Verdant module installed
 * (sharing Omni's Ether Amalgam fuel tank), carrying over Verdant tier, radius, toggles, and bound container.
 */
public class OmniVerdantFusionRecipe extends CustomRecipe {

    public OmniVerdantFusionRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return findPair(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        FusionPair pair = findPair(input);
        if (pair == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = pair.omniStack.copyWithCount(1);
        LanternFuelComponent omniFuel = DomainLanternItem.getFuelData(result);
        LanternFuelComponent verdantFuel = DomainLanternItem.getFuelData(pair.verdantStack);
        LanternVerdantComponent omniVerdant = DomainLanternItem.getVerdantData(result);
        LanternVerdantComponent srcVerdant = DomainLanternItem.getVerdantData(pair.verdantStack);

        LanternFuelComponent mergedFuel = omniFuel
                .withAutoRefuel(omniFuel.autoRefuel() || verdantFuel.autoRefuel())
                .withBackpackLink(omniFuel.backpackLink() || verdantFuel.backpackLink());
        LanternVerdantComponent mergedVerdant = omniVerdant.mergedForOmniFusion(srcVerdant);

        DomainLanternItem.setFuelData(result, mergedFuel);
        DomainLanternItem.setVerdantData(result, mergedVerdant);
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.OMNI_VERDANT_FUSION.get();
    }

    private static FusionPair findPair(CraftingInput input) {
        ItemStack omniStack = ItemStack.EMPTY;
        ItemStack verdantStack = ItemStack.EMPTY;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof DomainLanternItem dl) {
                if (dl.isOmniLantern()) {
                    if (!omniStack.isEmpty()) {
                        return null;
                    }
                    omniStack = stack;
                } else if (dl.isVerdantLantern()) {
                    if (!verdantStack.isEmpty()) {
                        return null;
                    }
                    verdantStack = stack;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        }

        if (omniStack.isEmpty() || verdantStack.isEmpty()) {
            return null;
        }
        if (DomainLanternItem.getVerdantData(omniStack).installed()) {
            return null;
        }
        return new FusionPair(omniStack, verdantStack);
    }

    private record FusionPair(ItemStack omniStack, ItemStack verdantStack) {
    }
}
