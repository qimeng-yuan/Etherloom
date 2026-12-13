package com.etherloom.core.event;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared server-side player tick dispatcher backed by NeoForge's {@link PlayerTickEvent.Post}.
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

        // LOW runs right after vanilla and NORMAL/HIGH mods (preserving LOWEST for high-authority mods)
        gameEventBus.addListener(EventPriority.LOW, PlayerTickEvent.Post.class, event -> {
            if (LISTENERS.isEmpty()) {
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer player)) {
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
