package com.etherloom.core;

/**
 * Client-side counterpart to {@link com.etherloom.core.module.ModModule}.
 * Register model predicates, keybindings, HUD overlays, and custom renderers here.
 */
public interface ClientModModule {

    String id();

    void onInitializeClient();
}
