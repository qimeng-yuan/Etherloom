package com.etherloom.modules.lantern.component;

import com.etherloom.core.ModConstants;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Data Component types used by the Lantern &amp; Light Domain module.
 */
public final class LanternComponents {

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ModConstants.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LanternFuelComponent>> LANTERN_FUEL =
            DATA_COMPONENTS.registerComponentType("lantern_fuel", builder -> builder
                    .persistent(LanternFuelComponent.CODEC)
                    .networkSynchronized(LanternFuelComponent.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<EtherAmalgamComponent>> ETHER_AMALGAM =
            DATA_COMPONENTS.registerComponentType("ether_amalgam", builder -> builder
                    .persistent(EtherAmalgamComponent.CODEC)
                    .networkSynchronized(EtherAmalgamComponent.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LanternUpgradeComponent>> LANTERN_UPGRADES =
            DATA_COMPONENTS.registerComponentType("lantern_upgrades", builder -> builder
                    .persistent(LanternUpgradeComponent.CODEC)
                    .networkSynchronized(LanternUpgradeComponent.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LanternPotionComponent>> LANTERN_POTIONS =
            DATA_COMPONENTS.registerComponentType("lantern_potions", builder -> builder
                    .persistent(LanternPotionComponent.CODEC)
                    .networkSynchronized(LanternPotionComponent.STREAM_CODEC)
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LanternVerdantComponent>> LANTERN_VERDANT =
            DATA_COMPONENTS.registerComponentType("lantern_verdant", builder -> builder
                    .persistent(LanternVerdantComponent.CODEC)
                    .networkSynchronized(LanternVerdantComponent.STREAM_CODEC)
            );

    private LanternComponents() {
    }

    public static void register(IEventBus modEventBus) {
        DATA_COMPONENTS.register(modEventBus);
    }
}
