package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Minecraft 1.21.1 Data Component storing the fuel state and upgrades of a Domain Lantern.
 */
public record LanternFuelComponent(
        String fuelId,
        int fuelTicks,
        int maxFuelTicks,
        boolean enabled,
        boolean autoRefuel
) {
    public static final LanternFuelComponent EMPTY = new LanternFuelComponent("", 0, 0, false, false);

    public static final Codec<LanternFuelComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("fuel_id").forGetter(LanternFuelComponent::fuelId),
            Codec.INT.fieldOf("fuel_ticks").forGetter(LanternFuelComponent::fuelTicks),
            Codec.INT.fieldOf("max_fuel_ticks").forGetter(LanternFuelComponent::maxFuelTicks),
            Codec.BOOL.fieldOf("enabled").forGetter(LanternFuelComponent::enabled),
            Codec.BOOL.optionalFieldOf("auto_refuel", false).forGetter(LanternFuelComponent::autoRefuel)
    ).apply(instance, LanternFuelComponent::new));

    public static final StreamCodec<ByteBuf, LanternFuelComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, LanternFuelComponent::fuelId,
            ByteBufCodecs.VAR_INT, LanternFuelComponent::fuelTicks,
            ByteBufCodecs.VAR_INT, LanternFuelComponent::maxFuelTicks,
            ByteBufCodecs.BOOL, LanternFuelComponent::enabled,
            ByteBufCodecs.BOOL, LanternFuelComponent::autoRefuel,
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
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, newEnabled, autoRefuel);
    }

    public LanternFuelComponent withAutoRefuel(boolean newAutoRefuel) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, enabled, newAutoRefuel);
    }

    public LanternFuelComponent consumeTicks(int amount) {
        if (!hasFuel()) {
            return emptyKeepingUpgrades();
        }
        int remaining = Math.max(0, fuelTicks - amount);
        if (remaining == 0) {
            return emptyKeepingUpgrades();
        }
        return new LanternFuelComponent(fuelId, remaining, maxFuelTicks, enabled, autoRefuel);
    }

    public LanternFuelComponent addFuel(String newFuelId, int addedTicks, int capTicks) {
        if (newFuelId.equals(this.fuelId) && hasFuel()) {
            int updated = Math.min(capTicks, this.fuelTicks + addedTicks);
            return new LanternFuelComponent(newFuelId, updated, capTicks, this.enabled, this.autoRefuel);
        }
        int updated = Math.min(capTicks, addedTicks);
        return new LanternFuelComponent(newFuelId, updated, capTicks, false, this.autoRefuel);
    }

    public LanternFuelComponent emptyKeepingUpgrades() {
        if (!autoRefuel) {
            return EMPTY;
        }
        return new LanternFuelComponent("", 0, 0, false, true);
    }
}
