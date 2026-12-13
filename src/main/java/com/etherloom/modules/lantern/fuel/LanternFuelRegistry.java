package com.etherloom.modules.lantern.fuel;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.fuel.impl.AmethystDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.BlazeDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.NightVisionDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.OmniDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.PotionDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.SkyDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.VerdantDomainFuel;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Extensible registry mapping fuel IDs and ingredients to {@link LanternFuelType} implementations.
 */
public final class LanternFuelRegistry {

    private static final Map<String, LanternFuelType> FUELS = new LinkedHashMap<>();
    private static boolean defaultsRegistered = false;

    private LanternFuelRegistry() {
    }

    public static LanternFuelType register(LanternFuelType fuelType) {
        if (FUELS.containsKey(fuelType.id())) {
            throw new IllegalArgumentException("Duplicate lantern fuel id: " + fuelType.id());
        }
        FUELS.put(fuelType.id(), fuelType);
        return fuelType;
    }

    public static void registerDefaults() {
        if (defaultsRegistered) {
            return;
        }
        defaultsRegistered = true;

        register(new SoulDomainFuel());
        register(new AmethystDomainFuel());
        register(new BlazeDomainFuel());
        register(new NightVisionDomainFuel());
        register(new SkyDomainFuel());
        register(new PotionDomainFuel());
        register(new VerdantDomainFuel());
        register(new OmniDomainFuel());

        ModConstants.LOGGER.info("[Etherloom] Registered {} default lantern fuel types.", FUELS.size());
    }

    public static Optional<LanternFuelType> findById(String fuelId) {
        if (fuelId == null || fuelId.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(FUELS.get(fuelId));
    }

    public static Optional<LanternFuelType> findByIngredient(ItemStack stack) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        for (LanternFuelType fuel : FUELS.values()) {
            if (fuel.matchesIngredient(stack)) {
                return Optional.of(fuel);
            }
        }
        return Optional.empty();
    }

    public static Collection<LanternFuelType> all() {
        return Collections.unmodifiableCollection(FUELS.values());
    }

    public static List<String> allBaseFuelIds() {
        return FUELS.values().stream()
                .filter(fuel -> !fuel.isOmniOnly() && !fuel.isSpecialStandalone())
                .map(LanternFuelType::id)
                .toList();
    }
}
