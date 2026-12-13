package com.etherloom.modules.lantern.recipe;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom crafting recipe serializers for the Lantern module.
 */
public final class LanternRecipes {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ModConstants.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LanternFuelingRecipe>> LANTERN_FUELING =
            RECIPE_SERIALIZERS.register("lantern_fueling", () -> new SimpleCraftingRecipeSerializer<>(LanternFuelingRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LanternAutoRefuelUpgradeRecipe>> LANTERN_AUTO_REFUEL_UPGRADE =
            RECIPE_SERIALIZERS.register("lantern_auto_refuel_upgrade", () -> new SimpleCraftingRecipeSerializer<>(LanternAutoRefuelUpgradeRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<EtherAmalgamRecipe>> ETHER_AMALGAM_CRAFTING =
            RECIPE_SERIALIZERS.register("ether_amalgam_crafting", () -> new SimpleCraftingRecipeSerializer<>(EtherAmalgamRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<OmniSkyFusionRecipe>> OMNI_SKY_FUSION =
            RECIPE_SERIALIZERS.register("omni_sky_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniSkyFusionRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<OmniPotionFusionRecipe>> OMNI_POTION_FUSION =
            RECIPE_SERIALIZERS.register("omni_potion_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniPotionFusionRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<OmniVerdantFusionRecipe>> OMNI_VERDANT_FUSION =
            RECIPE_SERIALIZERS.register("omni_verdant_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniVerdantFusionRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LanternBackpackUpgradeRecipe>> LANTERN_BACKPACK_UPGRADE =
            RECIPE_SERIALIZERS.register("lantern_backpack_upgrade", () -> new SimpleCraftingRecipeSerializer<>(LanternBackpackUpgradeRecipe::new));

    private LanternRecipes() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_SERIALIZERS.register(modEventBus);
    }
}
