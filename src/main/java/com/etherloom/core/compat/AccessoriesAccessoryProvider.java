package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Soft-dependency runtime bridge for wisp-forest Accessories API (Fabric 1.21.1).
 * Handles both {@code getEquipped(Predicate)} and {@code getAllEquipped()} variants cleanly.
 */
public final class AccessoriesAccessoryProvider implements AccessoryProvider {

    private final Method getCapabilityMethod;
    private final Method getEquippedPredicateMethod;
    private final Method getAllEquippedMethod;

    private AccessoriesAccessoryProvider(
            Method getCapabilityMethod,
            Method getEquippedPredicateMethod,
            Method getAllEquippedMethod
    ) {
        this.getCapabilityMethod = getCapabilityMethod;
        this.getEquippedPredicateMethod = getEquippedPredicateMethod;
        this.getAllEquippedMethod = getAllEquippedMethod;
    }

    public static Optional<AccessoriesAccessoryProvider> tryCreate() {
        try {
            Class<?> capabilityClass = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
            Method getMethod = null;
            try {
                getMethod = capabilityClass.getMethod("get", LivingEntity.class);
            } catch (NoSuchMethodException ignored) {
                getMethod = capabilityClass.getMethod("getOptionally", LivingEntity.class);
            }

            Method getEquippedPred = null;
            try {
                getEquippedPred = capabilityClass.getMethod("getEquipped", Predicate.class);
            } catch (NoSuchMethodException ignored) {
                // Will fall back to getAllEquipped()
            }

            Method getAllEquipped = null;
            if (getEquippedPred == null) {
                try {
                    getAllEquipped = capabilityClass.getMethod("getAllEquipped");
                } catch (NoSuchMethodException ignored) {
                    // Handled below
                }
            }

            if (getEquippedPred == null && getAllEquipped == null) {
                ModConstants.LOGGER.warn("[Etherloom] Accessories detected, but no getEquipped method found.");
                return Optional.empty();
            }

            ModConstants.LOGGER.info("[Etherloom] Successfully linked with Accessories API.");
            return Optional.of(new AccessoriesAccessoryProvider(getMethod, getEquippedPred, getAllEquipped));
        } catch (Throwable throwable) {
            ModConstants.LOGGER.warn(
                    "[Etherloom] Accessories mod detected, but API bridge failed to bind: {}",
                    throwable.getMessage()
            );
            return Optional.empty();
        }
    }

    @Override
    public String id() {
        return "accessories";
    }

    @Override
    public List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        try {
            Object rawCap = getCapabilityMethod.invoke(null, entity);
            if (rawCap instanceof Optional<?> opt) {
                if (opt.isEmpty()) {
                    return Collections.emptyList();
                }
                rawCap = opt.get();
            }
            if (rawCap == null) {
                return Collections.emptyList();
            }

            Object rawEntries = (getEquippedPredicateMethod != null)
                    ? getEquippedPredicateMethod.invoke(rawCap, predicate)
                    : getAllEquippedMethod.invoke(rawCap);

            if (!(rawEntries instanceof List<?> entryList) || entryList.isEmpty()) {
                return Collections.emptyList();
            }

            List<ItemStack> stacks = new ArrayList<>(entryList.size());
            for (Object entry : entryList) {
                ItemStack stack = extractStack(entry);
                if (stack != null && !stack.isEmpty() && predicate.test(stack)) {
                    stacks.add(stack);
                }
            }
            return stacks;
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] Accessories lookup error: {}", throwable.getMessage());
            return Collections.emptyList();
        }
    }

    private static ItemStack extractStack(Object entry) throws ReflectiveOperationException {
        if (entry == null) {
            return null;
        }
        if (entry instanceof ItemStack direct) {
            return direct;
        }
        Class<?> clazz = entry.getClass();
        for (String methodName : new String[]{"stack", "getStack", "getRight", "getSecond"}) {
            try {
                Method m = clazz.getMethod(methodName);
                Object result = m.invoke(entry);
                if (result instanceof ItemStack stack) {
                    return stack;
                }
            } catch (NoSuchMethodException ignored) {
                // Try next accessor name
            }
        }
        return null;
    }
}
