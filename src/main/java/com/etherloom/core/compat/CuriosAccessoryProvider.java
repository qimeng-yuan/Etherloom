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
 * Soft-dependency runtime bridge for official NeoForge Curios API ({@code top.theillusivec4.curios.api}).
 */
public final class CuriosAccessoryProvider implements AccessoryProvider {

    private final Method getCuriosInventoryMethod;
    private final Method findCuriosMethod;
    private final Method slotResultStackMethod;

    private CuriosAccessoryProvider(
            Method getCuriosInventoryMethod,
            Method findCuriosMethod,
            Method slotResultStackMethod
    ) {
        this.getCuriosInventoryMethod = getCuriosInventoryMethod;
        this.findCuriosMethod = findCuriosMethod;
        this.slotResultStackMethod = slotResultStackMethod;
    }

    public static Optional<CuriosAccessoryProvider> tryCreate() {
        try {
            Class<?> curiosApiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Class<?> handlerClass = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            Class<?> slotResultClass = Class.forName("top.theillusivec4.curios.api.SlotResult");

            Method getInventory = curiosApiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Method findCurios = handlerClass.getMethod("findCurios", Predicate.class);

            Method stackAccessor;
            try {
                stackAccessor = slotResultClass.getMethod("stack");
            } catch (NoSuchMethodException ignored) {
                stackAccessor = slotResultClass.getMethod("getStack");
            }

            ModConstants.LOGGER.info("[Etherloom] Successfully linked with official Curios API.");
            return Optional.of(new CuriosAccessoryProvider(getInventory, findCurios, stackAccessor));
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
