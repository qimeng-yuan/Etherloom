package com.etherloom.core.registry;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Central NeoForge {@link SoundEvent} registry for all custom Etherloom sound effects.
 */
public final class EtherloomSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, ModConstants.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_IGNITE = registerSound("lantern.ignite");
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_EXTINGUISH = registerSound("lantern.extinguish");
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_REFUEL = registerSound("lantern.refuel");
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_UPGRADE = registerSound("lantern.upgrade");
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_TYPE_SWITCH = registerSound("lantern.type_switch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SKY_READY = registerSound("sky.ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> SKY_DEPLETED = registerSound("sky.depleted");
    public static final DeferredHolder<SoundEvent, SoundEvent> POTION_INSERT = registerSound("potion.insert");
    public static final DeferredHolder<SoundEvent, SoundEvent> POTION_PULSE = registerSound("potion.pulse");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_CLICK = registerSound("ui.click");

    private EtherloomSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerSound(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
