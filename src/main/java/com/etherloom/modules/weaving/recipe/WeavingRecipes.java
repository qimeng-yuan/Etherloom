package com.etherloom.modules.weaving.recipe;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom crafting recipe serializers for the Law Weaving module.
 */
public final class WeavingRecipes {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ModConstants.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<CounterfeitEmeraldRecipe>> COUNTERFEIT_EMERALD =
            RECIPE_SERIALIZERS.register("counterfeit_emerald", () -> new SimpleCraftingRecipeSerializer<>(CounterfeitEmeraldRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<EmeraldStringRecipe>> EMERALD_STRING_CRAFTING =
            RECIPE_SERIALIZERS.register("emerald_string_crafting", () -> new SimpleCraftingRecipeSerializer<>(EmeraldStringRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<EmeraldFishingRodRecipe>> EMERALD_FISHING_ROD_CRAFTING =
            RECIPE_SERIALIZERS.register("emerald_fishing_rod_crafting", EmeraldFishingRodRecipe.Serializer::new);

    private WeavingRecipes() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_SERIALIZERS.register(modEventBus);
    }
}
