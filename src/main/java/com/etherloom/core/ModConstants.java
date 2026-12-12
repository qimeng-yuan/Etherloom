package com.etherloom.core;

import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shared constants and identifier helpers for the Etherloom multi-module mod.
 */
public final class ModConstants {
    public static final String MOD_ID = "Etherloom";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private ModConstants() {
    }

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }
}
