package com.etherloom.core.module;

import com.etherloom.core.registry.CreativeTabManager;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Contract for an independent feature/theme module inside Etherloom.
 * <p>
 * Each theme lives under {@code com.etherloom.modules.<name>} and owns its own
 * DeferredRegisters, game events, and dedicated creative inventory tab(s).
 */
public interface ModModule {

    /**
     * Unique module identifier (e.g. "general", "lantern", "alchemy").
     */
    String id();

    /**
     * Attach module {@code DeferredRegister}s and mod-lifecycle listeners to {@code modEventBus}.
     */
    void register(IEventBus modEventBus);

    /**
     * Register runtime gameplay listeners on {@code NeoForge.EVENT_BUS} or shared buses.
     */
    default void registerGameEvents(IEventBus gameEventBus) {
    }

    /**
     * Define one or more Creative Mode inventory tabs owned by this module.
     */
    default void registerCreativeTabs(CreativeTabManager tabManager) {
    }
}
