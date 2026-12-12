package com.etherloom.core.event;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared server-side player tick dispatcher so modules do not each need to
 * iterate over all online players independently.
 */
public final class PlayerTickBus {
    private static final List<PlayerTickListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static boolean initialized = false;

    private PlayerTickBus() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (LISTENERS.isEmpty()) {
                return;
            }
            long serverTick = server.getTicks();
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (player.isSpectator() || !player.isAlive()) {
                    continue;
                }
                for (PlayerTickListener listener : LISTENERS) {
                    listener.onPlayerTick(player, serverTick);
                }
            }
        });
    }

    public static void register(PlayerTickListener listener) {
        LISTENERS.add(listener);
    }

    @FunctionalInterface
    public interface PlayerTickListener {
        void onPlayerTick(ServerPlayerEntity player, long serverTick);
    }
}
