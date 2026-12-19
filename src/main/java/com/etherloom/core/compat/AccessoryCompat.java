package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Central accessory query hub across official Curios API, Accessories, and vanilla hand slots.
 */
public final class AccessoryCompat {

    private static final List<AccessoryProvider> PROVIDERS = new ArrayList<>();
    private static boolean initialized = false;
    private static boolean curiosLoaded = false;
    private static boolean accessoriesLoaded = false;

    private AccessoryCompat() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;

        ModList modList = ModList.get();

        if (modList.isLoaded("curios")) {
            CuriosAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                curiosLoaded = true;
            });
        }

        if (modList.isLoaded("accessories")) {
            AccessoriesAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                accessoriesLoaded = true;
            });
        }

        PROVIDERS.add(new HandAccessoryProvider());

        ModConstants.LOGGER.info(
                "[Etherloom] AccessoryCompat ready. Active providers: {}",
                PROVIDERS.stream().map(AccessoryProvider::id).toList()
        );
    }

    public static boolean isCuriosLoaded() {
        return curiosLoaded;
    }

    public static boolean isAccessoriesLoaded() {
        return accessoriesLoaded;
    }

    public static Optional<ItemStack> findFirstEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        for (AccessoryProvider provider : PROVIDERS) {
            List<ItemStack> matches = provider.findEquipped(entity, predicate);
            if (!matches.isEmpty()) {
                return Optional.of(matches.get(0));
            }
        }
        return Optional.empty();
    }

    public static List<ItemStack> findAllEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<ItemStack> results = new ArrayList<>();
        for (AccessoryProvider provider : PROVIDERS) {
            results.addAll(provider.findEquipped(entity, predicate));
        }
        return results;
    }

    public static List<EquippedSlot> findAllEquippedSlots(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<EquippedSlot> results = new ArrayList<>();
        for (AccessoryProvider provider : PROVIDERS) {
            results.addAll(provider.findEquippedSlots(entity, predicate));
        }
        return results;
    }

    /**
     * Checks only dedicated accessory slots (Curios / Accessories), excluding vanilla mainhand/offhand.
     */
    public static boolean hasEquippedInAccessorySlot(LivingEntity entity, Predicate<ItemStack> predicate) {
        for (AccessoryProvider provider : PROVIDERS) {
            if ("vanilla_hands".equals(provider.id())) {
                continue;
            }
            if (!provider.findEquipped(entity, predicate).isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
