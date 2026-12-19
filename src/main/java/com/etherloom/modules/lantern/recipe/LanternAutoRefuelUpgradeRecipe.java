package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Custom crafting recipe that installs an auto-refuel core onto an attuned Domain Lantern:
 * <ul>
 *   <li>{@link LanternItems#SKY_DOMAIN_LANTERN} strictly requires {@link LanternItems#SKY_AUTO_REFUEL_CORE}</li>
 *   <li>All other attuned lanterns strictly require {@link LanternItems#AUTO_REFUEL_CORE}</li>
 * </ul>
 */
public class LanternAutoRefuelUpgradeRecipe extends CustomRecipe {

    public LanternAutoRefuelUpgradeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return findTargetLantern(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        ItemStack lanternStack = findTargetLantern(input);
        if (lanternStack == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = lanternStack.copyWithCount(1);
        LanternFuelComponent current = DomainLanternItem.getFuelData(result);
        if (result.getItem() instanceof DomainLanternItem dl && dl.isSkyLantern()) {
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(result);
            int cap = u.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(u.skyLevel());
            int ticks = u.isSkyPermanent() ? cap : current.fuelTicks();
            DomainLanternItem.setFuelData(
                    result,
                    new LanternFuelComponent("sky", ticks, cap, current.enabled(), true, java.util.List.of(), current.ambientParticles(), current.backpackLink(), 0)
            );
        } else {
            DomainLanternItem.setFuelData(result, current.withAutoRefuel(true));
        }
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_AUTO_REFUEL_UPGRADE.get();
    }

    private static ItemStack findTargetLantern(CraftingContainer input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        boolean hasNormalCore = false;
        boolean hasSkyCore = false;

        for (int i = 0; i < input.getContainerSize(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem) {
                if (!lanternStack.isEmpty()) {
                    return null;
                }
                lanternStack = stack;
            } else if (stack.is(LanternItems.AUTO_REFUEL_CORE.get())) {
                if (hasNormalCore || hasSkyCore) {
                    return null;
                }
                hasNormalCore = true;
            } else if (stack.is(LanternItems.SKY_AUTO_REFUEL_CORE.get())) {
                if (hasNormalCore || hasSkyCore) {
                    return null;
                }
                hasSkyCore = true;
            } else {
                return null;
            }
        }

        if (lanternStack.isEmpty() || (!hasNormalCore && !hasSkyCore)) {
            return null;
        }

        DomainLanternItem lanternItem = (DomainLanternItem) lanternStack.getItem();
        if (lanternItem.isSkyLantern() && !hasSkyCore) {
            return null; // Sky Lantern MUST use special Sky Auto-Refuel Core
        }
        if (!lanternItem.isSkyLantern() && !hasNormalCore) {
            return null; // Other lanterns use standard Auto-Refuel Core
        }

        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        if (data.autoRefuel()) {
            return null;
        }

        return lanternStack;
    }
}
