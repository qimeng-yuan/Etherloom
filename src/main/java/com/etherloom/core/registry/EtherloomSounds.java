package com.etherloom.core.registry;

import com.etherloom.core.ModConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Central Forge {@link SoundEvent} registry for all custom Etherloom sound effects.
 */
public final class EtherloomSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ModConstants.MOD_ID);

    public static final RegistryObject<SoundEvent> LANTERN_IGNITE = registerSound("lantern.ignite");
    public static final RegistryObject<SoundEvent> LANTERN_EXTINGUISH = registerSound("lantern.extinguish");
    public static final RegistryObject<SoundEvent> LANTERN_REFUEL = registerSound("lantern.refuel");
    public static final RegistryObject<SoundEvent> LANTERN_UPGRADE = registerSound("lantern.upgrade");
    public static final RegistryObject<SoundEvent> LANTERN_TYPE_SWITCH = registerSound("lantern.type_switch");
    public static final RegistryObject<SoundEvent> SKY_READY = registerSound("sky.ready");
    public static final RegistryObject<SoundEvent> SKY_DEPLETED = registerSound("sky.depleted");
    public static final RegistryObject<SoundEvent> POTION_INSERT = registerSound("potion.insert");
    public static final RegistryObject<SoundEvent> POTION_PULSE = registerSound("potion.pulse");
    public static final RegistryObject<SoundEvent> UI_CLICK = registerSound("ui.click");

    private EtherloomSounds() {
    }

    private static RegistryObject<SoundEvent> registerSound(String name) {
        ResourceLocation id = ModConstants.id(name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
