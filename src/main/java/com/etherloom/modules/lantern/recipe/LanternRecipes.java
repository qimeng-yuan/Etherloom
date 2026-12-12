package com.etherloom.modules.lantern.recipe;

import com.etherloom.core.ModConstants;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialRecipeSerializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/**
 * Registers custom crafting recipe serializers for the Lantern module.
 */
public final class LanternRecipes {

    public static final RecipeSerializer<LanternFuelingRecipe> LANTERN_FUELING = Registry.register(
            Registries.RECIPE_SERIALIZER,
            ModConstants.id("lantern_fueling"),
            new SpecialRecipeSerializer<>(LanternFuelingRecipe::new)
    );

    public static final RecipeSerializer<LanternAutoRefuelUpgradeRecipe> LANTERN_AUTO_REFUEL_UPGRADE = Registry.register(
            Registries.RECIPE_SERIALIZER,
            ModConstants.id("lantern_auto_refuel_upgrade"),
            new SpecialRecipeSerializer<>(LanternAutoRefuelUpgradeRecipe::new)
    );

    private LanternRecipes() {
    }

    public static void initialize() {
        ModConstants.LOGGER.debug("[Etherloom] Registered lantern recipe serializers.");
    }
}
