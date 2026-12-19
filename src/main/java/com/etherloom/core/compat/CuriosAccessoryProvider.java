package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import net.minecraftforge.common.util.LazyOptional;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Soft-dependency runtime bridge for official NeoForge Curios API ({@code top.theillusivec4.curios.api}).
 * Supports both querying and replacing equipped stacks in any Curios slot (including custom slots).
 */
public final class CuriosAccessoryProvider implements AccessoryProvider {

    private final Method getCuriosInventoryMethod;
    private final Method findCuriosMethod;
    private final Method getStacksHandlerMethod;
    private final Method slotResultStackMethod;
    private final Method slotResultContextMethod;

    private CuriosAccessoryProvider(
            Method getCuriosInventoryMethod,
            Method findCuriosMethod,
            Method getStacksHandlerMethod,
            Method slotResultStackMethod,
            Method slotResultContextMethod
    ) {
        this.getCuriosInventoryMethod = getCuriosInventoryMethod;
        this.findCuriosMethod = findCuriosMethod;
        this.getStacksHandlerMethod = getStacksHandlerMethod;
        this.slotResultStackMethod = slotResultStackMethod;
        this.slotResultContextMethod = slotResultContextMethod;
    }

    public static Optional<CuriosAccessoryProvider> tryCreate() {
        try {
            Class<?> curiosApiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Class<?> handlerClass = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            Class<?> slotResultClass = Class.forName("top.theillusivec4.curios.api.SlotResult");

            Method getInventory = curiosApiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Method findCurios = handlerClass.getMethod("findCurios", Predicate.class);
            Method getStacksHandler = tryMethod(handlerClass, "getStacksHandler", String.class);

            Method stackAccessor = tryMethod(slotResultClass, "stack");
            if (stackAccessor == null) {
                stackAccessor = slotResultClass.getMethod("getStack");
            }
            Method contextAccessor = tryMethod(slotResultClass, "slotContext");
            if (contextAccessor == null) {
                contextAccessor = tryMethod(slotResultClass, "getSlotContext");
            }

            ModConstants.LOGGER.info("[Etherloom] Successfully linked with official Curios API.");
            return Optional.of(new CuriosAccessoryProvider(
                    getInventory, findCurios, getStacksHandler, stackAccessor, contextAccessor
            ));
        } catch (Throwable throwable) {
            ModConstants.LOGGER.warn("[Etherloom] Curios detected, but API bridge failed to bind: {}", throwable.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String id() {
        return "curios";
    }

    @Override
    public List<EquippedSlot> findEquippedSlots(LivingEntity entity, Predicate<ItemStack> predicate) {
        try {
            Object rawInventory = getCuriosInventoryMethod.invoke(null, entity);
            Object handler = null;
            if (rawInventory instanceof Optional<?> opt) {
                handler = opt.orElse(null);
            } else if (rawInventory instanceof LazyOptional<?> lazy) {
                handler = lazy.resolve().orElse(null);
            }
            if (handler == null) {
                return Collections.emptyList();
            }
            Object rawResults = findCuriosMethod.invoke(handler, predicate);
            if (!(rawResults instanceof List<?> resultList) || resultList.isEmpty()) {
                return Collections.emptyList();
            }

            List<EquippedSlot> slots = new ArrayList<>(resultList.size());
            for (Object slotResult : resultList) {
                Object stackObj = slotResultStackMethod.invoke(slotResult);
                if (stackObj instanceof ItemStack stack && !stack.isEmpty()) {
                    Object slotContext = slotResultContextMethod != null
                            ? slotResultContextMethod.invoke(slotResult)
                            : null;
                    slots.add(new CuriosEquippedSlot(handler, slotContext, stack, getStacksHandlerMethod));
                }
            }
            return slots;
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] Curios lookup error: {}", throwable.getMessage());
            return Collections.emptyList();
        }
    }

    private static Method tryMethod(Class<?> clazz, String name, Class<?>... params) {
        try {
            return clazz.getMethod(name, params);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static final class CuriosEquippedSlot implements EquippedSlot {
        private final Object handler;
        private final Object slotContext;
        private final Method getStacksHandlerMethod;
        private ItemStack cachedStack;

        private CuriosEquippedSlot(
                Object handler,
                Object slotContext,
                ItemStack initialStack,
                Method getStacksHandlerMethod
        ) {
            this.handler = handler;
            this.slotContext = slotContext;
            this.cachedStack = initialStack;
            this.getStacksHandlerMethod = getStacksHandlerMethod;
        }

        @Override
        public ItemStack get() {
            return cachedStack;
        }

        @Override
        public boolean set(ItemStack newStack) {
            if (slotContext == null || getStacksHandlerMethod == null) {
                return false;
            }
            try {
                String identifier = invokeString(slotContext, "identifier", "getIdentifier");
                Integer index = invokeInt(slotContext, "index", "getIndex");
                boolean cosmetic = invokeBoolean(slotContext, "cosmetic", "isCosmetic");
                if (identifier == null || index == null || index < 0) {
                    return false;
                }

                Object optStacksHandler = getStacksHandlerMethod.invoke(handler, identifier);
                if (!(optStacksHandler instanceof Optional<?> opt) || opt.isEmpty()) {
                    return false;
                }
                Object stacksHandler = opt.get();
                Method dynamicGetter = tryMethod(stacksHandler.getClass(), cosmetic ? "getCosmeticStacks" : "getStacks");
                if (dynamicGetter == null) {
                    return false;
                }
                Object dynamicHandler = dynamicGetter.invoke(stacksHandler);
                if (dynamicHandler == null) {
                    return false;
                }
                Method setStackInSlot = tryMethod(dynamicHandler.getClass(), "setStackInSlot", int.class, ItemStack.class);
                if (setStackInSlot == null) {
                    return false;
                }
                setStackInSlot.invoke(dynamicHandler, index, newStack);
                this.cachedStack = newStack;
                return true;
            } catch (Throwable throwable) {
                ModConstants.LOGGER.warn("[Etherloom] Failed to replace Curios slot stack: {}", throwable.getMessage());
                return false;
            }
        }

        private static String invokeString(Object target, String... names) throws ReflectiveOperationException {
            for (String name : names) {
                Method m = tryMethod(target.getClass(), name);
                if (m != null) {
                    Object val = m.invoke(target);
                    if (val instanceof String s) {
                        return s;
                    }
                }
            }
            return null;
        }

        private static Integer invokeInt(Object target, String... names) throws ReflectiveOperationException {
            for (String name : names) {
                Method m = tryMethod(target.getClass(), name);
                if (m != null) {
                    Object val = m.invoke(target);
                    if (val instanceof Integer i) {
                        return i;
                    }
                }
            }
            return null;
        }

        private static boolean invokeBoolean(Object target, String... names) throws ReflectiveOperationException {
            for (String name : names) {
                Method m = tryMethod(target.getClass(), name);
                if (m != null) {
                    Object val = m.invoke(target);
                    if (val instanceof Boolean b) {
                        return b;
                    }
                }
            }
            return false;
        }
    }
}
