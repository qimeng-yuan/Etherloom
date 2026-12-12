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
 * Central accessory query hub across Curios, Trinkets, and vanilla hand slots.
 * <p>
 * Priority order:
 * <ol>
 *   <li>Curios slots (when {@code curios} is loaded)</li>
 *   <li>Trinkets slots (when {@code trinkets} is loaded)</li>
 *   <li>Vanilla Offhand &amp; Mainhand (always available)</li>
 * </ol>
 */
public final class AccessoryCompat {

    private static final List<AccessoryProvider> PROVIDERS = new ArrayList<>();
    private static boolean initialized = false;
    private static boolean curiosLoaded = false;
    private static boolean trinketsLoaded = false;

    private AccessoryCompat() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;

        FabricLoader loader = FabricLoader.getInstance();

        if (loader.isModLoaded("curios")) {
            CuriosAccessoryProvider.tryCreate().ifPresent(provider -> {
                PROVIDERS.add(provider);
                curiosLoaded = true;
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

    public static boolean isTrinketsLoaded() {
        return trinketsLoaded;
    }

    /**
     * Returns the first equipped {@link ItemStack} matching {@code predicate}
     * according to provider priority (Curios -> Trinkets -> Offhand -> Mainhand).
     */
    public static Optional<ItemStack> findFirstEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        for (AccessoryProvider provider : PROVIDERS) {
            List<ItemStack> matches = provider.findEquipped(entity, predicate);
            if (!matches.isEmpty()) {
                return Optional.of(matches.getFirst());
            }
        }
        return Optional.empty();
    }

    /**
     * Returns all equipped {@link ItemStack}s matching {@code predicate} across all active providers.
     */
    public static List<ItemStack> findAllEquipped(LivingEntity entity, Predicate<ItemStack> predicate) {
        List<ItemStack> results = new ArrayList<>();
        for (AccessoryProvider provider : PROVIDERS) {
            results.addAll(provider.findEquipped(entity, predicate));
        }
        return results;
    }
}
