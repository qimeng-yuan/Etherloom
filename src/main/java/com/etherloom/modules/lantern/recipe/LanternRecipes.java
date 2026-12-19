package com.etherloom.modules.lantern.recipe;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class LanternRecipes {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, ModConstants.MOD_ID);

    public static final RegistryObject<RecipeSerializer<LanternFuelingRecipe>> LANTERN_FUELING =
            RECIPE_SERIALIZERS.register("lantern_fueling", () -> new SimpleCraftingRecipeSerializer<>(LanternFuelingRecipe::new));

    public static final RegistryObject<RecipeSerializer<LanternAutoRefuelUpgradeRecipe>> LANTERN_AUTO_REFUEL_UPGRADE =
            RECIPE_SERIALIZERS.register("lantern_auto_refuel_upgrade", () -> new SimpleCraftingRecipeSerializer<>(LanternAutoRefuelUpgradeRecipe::new));

    public static final RegistryObject<RecipeSerializer<EtherAmalgamRecipe>> ETHER_AMALGAM_CRAFTING =
            RECIPE_SERIALIZERS.register("ether_amalgam_crafting", () -> new SimpleCraftingRecipeSerializer<>(EtherAmalgamRecipe::new));

    public static final RegistryObject<RecipeSerializer<OmniSkyFusionRecipe>> OMNI_SKY_FUSION =
            RECIPE_SERIALIZERS.register("omni_sky_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniSkyFusionRecipe::new));

    public static final RegistryObject<RecipeSerializer<OmniPotionFusionRecipe>> OMNI_POTION_FUSION =
            RECIPE_SERIALIZERS.register("omni_potion_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniPotionFusionRecipe::new));

    public static final RegistryObject<RecipeSerializer<OmniVerdantFusionRecipe>> OMNI_VERDANT_FUSION =
            RECIPE_SERIALIZERS.register("omni_verdant_fusion", () -> new SimpleCraftingRecipeSerializer<>(OmniVerdantFusionRecipe::new));

    public static final RegistryObject<RecipeSerializer<LanternBackpackUpgradeRecipe>> LANTERN_BACKPACK_UPGRADE =
            RECIPE_SERIALIZERS.register("lantern_backpack_upgrade", () -> new SimpleCraftingRecipeSerializer<>(LanternBackpackUpgradeRecipe::new));

    private LanternRecipes() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_SERIALIZERS.register(modEventBus);
    }
}
