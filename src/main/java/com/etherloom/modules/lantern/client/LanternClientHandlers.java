package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import net.minecraft.client.Minecraft;

/**
 * Isolated client-side packet handlers so server code never class-loads client UI classes.
 */
public final class LanternClientHandlers {

    private LanternClientHandlers() {
    }

    public static void handleGuiSync(LanternGuiSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof LanternScreen existing) {
            existing.applyServerSync(
                    payload.selectedIndex(),
                    payload.equippedLanterns(),
                    payload.feedbackKey(),
                    payload.backpackSync()
            );
        } else if (payload.openIfClosed() && !payload.equippedLanterns().isEmpty()) {
            mc.setScreen(new LanternScreen(
                    payload.selectedIndex(),
                    payload.equippedLanterns(),
                    payload.backpackSync()
            ));
        }
    }
}
