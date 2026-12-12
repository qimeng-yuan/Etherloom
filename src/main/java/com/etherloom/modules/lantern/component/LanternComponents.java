package com.etherloom.modules.lantern.component;

import com.etherloom.core.ModConstants;
import net.minecraft.component.ComponentType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/**
 * Registers Data Component types used by the Lantern & Light Domain module.
 */
public final class LanternComponents {

    public static final ComponentType<LanternFuelComponent> LANTERN_FUEL = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            ModConstants.id("lantern_fuel"),
            ComponentType.<LanternFuelComponent>builder()
                    .codec(LanternFuelComponent.CODEC)
                    .packetCodec(LanternFuelComponent.PACKET_CODEC)
                    .build()
    );

    private LanternComponents() {
    }

    public static void initialize() {
        ModConstants.LOGGER.debug("[Etherloom] Registered lantern data components.");
    }
}
