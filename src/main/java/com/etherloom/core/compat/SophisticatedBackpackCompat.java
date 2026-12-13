package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Zero-hard-dependency integration bridge for Sophisticated Backpacks ({@code sophisticatedbackpacks}).
 * <p>
 * Discovers backpacks carried in the player's inventory, offhand, armor chestplate slot,
 * and Curios/Accessories slots, then counts or extracts matching fuel stacks safely through
 * NeoForge {@link IItemHandler} (with reflective {@code BackpackWrapper} fallback).
 */
public final class SophisticatedBackpackCompat {

    public static final String MOD_ID = "sophisticatedbackpacks";

    private static boolean initialized = false;
    private static boolean loaded = false;
    private static Method wrapperFromStackMethod = null;
    private static Method wrapperGetInventoryHandlerMethod = null;

    private SophisticatedBackpackCompat() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        loaded = ModList.get().isLoaded(MOD_ID);
        if (!loaded) {
            return;
        }

        try {
            Class<?> wrapperClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"
            );
            wrapperFromStackMethod = wrapperClass.getMethod("fromStack", ItemStack.class);
            Class<?> iWrapperClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper"
            );
            wrapperGetInventoryHandlerMethod = iWrapperClass.getMethod("getInventoryHandler");
        } catch (Throwable ignored) {
            // NeoForge ItemHandler capability remains the primary path even if internal class names shift
        }

        ModConstants.LOGGER.info("[Etherloom] Sophisticated Backpacks detected — backpack fuel-link integration enabled.");
    }

    public static boolean isLoaded() {
        return loaded || ModList.get().isLoaded(MOD_ID);
    }

    public static boolean isSophisticatedBackpack(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return MOD_ID.equals(id.getNamespace()) && id.getPath().contains("backpack");
    }

    /**
     * Counts all items matching {@code predicate} stored inside Sophisticated Backpacks carried by {@code player}.
     */
    public static int countMatching(Player player, Predicate<ItemStack> predicate) {
        if (!isLoaded() || player == null) {
            return 0;
        }
        int total = 0;
        for (IItemHandler handler : collectBackpackHandlers(player)) {
            total += countInHandler(handler, predicate, 0);
        }
        return total;
    }

    /**
     * Extracts 1 matching item from the first Sophisticated Backpack carried by {@code player} that contains one.
     * Uses {@link IItemHandler#extractItem(int, int, boolean)} so Sophisticated Core persists storage changes properly.
     */
    public static Optional<ItemStack> extractOneMatching(Player player, Predicate<ItemStack> predicate) {
        if (!isLoaded() || player == null) {
            return Optional.empty();
        }
        for (IItemHandler handler : collectBackpackHandlers(player)) {
            Optional<ItemStack> extracted = extractOneFromHandler(handler, predicate, 0);
            if (extracted.isPresent()) {
                return extracted;
            }
        }
        return Optional.empty();
    }

    public static boolean consumeOne(Player player, Predicate<ItemStack> predicate) {
        return extractOneMatching(player, predicate).isPresent();
    }

    private static int countInHandler(IItemHandler handler, Predicate<ItemStack> predicate, int depth) {
        int total = 0;
        int slots = handler.getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (predicate.test(stack)) {
                total += stack.getCount();
            } else if (depth < 1 && isSophisticatedBackpack(stack)) {
                IItemHandler nested = resolveHandler(stack);
                if (nested != null) {
                    total += countInHandler(nested, predicate, depth + 1);
                }
            }
        }
        return total;
    }

    private static Optional<ItemStack> extractOneFromHandler(
            IItemHandler handler,
            Predicate<ItemStack> predicate,
            int depth
    ) {
        int slots = handler.getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (predicate.test(stack)) {
                ItemStack simulated = handler.extractItem(slot, 1, true);
                if (!simulated.isEmpty() && predicate.test(simulated)) {
                    ItemStack extracted = handler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        return Optional.of(extracted);
                    }
                }
            } else if (depth < 1 && isSophisticatedBackpack(stack)) {
                IItemHandler nested = resolveHandler(stack);
                if (nested != null) {
                    Optional<ItemStack> fromNested = extractOneFromHandler(nested, predicate, depth + 1);
                    if (fromNested.isPresent()) {
                        return fromNested;
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static List<IItemHandler> collectBackpackHandlers(Player player) {
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<IItemHandler> handlers = new ArrayList<>();

        for (ItemStack stack : player.getInventory().items) {
            tryAddBackpackHandler(stack, seen, handlers);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            tryAddBackpackHandler(stack, seen, handlers);
        }
        for (ItemStack stack : player.getInventory().armor) {
            tryAddBackpackHandler(stack, seen, handlers);
        }
        for (ItemStack stack : AccessoryCompat.findAllEquipped(player, SophisticatedBackpackCompat::isSophisticatedBackpack)) {
            tryAddBackpackHandler(stack, seen, handlers);
        }
        return handlers;
    }

    private static void tryAddBackpackHandler(
            ItemStack stack,
            Set<ItemStack> seen,
            List<IItemHandler> out
    ) {
        if (!isSophisticatedBackpack(stack) || !seen.add(stack)) {
            return;
        }
        IItemHandler handler = resolveHandler(stack);
        if (handler != null && handler.getSlots() > 0) {
            out.add(handler);
        }
    }

    private static IItemHandler resolveHandler(ItemStack backpackStack) {
        try {
            IItemHandler cap = backpackStack.getCapability(Capabilities.ItemHandler.ITEM);
            if (cap != null) {
                return cap;
            }
        } catch (Throwable ignored) {
        }

        if (wrapperFromStackMethod != null && wrapperGetInventoryHandlerMethod != null) {
            try {
                Object wrapper = wrapperFromStackMethod.invoke(null, backpackStack);
                if (wrapper != null) {
                    Object handler = wrapperGetInventoryHandlerMethod.invoke(wrapper);
                    if (handler instanceof IItemHandler itemHandler) {
                        return itemHandler;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
