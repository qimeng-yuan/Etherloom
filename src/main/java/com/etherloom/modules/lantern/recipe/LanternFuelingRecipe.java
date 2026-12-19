package com.etherloom.modules.lantern.recipe;

import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Optional;

/**
 * Custom crafting recipe allowing players to refuel any attuned Domain Lantern
 * (including Omni-Domain Lantern with custom Ether Amalgam) directly in the crafting grid.
 * <p>
 * An empty normal Domain Lantern may also be converted into another normal lantern type
 * by combining it with that base fuel; Omni &lt;-&gt; Normal conversion remains strictly forbidden.
 */
public class LanternFuelingRecipe extends CustomRecipe {

    public LanternFuelingRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return analyze(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        FuelingMatch match = analyze(input);
        if (match == null) {
            return ItemStack.EMPTY;
        }

        ItemStack result = match.targetLanternItem() != null
                ? copyAsItem(match.lanternStack(), match.targetLanternItem())
                : match.lanternStack().copyWithCount(1);
        LanternFuelComponent current = DomainLanternItem.getFuelData(result);
        LanternFuelType fuel = match.fuelType();

        if (match.omniEffects() != null) {
            DomainLanternItem.setFuelData(
                    result,
                    current.addOmniFuel(match.omniEffects(), match.totalAddedTicks(), fuel.maxFuelTicks())
            );
        } else {
            DomainLanternItem.setFuelData(
                    result,
                    current.addFuel(fuel.id(), match.totalAddedTicks(), fuel.maxFuelTicks())
            );
        }
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return LanternRecipes.LANTERN_FUELING.get();
    }

    private static FuelingMatch analyze(CraftingContainer input) {
        ItemStack lanternStack = ItemStack.EMPTY;
        DomainLanternItem lanternItem = null;
        LanternFuelType detectedFuel = null;
        List<String> omniEffects = null;
        long totalAddedTicks = 0L;
        int fuelCount = 0;

        for (int i = 0; i < input.getContainerSize(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof DomainLanternItem item) {
                if (!lanternStack.isEmpty()) {
                    return null;
                }
                lanternStack = stack;
                lanternItem = item;
                continue;
            }

            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(stack);
            if (fuelOpt.isEmpty()) {
                return null;
            }

            LanternFuelType fuel = fuelOpt.get();
            if (detectedFuel == null) {
                detectedFuel = fuel;
            } else if (!detectedFuel.id().equals(fuel.id())) {
                return null;
            }

            if (fuel.isOmniOnly()) {
                EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(stack);
                if (!amalgam.isValid()) {
                    return null;
                }
                if (omniEffects == null) {
                    omniEffects = amalgam.effects();
                } else if (!omniEffects.equals(amalgam.effects())) {
                    return null; // Do not mix amalgams with different effect sets in one craft
                }
                totalAddedTicks += amalgam.burnTicks();
            } else {
                totalAddedTicks += fuel.ticksPerIngredient();
            }
            fuelCount++;
        }

        if (lanternItem == null || detectedFuel == null || fuelCount == 0) {
            return null;
        }

        // Sky Lantern strictly forbids manual fueling & fuel switching
        if (lanternItem.isSkyLantern() || "sky".equals(detectedFuel.id())) {
            return null;
        }

        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        int cappedAddedTicks = (int) Math.min(detectedFuel.maxFuelTicks(), totalAddedTicks);

        // Potion Lantern strictly accepts Alchemy Fuel only (no type conversion)
        if (lanternItem.isPotionLantern() || "potion".equals(detectedFuel.id())) {
            if (!lanternItem.supportsFuel(detectedFuel) || !lanternItem.canAcceptFuel(current, detectedFuel)) {
                return null;
            }
            return new FuelingMatch(lanternStack, null, detectedFuel, cappedAddedTicks, null);
        }

        if (lanternItem.isOmniLantern()) {
            if (!detectedFuel.isOmniOnly() || omniEffects == null) {
                return null;
            }
            EtherAmalgamComponent combinedAmalgam = new EtherAmalgamComponent(omniEffects, cappedAddedTicks);
            if (!lanternItem.canAcceptOmniFuel(current, combinedAmalgam, detectedFuel.maxFuelTicks())) {
                return null;
            }
            return new FuelingMatch(lanternStack, null, detectedFuel, cappedAddedTicks, omniEffects);
        }

        // Normal lantern: forbid Omni fuel
        if (detectedFuel.isOmniOnly()) {
            return null;
        }

        // Same fuel type: normal refueling
        if (lanternItem.supportsFuel(detectedFuel)) {
            if (!lanternItem.canAcceptFuel(current, detectedFuel)) {
                return null;
            }
            return new FuelingMatch(lanternStack, null, detectedFuel, cappedAddedTicks, null);
        }

        // Different normal fuel: allowed ONLY when emptied, converting the lantern into that fuel's type
        if (current.hasFuel()) {
            return null;
        }
        Optional<DomainLanternItem> targetItemOpt = LanternItems.findNormalLanternByFuelId(detectedFuel.id());
        if (targetItemOpt.isEmpty()) {
            return null;
        }
        return new FuelingMatch(lanternStack, targetItemOpt.get(), detectedFuel, cappedAddedTicks, null);
    }

    private static ItemStack copyAsItem(ItemStack src, DomainLanternItem target) {
        ItemStack out = new ItemStack(target, 1);
        if (src.hasTag()) { out.setTag(src.getTag().copy()); }
        return out;
    }

    private record FuelingMatch(
            ItemStack lanternStack,
            DomainLanternItem targetLanternItem,
            LanternFuelType fuelType,
            int totalAddedTicks,
            List<String> omniEffects
    ) {
    }
}
