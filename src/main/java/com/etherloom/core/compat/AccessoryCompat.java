package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Central accessory query hub across Curios, Accessories, Trinkets, and vanilla hand slots.
 * <p>
 * Priority order:
 * <ol>
 *   <li>Curios slots (when {@code curios} is loaded)</li>
 *   <li>Accessories slots (when {@code accessories} is loaded)</li>
 *   <li>Trinkets slots (when {@code trinkets} is loaded)</li>
 *   <li>Vanilla Offhand &amp; Mainhand (always available)</li>
 * </ol>
 */
public final class AccessoryCompat {

    private static final List<AccessoryProvider> PROVIDERS = new ArrayList<>();
    private static boolean initialized = false;
    private static boolean curiosLoaded = false;
    private static boolean accessoriesLoaded = false;
    private static boolean trinketsLoaded = false;

    private AccessoryCompat() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;

        FabricLoader loader = FabricLoader.getInstance();

        if (loader.isModLoaded("curiosfabric") || loader.isModLoaded("curios")) {
            CuriosAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                curiosLoaded = true;
            });
        }

        if (loader.isModLoaded("accessories")) {
            AccessoriesAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                accessoriesLoaded = true;
            });
        }

        if (loader.isModLoaded("trinkets")) {
            TrinketsAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                trinketsLoaded = true;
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

    public static boolean isTrinketsLoaded() {
        return trinketsLoaded;
    }

    public static Optional<ItemStack> findFirstEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        for (AccessoryProvider provider : PROVIDERS) {
            List<ItemStack> matches = provider.findEquipped(entity, predicate);
            if (!matches.isEmpty()) {
                return Optional.of(matches.getFirst());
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
}
