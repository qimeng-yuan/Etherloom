package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.World;

import java.util.Optional;

/**
 * Special crafting recipe allowing players to load or top up any Domain Lantern
 * with compatible fuel items directly in the crafting grid.
 * <p>
 * Example: Empty {@code domain_lantern} + Soul Sand -> {@code 光域提灯·魂火}.
 */
public class LanternFuelingRecipe extends SpecialCraftingRecipe {

    public LanternFuelingRecipe(CraftingRecipeCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingRecipeInput input, World world) {
        return analyze(input) != null;
    }

    @Override
    public ItemStack craft(CraftingRecipeInput input, RegistryWrapper.WrapperLookup lookup) {
        FuelingMatch match = analyze(input);
        if (match == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = match.lanternStack().copyWithCount(1);
        LanternFuelComponent current = DomainLanternItem.getFuelData(result);
        LanternFuelType fuel = match.fuelType();
        int totalAdded = match.fuelCount() * fuel.ticksPerIngredient();

        DomainLanternItem.setFuelData(
                result,
                current.addFuel(fuel.id(), totalAdded, fuel.maxFuelTicks())
        );
        return result;
    }

    @Override
    public boolean fits(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_FUELING;
    }

    private static FuelingMatch analyze(CraftingRecipeInput input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        DomainLanternItem lanternItem = null;
        LanternFuelType detectedFuel = null;
        int fuelCount = 0;

        for (int i = 0; i < input.getSize(); i++) {
            ItemStack stack = input.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem item) {
                if (!lanternStack.isEmpty()) {
                    return null; // Only one lantern per craft
                }
                lanternStack = stack;
                lanternItem = item;
                continue;
            }

            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(stack);
            if (fuelOpt.isEmpty()) {
                return null; // Unknown item in grid
            }

            LanternFuelType fuel = fuelOpt.get();
            if (detectedFuel == null) {
                detectedFuel = fuel;
            } else if (!detectedFuel.id().equals(fuel.id())) {
                return null; // Cannot mix different fuel types in one craft
            }
            fuelCount++;
        }

        if (lanternItem == null || detectedFuel == null || fuelCount == 0) {
            return null;
        }

        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        if (!lanternItem.canAcceptFuel(current, detectedFuel)) {
            return null;
        }

        return new FuelingMatch(lanternStack, detectedFuel, fuelCount);
    }

    private record FuelingMatch(ItemStack lanternStack, LanternFuelType fuelType, int fuelCount) {
    }
}
