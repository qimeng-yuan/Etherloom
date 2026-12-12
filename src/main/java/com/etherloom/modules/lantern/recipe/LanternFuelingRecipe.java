package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * Custom crafting recipe allowing players to top up any attuned Domain Lantern
 * with compatible fuel items directly in the crafting grid.
 */
public class LanternFuelingRecipe extends CustomRecipe {

    public LanternFuelingRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return analyze(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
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
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_FUELING.get();
    }

    private static FuelingMatch analyze(CraftingInput input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        DomainLanternItem lanternItem = null;
        LanternFuelType detectedFuel = null;
        int fuelCount = 0;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem item) {
                if (!lanternStack.isEmpty()) {
                    return null;
                }
                lanternStack = stack;
                lanternItem = item;
                continue;
            }

            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(stack);
            if (fuelOpt.isEmpty()) {
                return null;
            }

            LanternFuelType fuel = fuelOpt.get();
            if (detectedFuel == null) {
                detectedFuel = fuel;
            } else if (!detectedFuel.id().equals(fuel.id())) {
                return null;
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
