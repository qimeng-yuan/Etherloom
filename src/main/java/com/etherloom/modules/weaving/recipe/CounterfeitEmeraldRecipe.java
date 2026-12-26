package com.etherloom.modules.weaving.recipe;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * Shapeless crafting recipe:
 * {@code Emerald Law Thread} + {@code Law Shuttle} + any single item (other than Fake Emerald,
 * Law Shuttle, or Emerald Law Thread) → {@code 1× Fake Emerald}.
 * <p>
 * Keeps the {@code Law Shuttle} intact with all components, consumes 1 durability from the
 * {@code Emerald Law Thread} (max 64, breaks on the 64th craft), and consumes the 3rd item completely.
 */
public class CounterfeitEmeraldRecipe extends CustomRecipe {

    public CounterfeitEmeraldRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return findSlots(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (findSlots(input) == null) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(WeavingItems.FAKE_EMERALD.get());
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        MatchSlots slots = findSlots(input);
        if (slots == null) {
            return remaining;
        }

        // Preserve Law Shuttle intact with all data components
        ItemStack shuttle = input.getItem(slots.shuttleSlot);
        remaining.set(slots.shuttleSlot, shuttle.copyWithCount(1));

        // Consume 1 durability from the Emerald Law Thread; breaks cleanly at max damage (64)
        ItemStack thread = input.getItem(slots.threadSlot).copyWithCount(1);
        int nextDamage = thread.getDamageValue() + 1;
        if (nextDamage < thread.getMaxDamage()) {
            thread.setDamageValue(nextDamage);
            remaining.set(slots.threadSlot, thread);
        } else {
            Player crafter = CommonHooks.getCraftingPlayer();
            if (crafter != null) {
                EtherloomTriggers.award(crafter, EtherloomTriggers.EMERALD_THREAD_WORN_OUT);
            }
        }

        // The 3rd arbitrary item is fully transmuted into the Fake Emerald (no container remainder)
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 3;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WeavingRecipes.COUNTERFEIT_EMERALD.get();
    }

    private static MatchSlots findSlots(CraftingInput input) {
        int shuttleSlot = -1;
        int threadSlot = -1;
        int materialSlot = -1;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(WeavingItems.LAW_SHUTTLE.get())) {
                if (shuttleSlot != -1) {
                    return null;
                }
                shuttleSlot = i;
            } else if (stack.is(WeavingItems.EMERALD_LAW_THREAD.get())) {
                if (threadSlot != -1 || stack.getDamageValue() >= stack.getMaxDamage()) {
                    return null;
                }
                threadSlot = i;
            } else {
                if (materialSlot != -1 || stack.is(WeavingItems.FAKE_EMERALD.get())) {
                    return null;
                }
                materialSlot = i;
            }
        }

        if (shuttleSlot == -1 || threadSlot == -1 || materialSlot == -1) {
            return null;
        }
        return new MatchSlots(shuttleSlot, threadSlot, materialSlot);
    }

    private record MatchSlots(int shuttleSlot, int threadSlot, int materialSlot) {
    }
}
