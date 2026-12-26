package com.etherloom.modules.lantern.client;

import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import com.etherloom.modules.lantern.network.PedestalGuiSyncPayload;
import com.etherloom.modules.lantern.network.SoulstoneCharmActivatePayload;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.client.LawShuttleScreen;
import com.etherloom.modules.weaving.client.WeaveVisionFilterScreen;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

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

    public static void handleLawWeaveBlockSync(LawWeaveBlockSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            LawWeaveManager.applyClientSingleUpdate(
                    mc.level,
                    payload.pos(),
                    payload.traitMask(),
                    payload.veilState(),
                    payload.veilAffectsOps()
            );
        }
    }

    public static void handleLawWeaveChunkSync(LawWeaveChunkSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            LawWeaveManager.applyClientChunkSync(
                    mc.level,
                    payload.chunkX(),
                    payload.chunkZ(),
                    payload.entries(),
                    payload.veilAffectsOps()
            );
        }
    }

    public static void openLawShuttleScreen(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new LawShuttleScreen(hand));
        }
    }

    public static void openWeaveVisionScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new WeaveVisionFilterScreen(null));
        }
    }

    public static void handleServerConfigSync(ServerConfigSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isLocalServer()) {
            EtherloomConfig.clearRemoteServerSync();
            return;
        }
        EtherloomConfig.applyRemoteServerSync(
                payload.upgradeCostLv1(),
                payload.upgradeCostLv2(),
                payload.upgradeCostLv3(),
                payload.upgradeCostLv4(),
                payload.amethystDetectUpgradeOres(),
                payload.fakeEmeraldDetectionChance(),
                payload.moneyHammerDiscountChance()
        );
    }
}
