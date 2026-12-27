package com.etherloom.modules.weaving.recipe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Shaped crafting recipe for the Emerald Fishing Rod that preserves all enchantments
 * from the input vanilla Fishing Rod.
 */
public class EmeraldFishingRodRecipe extends ShapedRecipe {

    public EmeraldFishingRodRecipe(
            String group,
            CraftingBookCategory category,
            ShapedRecipePattern pattern,
            ItemStack result,
            boolean showNotification
    ) {
        super(group, category, pattern, result, showNotification);
    }

    private static EmeraldFishingRodRecipe fromShaped(ShapedRecipe shaped) {
        return new EmeraldFishingRodRecipe(
                shaped.getGroup(),
                shaped.category(),
                shaped.pattern,
                shaped.getResultItem(null),
                shaped.showNotification()
        );
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        for (int i = 0; i < input.size(); i++) {
            ItemStack ingredient = input.getItem(i);
            if (ingredient.is(Items.FISHING_ROD)) {
                ItemEnchantments enchants = ingredient.get(DataComponents.ENCHANTMENTS);
                if (enchants != null && !enchants.isEmpty()) {
                    result.set(DataComponents.ENCHANTMENTS, enchants);
                }
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WeavingRecipes.EMERALD_FISHING_ROD_CRAFTING.get();
    }

    public static final class Serializer implements RecipeSerializer<EmeraldFishingRodRecipe> {

        private static final MapCodec<EmeraldFishingRodRecipe> CODEC =
                ShapedRecipe.Serializer.CODEC.xmap(EmeraldFishingRodRecipe::fromShaped, r -> r);

        private static final StreamCodec<RegistryFriendlyByteBuf, EmeraldFishingRodRecipe> STREAM_CODEC =
                ShapedRecipe.Serializer.STREAM_CODEC.map(EmeraldFishingRodRecipe::fromShaped, r -> r);

        @Override
        public MapCodec<EmeraldFishingRodRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, EmeraldFishingRodRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
