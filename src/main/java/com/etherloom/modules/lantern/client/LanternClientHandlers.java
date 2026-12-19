package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.network.ClientPreferenceCommandPayload;
import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import com.etherloom.modules.lantern.network.PedestalGuiSyncPayload;
import com.etherloom.modules.lantern.network.SoulstoneCharmActivatePayload;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.client.LawShuttleScreen;
import com.etherloom.modules.weaving.client.WeaveVisionFilterScreen;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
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
                payload.skyOverflowCompressedFallback(),
                payload.skyLastQuarterPriority()
        );
    }

    public static void handleClientPreferenceCommand(ClientPreferenceCommandPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Component feedback;
        switch (payload.action()) {
            case ClientPreferenceCommandPayload.ACTION_QUERY_THEME -> {
                feedback = Component.translatable(
                        "command.etherloom.ui.theme.current",
                        themeModeLabel(EtherloomConfig.getGuiThemeMode())
                ).withStyle(ChatFormatting.AQUA);
            }
            case ClientPreferenceCommandPayload.ACTION_SET_THEME -> {
                EtherloomConfig.setGuiThemeMode(payload.text());
                EtherloomTheme.triggerThemeSwitchAnim();
                feedback = Component.translatable(
                        "command.etherloom.ui.theme.set",
                        themeModeLabel(EtherloomConfig.getGuiThemeMode())
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_POS -> {
                EtherloomConfig.setFlightHudPosition(payload.arg1(), payload.arg2());
                feedback = Component.translatable(
                        "command.etherloom.ui.flight_hud.pos",
                        EtherloomConfig.getFlightHudX(),
                        EtherloomConfig.getFlightHudY()
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_SCALE -> {
                EtherloomConfig.setFlightHudScale(payload.arg1());
                feedback = Component.translatable(
                        "command.etherloom.ui.flight_hud.scale",
                        EtherloomConfig.getFlightHudScale()
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_RESET -> {
                EtherloomConfig.setFlightHudPosition(50, 82);
                EtherloomConfig.setFlightHudScale(100);
                feedback = Component.translatable("command.etherloom.ui.flight_hud.reset")
                        .withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_ENABLED -> {
                EtherloomConfig.setWeaveHudEnabled(payload.flag());
                feedback = Component.translatable(
                        payload.flag()
                                ? "command.etherloom.ui.weave_hud.enabled_on"
                                : "command.etherloom.ui.weave_hud.enabled_off"
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_POS -> {
                EtherloomConfig.setWeaveHudPosition(payload.arg1(), payload.arg2());
                feedback = Component.translatable(
                        "command.etherloom.ui.weave_hud.pos",
                        EtherloomConfig.getWeaveHudX(),
                        EtherloomConfig.getWeaveHudY()
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_SCALE -> {
                EtherloomConfig.setWeaveHudScale(payload.arg1());
                feedback = Component.translatable(
                        "command.etherloom.ui.weave_hud.scale",
                        EtherloomConfig.getWeaveHudScale()
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_RESET -> {
                EtherloomConfig.setWeaveHudEnabled(true);
                EtherloomConfig.setWeaveHudPosition(50, 56);
                EtherloomConfig.setWeaveHudScale(100);
                feedback = Component.translatable("command.etherloom.ui.weave_hud.reset")
                        .withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_VISION_ENABLED -> {
                EtherloomConfig.setWeaveVisionEnabled(payload.flag());
                feedback = Component.translatable(
                        payload.flag()
                                ? "command.etherloom.ui.weave_vision.enabled_on"
                                : "command.etherloom.ui.weave_vision.enabled_off"
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_WEAVE_VISION_MASK -> {
                int allMask = LawTrait.allTraitsBitMask();
                int nextMask = payload.arg1() & allMask;
                EtherloomConfig.setWeaveVisionMask(nextMask);
                feedback = Component.translatable(
                        "command.etherloom.ui.weave_vision.mask",
                        Integer.bitCount(nextMask),
                        LawTrait.values().length
                ).withStyle(ChatFormatting.GREEN);
            }
            case ClientPreferenceCommandPayload.ACTION_RESET_ALL -> {
                EtherloomConfig.resetClientUiConfigs();
                EtherloomTheme.triggerThemeSwitchAnim();
                feedback = Component.translatable("command.etherloom.ui.reset_all")
                        .withStyle(ChatFormatting.GREEN);
            }
            default -> {
                return;
            }
        }
        mc.player.displayClientMessage(feedback, false);
    }

    private static Component themeModeLabel(String mode) {
        return switch (mode) {
            case EtherloomConfig.GUI_THEME_DAY -> Component.translatable("command.etherloom.value.theme_day");
            case EtherloomConfig.GUI_THEME_NIGHT -> Component.translatable("command.etherloom.value.theme_night");
            default -> Component.translatable("command.etherloom.value.theme_auto");
        };
    }
}
