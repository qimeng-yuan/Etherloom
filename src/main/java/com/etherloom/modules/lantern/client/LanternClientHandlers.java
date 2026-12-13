package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import com.etherloom.modules.lantern.network.PedestalGuiSyncPayload;
import com.etherloom.modules.lantern.network.SoulstoneCharmActivatePayload;
import net.minecraft.client.Minecraft;

/**
 * Isolated client-side packet handlers so server code never class-loads client UI classes.
 */
public final class LanternClientHandlers {

    private LanternClientHandlers() {
    }

    public static void handleGuiSync(LanternGuiSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof LanternScreen existing
                && existing.matchesPedestalContext(payload.pedestalPos())) {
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
                    payload.backpackSync(),
                    payload.pedestalPos()
            ));
        }
    }

    public static void handlePedestalGuiSync(PedestalGuiSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if ("__CLOSE__".equals(payload.feedbackKey())) {
            if (mc.screen instanceof LanternPedestalScreen existing) {
                existing.onClose();
            }
            return;
        }
        if (mc.screen instanceof LanternPedestalScreen existing
                && existing.pedestalPos().equals(payload.pedestalPos())) {
            existing.applyServerSync(
                    payload.mountedLantern(),
                    payload.socketedCore(),
                    payload.redstonePaused(),
                    payload.showRange(),
                    payload.feedbackKey()
            );
        } else if (payload.openIfClosed()) {
            mc.setScreen(new LanternPedestalScreen(
                    payload.pedestalPos(),
                    payload.mountedLantern(),
                    payload.socketedCore(),
                    payload.redstonePaused(),
                    payload.showRange()
            ));
        }
    }

    public static void handleSoulstoneCharmActivate(SoulstoneCharmActivatePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && !payload.charmStack().isEmpty()) {
            mc.gameRenderer.displayItemActivation(payload.charmStack());
        }
    }
}
