package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Soft-dependency runtime bridge for wisp-forest Accessories API on NeoForge 1.21.1.
 * Supports both querying and replacing equipped stacks in any Accessories slot.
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
            Method getMethod;
            try {
                getMethod = capabilityClass.getMethod("get", LivingEntity.class);
            } catch (NoSuchMethodException ignored) {
                getMethod = capabilityClass.getMethod("getOptionally", LivingEntity.class);
            }

            Method getEquippedPred = null;
            try {
                getEquippedPred = capabilityClass.getMethod("getEquipped", Predicate.class);
            } catch (NoSuchMethodException ignored) {
                // Fall back to getAllEquipped()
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
            ModConstants.LOGGER.warn("[Etherloom] Accessories detected, but API bridge failed to bind: {}", throwable.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String id() {
        return "accessories";
    }

    @Override
    public List<EquippedSlot> findEquippedSlots(LivingEntity entity, Predicate<ItemStack> predicate) {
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

            List<EquippedSlot> slots = new ArrayList<>(entryList.size());
            for (Object entry : entryList) {
                ItemStack stack = extractStack(entry);
                if (stack != null && !stack.isEmpty() && predicate.test(stack)) {
                    Object slotReference = extractSlotReference(entry);
                    slots.add(new AccessoriesEquippedSlot(slotReference, stack));
                }
            }
            return slots;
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
            Method m = tryMethod(clazz, methodName);
            if (m != null) {
                Object result = m.invoke(entry);
                if (result instanceof ItemStack stack) {
                    return stack;
                }
            }
        }
        return null;
    }

    private static Object extractSlotReference(Object entry) throws ReflectiveOperationException {
        if (entry == null || entry instanceof ItemStack) {
            return null;
        }
        Class<?> clazz = entry.getClass();
        for (String methodName : new String[]{"reference", "getReference", "getLeft", "getFirst"}) {
            Method m = tryMethod(clazz, methodName);
            if (m != null) {
                Object result = m.invoke(entry);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static Method tryMethod(Class<?> clazz, String name, Class<?>... params) {
        try {
            return clazz.getMethod(name, params);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static final class AccessoriesEquippedSlot implements EquippedSlot {
        private final Object slotReference;
        private ItemStack cachedStack;

        private AccessoriesEquippedSlot(Object slotReference, ItemStack initialStack) {
            this.slotReference = slotReference;
            this.cachedStack = initialStack;
        }

        @Override
        public ItemStack get() {
            return cachedStack;
        }

        @Override
        public boolean set(ItemStack newStack) {
            if (slotReference == null) {
                return false;
            }
            try {
                // Direct Accessories 1.21 SlotReference#setStack(ItemStack)
                Method setStack = tryMethod(slotReference.getClass(), "setStack", ItemStack.class);
                if (setStack != null) {
                    Object res = setStack.invoke(slotReference, newStack);
                    if (!(res instanceof Boolean b) || b) {
                        this.cachedStack = newStack;
                        return true;
                    }
                }

                // Fallback via slotContainer().getAccessories().setItem(slot(), newStack)
                Method containerMethod = tryMethod(slotReference.getClass(), "slotContainer");
                Method slotIndexMethod = tryMethod(slotReference.getClass(), "slot");
                if (containerMethod != null && slotIndexMethod != null) {
                    Object container = containerMethod.invoke(slotReference);
                    Object slotIdx = slotIndexMethod.invoke(slotReference);
                    if (container != null && slotIdx instanceof Integer index) {
                        Method getAcc = tryMethod(container.getClass(), "getAccessories");
                        if (getAcc != null) {
                            Object inv = getAcc.invoke(container);
                            if (inv != null) {
                                Method setItem = tryMethod(inv.getClass(), "setItem", int.class, ItemStack.class);
                                if (setItem != null) {
                                    setItem.invoke(inv, index, newStack);
                                    this.cachedStack = newStack;
                                    return true;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable throwable) {
                ModConstants.LOGGER.warn("[Etherloom] Failed to replace Accessories slot stack: {}", throwable.getMessage());
            }
            return false;
        }
    }
}
