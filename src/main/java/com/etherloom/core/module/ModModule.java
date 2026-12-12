package com.etherloom.core.module;

import com.etherloom.core.registry.CreativeTabManager;

/**
 * Contract for an independent feature/theme module inside Etherloom.
 * <p>
 * Because this mod intentionally supports multiple unrelated themes, each new
 * theme should live under {@code com.etherloom.modules.<name>} and implement
 * this interface so its items, components, events, and dedicated creative tab(s)
 * stay cleanly isolated.
 */
public interface ModModule {

    /**
     * Unique module identifier (e.g. "general", "lantern", "alchemy").
     */
    String id();

    /**
     * Register components, blocks, items, recipes, and server event listeners.
     */
    void onInitialize();

    /**
     * Register one or more creative mode inventory tabs owned by this module,
     * or append items to an existing tab via {@link CreativeTabManager}.
     */
    default void registerCreativeTabs(CreativeTabManager tabManager) {
    }
}
