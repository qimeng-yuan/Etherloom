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
 * Soft-dependency runtime bridge for both Curios Fabric ({@code dev.arakiel.curiosfabric.api})
 * and classic Curios API ({@code top.theillusivec4.curios.api}).
 */
public final class CuriosAccessoryProvider implements AccessoryProvider {

    private static final String[][] API_CANDIDATES = {
            {
                    "curiosfabric",
                    "dev.arakiel.curiosfabric.api.CuriosApi",
                    "dev.arakiel.curiosfabric.api.type.capability.ICuriosItemHandler",
                    "dev.arakiel.curiosfabric.api.SlotResult"
            },
            {
                    "curios",
                    "top.theillusivec4.curios.api.CuriosApi",
                    "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler",
                    "top.theillusivec4.curios.api.SlotResult"
            }
    };

    private final String providerId;
    private final Method getCuriosInventoryMethod;
    private final Method findCuriosMethod;
    private final Method slotResultStackMethod;

    private CuriosAccessoryProvider(
            String providerId,
            Method getCuriosInventoryMethod,
            Method findCuriosMethod,
            Method slotResultStackMethod
    ) {
        this.providerId = providerId;
        this.getCuriosInventoryMethod = getCuriosInventoryMethod;
        this.findCuriosMethod = findCuriosMethod;
        this.slotResultStackMethod = slotResultStackMethod;
    }

    /**
     * Attempts to bind to either Curios Fabric or standard Curios API classes at runtime.
     */
    public static Optional<CuriosAccessoryProvider> tryCreate() {
        for (String[] candidate : API_CANDIDATES) {
            Optional<CuriosAccessoryProvider> bound = tryBind(candidate[0], candidate[1], candidate[2], candidate[3]);
            if (bound.isPresent()) {
                return bound;
            }
        }
        ModConstants.LOGGER.warn("[Etherloom] Curios mod detected, but no supported Curios API classes could be bound.");
        return Optional.empty();
    }

    private static Optional<CuriosAccessoryProvider> tryBind(
            String id,
            String apiClassName,
            String handlerClassName,
            String slotResultClassName
    ) {
        try {
            Class<?> curiosApiClass = Class.forName(apiClassName);
            Class<?> handlerClass = Class.forName(handlerClassName);
            Class<?> slotResultClass = Class.forName(slotResultClassName);

            Method getInventory = curiosApiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Method findCurios = handlerClass.getMethod("findCurios", Predicate.class);

            Method stackAccessor;
            try {
                stackAccessor = slotResultClass.getMethod("stack");
            } catch (NoSuchMethodException ignored) {
                stackAccessor = slotResultClass.getMethod("getStack");
            }

            ModConstants.LOGGER.info("[Etherloom] Successfully linked with {} ({}).", id, apiClassName);
            return Optional.of(new CuriosAccessoryProvider(id, getInventory, findCurios, stackAccessor));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (Throwable throwable) {
            ModConstants.LOGGER.warn("[Etherloom] Failed to bind {}: {}", apiClassName, throwable.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String id() {
        return providerId;
    }

    @Override
    public List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        try {
            Object optionalInventory = getCuriosInventoryMethod.invoke(null, entity);
            if (!(optionalInventory instanceof Optional<?> optional) || optional.isEmpty()) {
                return Collections.emptyList();
            }

            Object handler = optional.get();
            Object rawResults = findCuriosMethod.invoke(handler, predicate);
            if (!(rawResults instanceof List<?> resultList) || resultList.isEmpty()) {
                return Collections.emptyList();
            }

            List<ItemStack> stacks = new ArrayList<>(resultList.size());
            for (Object slotResult : resultList) {
                Object stackObj = slotResultStackMethod.invoke(slotResult);
                if (stackObj instanceof ItemStack stack && !stack.isEmpty()) {
                    stacks.add(stack);
                }
            }
            return stacks;
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] Curios lookup error: {}", throwable.getMessage());
            return Collections.emptyList();
        }
    }
}
