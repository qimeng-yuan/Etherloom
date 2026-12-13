package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Minecraft 1.21.1 Data Component storing the fuel state, upgrades, ambient particle toggle,
 * Sophisticated Backpacks fuel link, fused Omni sky flight charge, and Omni active effect list.
 */
public record LanternFuelComponent(
        String fuelId,
        int fuelTicks,
        int maxFuelTicks,
        boolean enabled,
        boolean autoRefuel,
        List<String> activeEffects,
        boolean ambientParticles,
        boolean backpackLink,
        int skyTicks
) {
    public static final LanternFuelComponent EMPTY =
            new LanternFuelComponent("", 0, 0, false, false, List.of(), true, false, 0);

    public LanternFuelComponent(
            String fuelId,
            int fuelTicks,
            int maxFuelTicks,
            boolean enabled,
            boolean autoRefuel,
            List<String> activeEffects,
            boolean ambientParticles
    ) {
        this(fuelId, fuelTicks, maxFuelTicks, enabled, autoRefuel, activeEffects, ambientParticles, false, 0);
    }

    public LanternFuelComponent {
        activeEffects = activeEffects == null ? List.of() : List.copyOf(activeEffects);
        skyTicks = Math.max(0, skyTicks);
    }

    public static final Codec<LanternFuelComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("fuel_id").forGetter(LanternFuelComponent::fuelId),
            Codec.INT.fieldOf("fuel_ticks").forGetter(LanternFuelComponent::fuelTicks),
            Codec.INT.fieldOf("max_fuel_ticks").forGetter(LanternFuelComponent::maxFuelTicks),
            Codec.BOOL.fieldOf("enabled").forGetter(LanternFuelComponent::enabled),
            Codec.BOOL.optionalFieldOf("auto_refuel", false).forGetter(LanternFuelComponent::autoRefuel),
            Codec.STRING.listOf().optionalFieldOf("active_effects", List.of()).forGetter(LanternFuelComponent::activeEffects),
            Codec.BOOL.optionalFieldOf("ambient_particles", true).forGetter(LanternFuelComponent::ambientParticles),
            Codec.BOOL.optionalFieldOf("backpack_link", false).forGetter(LanternFuelComponent::backpackLink),
            Codec.INT.optionalFieldOf("sky_ticks", 0).forGetter(LanternFuelComponent::skyTicks)
    ).apply(instance, LanternFuelComponent::new));

    public static final StreamCodec<ByteBuf, LanternFuelComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LanternFuelComponent decode(ByteBuf buf) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            String fuelId = fbuf.readUtf(64);
            int fuelTicks = fbuf.readVarInt();
            int maxTicks = fbuf.readVarInt();
            boolean enabled = fbuf.readBoolean();
            boolean autoRefuel = fbuf.readBoolean();
            int effectCount = fbuf.readVarInt();
            List<String> effects = new ArrayList<>(Math.min(effectCount, 32));
            for (int i = 0; i < effectCount; i++) {
                effects.add(fbuf.readUtf(64));
            }
            boolean ambient = fbuf.readBoolean();
            boolean backpack = fbuf.readBoolean();
            int skyTicks = fbuf.readVarInt();
            return new LanternFuelComponent(fuelId, fuelTicks, maxTicks, enabled, autoRefuel, effects, ambient, backpack, skyTicks);
        }

        @Override
        public void encode(ByteBuf buf, LanternFuelComponent val) {
            FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
            fbuf.writeUtf(val.fuelId(), 64);
            fbuf.writeVarInt(val.fuelTicks());
            fbuf.writeVarInt(val.maxFuelTicks());
            fbuf.writeBoolean(val.enabled());
            fbuf.writeBoolean(val.autoRefuel());
            fbuf.writeVarInt(val.activeEffects().size());
            for (String e : val.activeEffects()) {
                fbuf.writeUtf(e, 64);
            }
            fbuf.writeBoolean(val.ambientParticles());
            fbuf.writeBoolean(val.backpackLink());
            fbuf.writeVarInt(val.skyTicks());
        }
    };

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
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, newEnabled, autoRefuel, activeEffects, ambientParticles, backpackLink, skyTicks);
    }

    /**
     * Toggles enabled state even when the primary Ether Amalgam tank is empty
     * (used by Omni Lanterns with fused Sky Flight module).
     */
    public LanternFuelComponent withEnabledForce(boolean newEnabled) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, newEnabled, autoRefuel, activeEffects, ambientParticles, backpackLink, skyTicks);
    }

    public LanternFuelComponent withSkyState(int newTicks, int capTicks, boolean newEnabled) {
        int clamped = capTicks > 0 ? Math.max(0, Math.min(capTicks, newTicks)) : Math.max(0, newTicks);
        return new LanternFuelComponent(
                "sky",
                clamped,
                Math.max(0, capTicks),
                newEnabled,
                autoRefuel,
                List.of(),
                ambientParticles,
                backpackLink,
                skyTicks
        );
    }

    public LanternFuelComponent withOmniSkyTicks(int newSkyTicks) {
        return new LanternFuelComponent(
                fuelId,
                fuelTicks,
                maxFuelTicks,
                enabled,
                autoRefuel,
                activeEffects,
                ambientParticles,
                backpackLink,
                Math.max(0, newSkyTicks)
        );
    }

    public LanternFuelComponent withAutoRefuel(boolean newAutoRefuel) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, enabled, newAutoRefuel, activeEffects, ambientParticles, backpackLink, skyTicks);
    }

    public LanternFuelComponent withAmbientParticles(boolean newAmbient) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, enabled, autoRefuel, activeEffects, newAmbient, backpackLink, skyTicks);
    }

    public LanternFuelComponent withBackpackLink(boolean newBackpackLink) {
        return new LanternFuelComponent(fuelId, fuelTicks, maxFuelTicks, enabled, autoRefuel, activeEffects, ambientParticles, newBackpackLink, skyTicks);
    }

    public LanternFuelComponent consumeTicks(int amount) {
        return consumeTicks(amount, false);
    }

    public LanternFuelComponent consumeTicks(int amount, boolean keepEnabledWhenEmpty) {
        if (!hasFuel()) {
            return emptyKeepingUpgrades(keepEnabledWhenEmpty);
        }
        int remaining = Math.max(0, fuelTicks - amount);
        if (remaining == 0) {
            return emptyKeepingUpgrades(keepEnabledWhenEmpty);
        }
        return new LanternFuelComponent(fuelId, remaining, maxFuelTicks, enabled, autoRefuel, activeEffects, ambientParticles, backpackLink, skyTicks);
    }

    public LanternFuelComponent addFuel(String newFuelId, int addedTicks, int capTicks) {
        if (newFuelId.equals(this.fuelId) && hasFuel()) {
            int updated = Math.min(capTicks, this.fuelTicks + addedTicks);
            return new LanternFuelComponent(newFuelId, updated, capTicks, this.enabled, this.autoRefuel, this.activeEffects, this.ambientParticles, this.backpackLink, this.skyTicks);
        }
        int updated = Math.min(capTicks, addedTicks);
        return new LanternFuelComponent(newFuelId, updated, capTicks, false, this.autoRefuel, List.of(), this.ambientParticles, this.backpackLink, this.skyTicks);
    }

    public LanternFuelComponent addOmniFuel(List<String> incomingEffects, int addedTicks, int capTicks) {
        List<String> normalized = normalizeEffects(incomingEffects);
        if ("omni".equals(this.fuelId) && hasFuel() && this.activeEffects.equals(normalized)) {
            int updated = Math.min(capTicks, this.fuelTicks + addedTicks);
            return new LanternFuelComponent("omni", updated, capTicks, this.enabled, this.autoRefuel, normalized, this.ambientParticles, this.backpackLink, this.skyTicks);
        }
        int updated = Math.min(capTicks, addedTicks);
        return new LanternFuelComponent("omni", updated, capTicks, this.enabled && this.skyTicks > 0, this.autoRefuel, normalized, this.ambientParticles, this.backpackLink, this.skyTicks);
    }

    public LanternFuelComponent emptyKeepingUpgrades() {
        return emptyKeepingUpgrades(false);
    }

    public LanternFuelComponent emptyKeepingUpgrades(boolean keepEnabled) {
        if (!keepEnabled && !autoRefuel && ambientParticles && !backpackLink && skyTicks == 0) {
            return EMPTY;
        }
        return new LanternFuelComponent("", 0, 0, keepEnabled, autoRefuel, List.of(), ambientParticles, backpackLink, skyTicks);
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
