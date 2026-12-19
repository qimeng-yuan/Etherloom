package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Fuses {@code potion_domain_lantern} into {@code omni_domain_lantern}.
 * Produces the SAME {@code omni_domain_lantern} item with the Potion module installed
 * (sharing Omni's Ether Amalgam fuel tank), carrying over potion upgrades and stored bottles.
 */
public class OmniPotionFusionRecipe extends CustomRecipe {

    public OmniPotionFusionRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return findPair(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        FusionPair pair = findPair(input);
        if (pair == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = pair.omniStack.copyWithCount(1);
        LanternUpgradeComponent omniUpgrades = DomainLanternItem.getUpgradeData(result);
        LanternUpgradeComponent potionUpgrades = DomainLanternItem.getUpgradeData(pair.potionStack);
        LanternFuelComponent omniFuel = DomainLanternItem.getFuelData(result);
        LanternFuelComponent potionFuel = DomainLanternItem.getFuelData(pair.potionStack);
        LanternPotionComponent potionData = DomainLanternItem.getPotionData(pair.potionStack);

        LanternUpgradeComponent mergedUpgrades = omniUpgrades.withPotionInstalled(
                true,
                potionUpgrades.potionPlayerLevel(),
                potionUpgrades.potionEnemyLevel()
        );
        LanternFuelComponent mergedFuel = omniFuel
                .withAutoRefuel(omniFuel.autoRefuel() || potionFuel.autoRefuel())
                .withBackpackLink(omniFuel.backpackLink() || potionFuel.backpackLink());

        DomainLanternItem.setUpgradeData(result, mergedUpgrades);
        DomainLanternItem.setFuelData(result, mergedFuel);
        DomainLanternItem.setPotionData(result, potionData);
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.OMNI_POTION_FUSION.get();
    }

    private static FusionPair findPair(CraftingContainer input) {
        ItemStack omniStack = ItemStack.EMPTY;
        ItemStack potionStack = ItemStack.EMPTY;

        for (int i = 0; i < input.getContainerSize(); i++) {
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
                } else if (dl.isPotionLantern()) {
                    if (!potionStack.isEmpty()) {
                        return null;
                    }
                    potionStack = stack;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        }

        if (omniStack.isEmpty() || potionStack.isEmpty()) {
            return null;
        }
        if (DomainLanternItem.getUpgradeData(omniStack).potionInstalled()) {
            return null;
        }
        return new FusionPair(omniStack, potionStack);
    }

    private record FusionPair(ItemStack omniStack, ItemStack potionStack) {
    }
}
