package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Installs {@link LanternItems#BACKPACK_FEED_MODULE} onto any attuned {@link DomainLanternItem}
 * OR {@link LawShuttleItem}, enabling direct fuel/thread drawing from Sophisticated Backpacks.
 */
public class LanternBackpackUpgradeRecipe extends CustomRecipe {

    public LanternBackpackUpgradeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return findTarget(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        ItemStack targetStack = findTarget(input);
        if (targetStack == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = targetStack.copyWithCount(1);
        if (result.getItem() instanceof DomainLanternItem) {
            LanternFuelComponent current = DomainLanternItem.getFuelData(result);
            DomainLanternItem.setFuelData(result, current.withBackpackLink(true));
        } else if (result.getItem() instanceof LawShuttleItem) {
            ShuttleConfig current = LawShuttleItem.getConfig(result);
            LawShuttleItem.setConfig(result, current.withBackpackLinked(true));
        }
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_BACKPACK_UPGRADE.get();
    }

    private static ItemStack findTarget(CraftingContainer input) {
        ItemStack targetStack = ItemStack.EMPTY;
        boolean hasModule = false;

        for (int i = 0; i < input.getContainerSize(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof DomainLanternItem || stack.getItem() instanceof LawShuttleItem) {
                if (!targetStack.isEmpty()) {
                    return null;
                }
                targetStack = stack;
            } else if (stack.is(LanternItems.BACKPACK_FEED_MODULE.get())) {
                if (hasModule) {
                    return null;
                }
                hasModule = true;
            } else {
                return null;
            }
        }

        if (targetStack.isEmpty() || !hasModule) {
            return null;
        }
        if (targetStack.getItem() instanceof DomainLanternItem
                && DomainLanternItem.getFuelData(targetStack).backpackLink()) {
            return null;
        }
        if (targetStack.getItem() instanceof LawShuttleItem
                && LawShuttleItem.getConfig(targetStack).backpackLinked()) {
            return null;
        }
        return targetStack;
    }
}
