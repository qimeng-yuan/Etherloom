package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Minecraft 1.21.1 Data Component storing the fuel state, upgrades, and
 * (for Omni lanterns) dynamic active effect list of a Domain Lantern.
 */
public record LanternFuelComponent(
        String fuelId,
        int fuelTicks,
        int maxFuelTicks,
        boolean enabled,
        boolean autoRefuel,
        List<String> activeEffects
) {
    public static final LanternFuelComponent EMPTY = new LanternFuelComponent("", 0, 0, false, false, List.of());

    public LanternFuelComponent {
        activeEffects = activeEffects == null ? List.of() : List.copyOf(activeEffects);
    }

    public static final Codec<LanternFuelComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("fuel_id").forGetter(LanternFuelComponent::fuelId),
            Codec.INT.fieldOf("fuel_ticks").forGetter(LanternFuelComponent::fuelTicks),
            Codec.INT.fieldOf("max_fuel_ticks").forGetter(LanternFuelComponent::maxFuelTicks),
            Codec.BOOL.fieldOf("enabled").forGetter(LanternFuelComponent::enabled),
            Codec.BOOL.optionalFieldOf("auto_refuel", false).forGetter(LanternFuelComponent::autoRefuel),
            Codec.STRING.listOf().optionalFieldOf("active_effects", List.of()).forGetter(LanternFuelComponent::activeEffects)
    ).apply(instance, LanternFuelComponent::new));

    public static final StreamCodec<ByteBuf, LanternFuelComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, LanternFuelComponent::fuelId,
            ByteBufCodecs.VAR_INT, LanternFuelComponent::fuelTicks,
            ByteBufCodecs.VAR_INT, LanternFuelComponent::maxFuelTicks,
            ByteBufCodecs.BOOL, LanternFuelComponent::enabled,
            ByteBufCodecs.BOOL, LanternFuelComponent::autoRefuel,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), LanternFuelComponent::activeEffects,
            LanternFuelComponent::new
    );

    public boolean hasFuel() {
        return !fuelId.isEmpty() && fuelTicks > 0 && maxFuelTicks > 0;
    }

    public boolean isActive() {
        return enabled && hasFuel();
    }

    public float fuelRatio() {
        if (maxFuelTicks <= 0 || fuelTicks <= 0) {
            return 0.0f;
        }
        return Math.min(1.0f, (float) fuelTicks / (float) maxFuelTicks);
    }

    public LanternFuelComponent withEnabled(boolean newEnabled) {
        if (!hasFuel()) {
            return emptyKeepingUpgrades();
        }
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, newEnabled, autoRefuel, activeEffects);
    }

    public LanternFuelComponent withAutoRefuel(boolean newAutoRefuel) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, enabled, newAutoRefuel, activeEffects);
    }

    public LanternFuelComponent consumeTicks(int amount) {
        if (!hasFuel()) {
            return emptyKeepingUpgrades();
        }
        int remaining = Math.max(0, fuelTicks - amount);
        if (remaining == 0) {
            return emptyKeepingUpgrades();
        }
        return new LanternFuelComponent(fuelId, remaining, maxFuelTicks, enabled, autoRefuel, activeEffects);
    }

    public LanternFuelComponent addFuel(String newFuelId, int addedTicks, int capTicks) {
        if (newFuelId.equals(this.fuelId) && hasFuel()) {
            int updated = Math.min(capTicks, this.fuelTicks + addedTicks);
            return new LanternFuelComponent(newFuelId, updated, capTicks, this.enabled, this.autoRefuel, this.activeEffects);
        }
        int updated = Math.min(capTicks, addedTicks);
        return new LanternFuelComponent(newFuelId, updated, capTicks, false, this.autoRefuel, List.of());
    }

    /**
     * Loads a dynamic Ether Amalgam into an Omni-Domain Lantern.
     * Matching effect sets top up fuel while preserving enabled state; a new effect set replaces effects cleanly.
     */
    public LanternFuelComponent addOmniFuel(List<String> incomingEffects, int addedTicks, int capTicks) {
        List<String> normalized = normalizeEffects(incomingEffects);
        if ("omni".equals(this.fuelId) && hasFuel() && this.activeEffects.equals(normalized)) {
            int updated = Math.min(capTicks, this.fuelTicks + addedTicks);
            return new LanternFuelComponent("omni", updated, capTicks, this.enabled, this.autoRefuel, normalized);
        }
        int updated = Math.min(capTicks, addedTicks);
        return new LanternFuelComponent("omni", updated, capTicks, false, this.autoRefuel, normalized);
    }

    public LanternFuelComponent emptyKeepingUpgrades() {
        if (!autoRefuel) {
            return EMPTY;
        }
        return new LanternFuelComponent("", 0, 0, false, true, List.of());
    }

    public static List<String> normalizeEffects(List<String> effects) {
        if (effects == null || effects.isEmpty()) {
            return List.of();
        }
        List<String> sorted = new ArrayList<>(effects.stream().distinct().toList());
        Collections.sort(sorted);
        return List.copyOf(sorted);
    }
}
