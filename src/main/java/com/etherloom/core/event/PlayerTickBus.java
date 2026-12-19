package com.etherloom.core.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared server-side player tick dispatcher backed by Forge's {@link TickEvent.PlayerTickEvent}.
 */
public final class PlayerTickBus {
    private static final List<PlayerTickListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static boolean initialized = false;

    private PlayerTickBus() {
    }

    public static void initialize(IEventBus gameEventBus) {
        if (initialized) {
            return;
        }
        initialized = true;

        gameEventBus.addListener(EventPriority.LOW, false, TickEvent.PlayerTickEvent.class, event -> {
            if (event.phase != TickEvent.Phase.END || LISTENERS.isEmpty()) {
                return;
            }
            if (!(event.player instanceof ServerPlayer player)) {
                return;
            }
            if (player.isSpectator() || !player.isAlive()) {
                return;
            }
            long serverTick = player.server.getTickCount();
            for (PlayerTickListener listener : LISTENERS) {
                listener.onPlayerTick(player, serverTick);
            }
        });
    }

    public static void register(PlayerTickListener listener) {
        LISTENERS.add(listener);
    }

    @FunctionalInterface
    public interface PlayerTickListener {
        void onPlayerTick(ServerPlayer player, long serverTick);
    }
}
