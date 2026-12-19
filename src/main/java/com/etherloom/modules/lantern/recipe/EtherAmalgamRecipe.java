package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.OmniDomainFuel;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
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
 * Supports:
 * <ul>
 *   <li>Synthesizing a fresh amalgam from any count (1..9) and combination of base fuels</li>
 *   <li>Upgrading an already-crafted {@code EtherAmalgamItem} by combining it with additional
 *       base fuel(s) (or another amalgam) to add new effects and stack burn duration</li>
 * </ul>
 * Yields to vanilla's 2x2 Amethyst Block recipe to prevent conflicts.
 */
public class EtherAmalgamRecipe extends CustomRecipe {

    public EtherAmalgamRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return analyze(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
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

    private static AmalgamMatch analyze(CraftingContainer input) {
        Set<String> effects = new LinkedHashSet<>();
        long totalTicks = 0L;
        int totalItems = 0;
        int amalgamCount = 0;
        int baseFuelCount = 0;
        boolean allAmethyst = true;

        for (int i = 0; i < input.getContainerSize(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.is(LanternItems.ETHER_AMALGAM.get())) {
                EtherAmalgamComponent existing = EtherAmalgamItem.getAmalgamData(stack);
                if (!existing.isValid()) {
                    return null;
                }
                effects.addAll(existing.effects());
                totalTicks += existing.burnTicks();
                amalgamCount++;
                totalItems++;
                allAmethyst = false;
                continue;
            }

            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(stack);
            if (fuelOpt.isEmpty() || fuelOpt.get().isOmniOnly() || fuelOpt.get().isSpecialStandalone()) {
                return null;
            }

            LanternFuelType fuel = fuelOpt.get();
            effects.add(fuel.id());
            totalTicks += fuel.ticksPerIngredient();
            baseFuelCount++;
            totalItems++;

            if (!stack.is(Items.AMETHYST_SHARD)) {
                allAmethyst = false;
            }
        }

        if (totalItems == 0 || effects.isEmpty()) {
            return null;
        }

        // Prevent no-op recrafting a single amalgam by itself
        if (amalgamCount == 1 && baseFuelCount == 0) {
            return null;
        }

        // Preserve vanilla 2x2 Amethyst Block crafting recipe
        if (allAmethyst && totalItems == 4 && input.getWidth() == 2 && input.getHeight() == 2) {
            return null;
        }

        int cappedTicks = (int) Math.min(OmniDomainFuel.MAX_FUEL_TICKS, totalTicks);
        return new AmalgamMatch(new ArrayList<>(effects), cappedTicks);
    }

    private record AmalgamMatch(List<String> effects, int totalBurnTicks) {
    }
}
