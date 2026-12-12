package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Pair;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Soft-dependency runtime bridge for Fabric Trinkets API (and Accessories' Trinkets compat layer).
 */
public final class TrinketsAccessoryProvider implements AccessoryProvider {

    private final Method getTrinketComponentMethod;
    private final Method getEquippedMethod;

    private TrinketsAccessoryProvider(Method getTrinketComponentMethod, Method getEquippedMethod) {
        this.getTrinketComponentMethod = getTrinketComponentMethod;
        this.getEquippedMethod = getEquippedMethod;
    }

    public static Optional<TrinketsAccessoryProvider> tryCreate() {
        try {
            Class<?> trinketsApiClass = Class.forName("dev.emi.trinkets.api.TrinketsApi");
            Class<?> componentClass = Class.forName("dev.emi.trinkets.api.TrinketComponent");

            Method getComponent = trinketsApiClass.getMethod("getTrinketComponent", LivingEntity.class);
            Method getEquipped = componentClass.getMethod("getEquipped", Predicate.class);

            ModConstants.LOGGER.info("[Etherloom] Successfully linked with Trinkets API.");
            return Optional.of(new TrinketsAccessoryProvider(getComponent, getEquipped));
        } catch (Throwable throwable) {
            ModConstants.LOGGER.warn(
                    "[Etherloom] Trinkets mod detected, but Trinkets API bridge failed to bind: {}",
                    throwable.getMessage()
            );
            return Optional.empty();
        }
    }

    @Override
    public String id() {
        return "trinkets";
    }

    @Override
    public List<ItemStack> findEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        try {
            Object optionalComponent = getTrinketComponentMethod.invoke(null, entity);
            if (!(optionalComponent instanceof Optional<?> optional) || optional.isEmpty()) {
                return Collections.emptyList();
            }

            Object component = optional.get();
            Object rawEquipped = getEquippedMethod.invoke(component, predicate);
            if (!(rawEquipped instanceof List<?> equippedList) || equippedList.isEmpty()) {
                return Collections.emptyList();
            }

            List<ItemStack> stacks = new ArrayList<>(equippedList.size());
            for (Object entry : equippedList) {
                if (entry instanceof Pair<?, ?> pair && pair.getRight() instanceof ItemStack stack && !stack.isEmpty()) {
                    stacks.add(stack);
                }
            }
            return stacks;
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] Trinkets lookup error: {}", throwable.getMessage());
            return Collections.emptyList();
        }
    }
}
