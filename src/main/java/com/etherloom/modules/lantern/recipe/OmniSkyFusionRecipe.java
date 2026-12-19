package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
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
 * Fuses a core-installed {@code sky_domain_lantern} into an {@code omni_domain_lantern}.
 * Produces the SAME {@code omni_domain_lantern} item with Sky Flight enabled as a built-in module
 * (no new lantern item type created), preserving all Omni fuel, upgrades, and carrying over Sky tier &amp; charge.
 */
public class OmniSkyFusionRecipe extends CustomRecipe {

    public OmniSkyFusionRecipe(ResourceLocation id, CraftingBookCategory category) {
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
        LanternUpgradeComponent skyUpgrades = DomainLanternItem.getUpgradeData(pair.skyStack);
        LanternFuelComponent omniFuel = DomainLanternItem.getFuelData(result);
        LanternFuelComponent skyFuel = DomainLanternItem.getFuelData(pair.skyStack);

        LanternUpgradeComponent mergedUpgrades = omniUpgrades.withSkyInstalled(true, skyUpgrades.skyLevel());
        int cap = mergedUpgrades.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(mergedUpgrades.skyLevel());
        int carriedSkyTicks = mergedUpgrades.isSkyPermanent() ? cap : Math.min(cap, skyFuel.fuelTicks());

        LanternFuelComponent mergedFuel = omniFuel
                .withOmniSkyTicks(Math.max(omniFuel.skyTicks(), carriedSkyTicks))
                .withBackpackLink(omniFuel.backpackLink() || skyFuel.backpackLink());

        DomainLanternItem.setUpgradeData(result, mergedUpgrades);
        DomainLanternItem.setFuelData(result, mergedFuel);
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.OMNI_SKY_FUSION.get();
    }

    private static FusionPair findPair(CraftingContainer input) {
        ItemStack omniStack = ItemStack.EMPTY;
        ItemStack skyStack = ItemStack.EMPTY;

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
                } else if (dl.isSkyLantern()) {
                    if (!skyStack.isEmpty()) {
                        return null;
                    }
                    skyStack = stack;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        }

        if (omniStack.isEmpty() || skyStack.isEmpty()) {
            return null;
        }
        // Sky Lantern MUST have its special auto-refuel core installed before fusion
        if (!DomainLanternItem.getFuelData(skyStack).autoRefuel()) {
            return null;
        }
        // Do not allow fusing twice into the same Omni Lantern
        if (DomainLanternItem.getUpgradeData(omniStack).skyInstalled()) {
            return null;
        }
        return new FusionPair(omniStack, skyStack);
    }

    private record FusionPair(ItemStack omniStack, ItemStack skyStack) {
    }
}
