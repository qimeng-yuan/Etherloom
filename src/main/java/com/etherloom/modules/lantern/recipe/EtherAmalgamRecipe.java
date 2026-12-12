package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.OmniDomainFuel;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Dynamic crafting recipe for {@code EtherAmalgamItem}.
 * <p>
 * Accepts ANY count (1..9) and ANY combination of base lantern fuel ingredients
 * (Soul Sand/Soil, Amethyst Shard, Blaze Powder, Spider Eye), preserving ONLY the
 * effects of the materials placed in the grid and summing their burn durations.
 * Explicitly yields to vanilla's 2x2 Amethyst Block recipe to avoid conflicts.
 */
public class EtherAmalgamRecipe extends CustomRecipe {

    public EtherAmalgamRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return analyze(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        AmalgamMatch match = analyze(input);
        if (match == null) {
            return ItemStack.EMPTY;
        }
        return EtherAmalgamItem.createStack(match.effects(), match.totalBurnTicks());
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 1;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.ETHER_AMALGAM_CRAFTING.get();
    }

    private static AmalgamMatch analyze(CraftingInput input) {
        Set<String> effects = new LinkedHashSet<>();
        long totalTicks = 0L;
        int itemCount = 0;
        boolean allAmethyst = true;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(stack);
            if (fuelOpt.isEmpty() || fuelOpt.get().isOmniOnly()) {
                return null; // Only base fuel ingredients are allowed
            }

            LanternFuelType fuel = fuelOpt.get();
            effects.add(fuel.id());
            totalTicks += fuel.ticksPerIngredient();
            itemCount++;

            if (!stack.is(Items.AMETHYST_SHARD)) {
                allAmethyst = false;
            }
        }

        if (itemCount == 0 || effects.isEmpty()) {
            return null;
        }

        // Preserve vanilla 2x2 Amethyst Block crafting recipe
        if (allAmethyst && itemCount == 4 && input.width() == 2 && input.height() == 2) {
            return null;
        }

        int cappedTicks = (int) Math.min(OmniDomainFuel.MAX_FUEL_TICKS, totalTicks);
        return new AmalgamMatch(new ArrayList<>(effects), cappedTicks);
    }

    private record AmalgamMatch(List<String> effects, int totalBurnTicks) {
    }
}
