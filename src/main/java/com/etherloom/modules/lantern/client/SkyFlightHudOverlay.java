package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Resolution-independent, non-pixelated HUD progress bar for Sky Flight
 * (supports both standalone {@code sky_domain_lantern} and Sky-fused {@code omni_domain_lantern}).
 * Dynamically positioned and scaled from {@link EtherloomConfig}.
 */
public final class SkyFlightHudOverlay {

    public static final float HUD_W = 152.0f;
    public static final float HUD_H = 30.0f;

    private static final int COL_BG = 0xF0FFFFFF;
    private static final int COL_BORDER = 0xFFDCE3EE;
    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF475569;
    private static final int COL_TRACK = 0xFFE5EAF3;

    private static final int COL_BAR_CHARGING = 0xFF0EA5E9;
    private static final int COL_BAR_READY = 0xFF3478F6;
    private static final int COL_BAR_LOW = 0xFFEF4444;
    private static final int COL_BAR_PERMANENT = 0xFF2563EB;

    private static float displayedRatio = 0.0f;
    private static long lastNanos = 0L;

    private SkyFlightHudOverlay() {
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) {
            return;
        }
        if (mc.screen instanceof SkyHudPositionScreen || LanternScreen.isPreviewingSkyHud(mc.screen)) {
            return; // Editor / GUI live preview renders its own HUD card
        }

        LocalPlayer player = mc.player;
        if (player.isCreative() || player.isSpectator()) {
            return;
        }

        ActiveSkySource source = findActiveSkySource(player);
        if (source == null) {
            return;
        }

        LanternFuelComponent data = DomainLanternItem.getFuelData(source.stack);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(source.stack);

        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0.016f : Mth.clamp((now - lastNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
        lastNanos = now;

        boolean isPermanent = upgrades.isSkyPermanent();
        int maxTicks = isPermanent ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());
        int curTicks = source.isOmni ? data.skyTicks() : data.fuelTicks();
        float targetRatio = isPermanent ? 1.0f : (maxTicks > 0 ? Mth.clamp(curTicks / (float) maxTicks, 0.0f, 1.0f) : 0.0f);

        float lerpSpeed = 1.0f - (float) Math.exp(-16.0 * dt);
        displayedRatio = Mth.lerp(lerpSpeed, displayedRatio, targetRatio);
        if (Math.abs(displayedRatio - targetRatio) < 0.001f) {
            displayedRatio = targetRatio;
        }

        boolean flying = player.getAbilities().flying && (isPermanent || curTicks > 0);
        Component status;
        String timeText;
        int barColor;

        if (isPermanent) {
            status = Component.translatable(flying ? "hud.etherloom.sky.flying" : "hud.etherloom.sky.permanent_ready");
            timeText = Component.translatable("tooltip.etherloom.sky.permanent").getString();
            barColor = COL_BAR_PERMANENT;
        } else if (curTicks <= 0) {
            status = Component.translatable("hud.etherloom.sky.charging");
            timeText = formatHudDuration(0, false) + " / " + formatHudDuration(maxTicks, false);
            barColor = COL_BAR_CHARGING;
        } else {
            status = Component.translatable(flying ? "hud.etherloom.sky.flying" : "hud.etherloom.sky.ready");
            timeText = formatHudDuration(curTicks, flying) + " / " + formatHudDuration(maxTicks, false);
            barColor = (flying && targetRatio <= 0.25f) ? COL_BAR_LOW : COL_BAR_READY;
        }

        float scale = EtherloomConfig.getFlightHudScaleFactor();
        float x = computeX(graphics.guiWidth(), EtherloomConfig.getFlightHudX(), scale);
        float y = computeY(graphics.guiHeight(), EtherloomConfig.getFlightHudY(), scale);
        renderCard(graphics, x, y, scale, displayedRatio, status, timeText, barColor, source.stack);
    }

    public static float scaledWidth(float scale) {
        return HUD_W * Mth.clamp(scale, 0.5f, 2.0f);
    }

    public static float scaledHeight(float scale) {
        return HUD_H * Mth.clamp(scale, 0.5f, 2.0f);
    }

    public static float computeX(int guiWidth, int xPercent) {
        return computeX(guiWidth, xPercent, EtherloomConfig.getFlightHudScaleFactor());
    }

    public static float computeY(int guiHeight, int yPercent) {
        return computeY(guiHeight, yPercent, EtherloomConfig.getFlightHudScaleFactor());
    }

    public static float computeX(int guiWidth, int xPercent, float scale) {
        return Math.max(0.0f, (guiWidth - scaledWidth(scale)) * (Mth.clamp(xPercent, 0, 100) / 100.0f));
    }

    public static float computeY(int guiHeight, int yPercent, float scale) {
        return Math.max(0.0f, (guiHeight - scaledHeight(scale)) * (Mth.clamp(yPercent, 0, 100) / 100.0f));
    }

    public static void renderCard(
            GuiGraphics graphics,
            float x,
            float y,
            float scale,
            float ratio,
            Component statusLabel,
            String timeText,
            int barColor,
            ItemStack iconStack
    ) {
        float clampedScale = Mth.clamp(scale, 0.5f, 2.0f);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0f);
        graphics.pose().scale(clampedScale, clampedScale, 1.0f);

        SmoothVectorGui.drawSoftShadow(graphics, 0.0f, 0.0f, HUD_W, HUD_H, 9.0f, 4.0f, 1.4f, 0x0F172A, 28);
        SmoothVectorGui.drawRoundedCard(graphics, 0.0f, 0.0f, HUD_W, HUD_H, 9.0f, COL_BG, COL_BORDER);

        // Soft icon badge on left
        SmoothVectorGui.fillCircle(graphics, 15.0f, HUD_H * 0.5f, 9.5f, 0xFFEAF3FF);
        graphics.pose().pushPose();
        graphics.pose().translate(8.8f, 8.8f, 0.0f);
        graphics.pose().scale(0.78f, 0.78f, 1.0f);
        graphics.renderItem(iconStack, 0, 0);
        graphics.pose().popPose();

        // Status label + Time text
        float contentX = 29.0f;
        float contentW = HUD_W - 38.0f;
        SmoothTextRenderer.drawString(graphics, statusLabel, contentX, 6.0f, 7.6f, true, COL_TEXT_PRIMARY);
        SmoothTextRenderer.drawRightAlignedString(graphics, timeText, contentX + contentW, 6.3f, 7.2f, true,
                barColor == COL_BAR_LOW ? COL_BAR_LOW : COL_TEXT_SECONDARY);

        // Smooth rounded progress track & fill
        float barY = 18.8f;
        float barH = 5.2f;
        SmoothVectorGui.fillRoundedRect(graphics, contentX, barY, contentW, barH, barH * 0.5f, COL_TRACK);
        float fillW = contentW * Mth.clamp(ratio, 0.0f, 1.0f);
        if (fillW > 0.8f) {
            SmoothVectorGui.fillRoundedRect(graphics, contentX, barY, Math.max(barH, fillW), barH, barH * 0.5f, barColor);
        }

        graphics.pose().popPose();
    }

    private static ActiveSkySource findActiveSkySource(LocalPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanternsInternal(player);
        for (ItemStack stack : equipped) {
            if (!(stack.getItem() instanceof DomainLanternItem dl)) {
                continue;
            }
            LanternFuelComponent data = DomainLanternItem.getFuelData(stack);
            if (!data.enabled()) {
                continue;
            }
            if (dl.isSkyLantern() && data.autoRefuel()) {
                return new ActiveSkySource(stack, false);
            }
            if (dl.isOmniLantern()) {
                LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(stack);
                if (u.skyInstalled() && u.isEffectEnabled("sky")) {
                    return new ActiveSkySource(stack, true);
                }
            }
        }
        return null;
    }

    public static String formatHudDuration(int ticks, boolean showDecimal) {
        int clamped = Math.max(0, ticks);
        if (clamped >= 1200) {
            int totalSec = (clamped + 19) / 20;
            return String.format("%d:%02d", totalSec / 60, totalSec % 60);
        }
        if (showDecimal) {
            return String.format("%.1fs", clamped / 20.0f);
        }
        return ((clamped + 19) / 20) + "s";
    }

    private record ActiveSkySource(ItemStack stack, boolean isOmni) {
    }
}
