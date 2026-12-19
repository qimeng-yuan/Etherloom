package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledGuiLayer;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.List;

/**
 * Resolution-independent, non-pixelated HUD progress bar for Sky Flight
 * (supports both standalone {@code sky_domain_lantern} and Sky-fused {@code omni_domain_lantern}).
 * <p>
 * Backed by a tightly-cropped 60 FPS {@link ThrottledGuiLayer} offscreen FBO with dirty-state
 * skipping: 0 redraws/sec while idle and at most 60 redraws/sec while animating, costing a single
 * textured quad blit on all intermediate game frames.
 */
public final class SkyFlightHudOverlay {

    public static final float HUD_W = 152.0f;
    public static final float HUD_H = 30.0f;
    private static final float FBO_PAD = 8.0f;
    private static final float REGION_W = HUD_W + FBO_PAD * 2.0f;
    private static final float REGION_H = HUD_H + FBO_PAD * 2.0f;

    private static final int COL_BAR_CHARGING = 0xFF0EA5E9;
    private static final int COL_BAR_READY = 0xFF3478F6;
    private static final int COL_BAR_LOW = 0xFFEF4444;
    private static final int COL_BAR_PERMANENT = 0xFF2563EB;

    private static final ThrottledGuiLayer HUD_LAYER = new ThrottledGuiLayer();

    // 60 Hz throttled HUD state snapshot
    private static long lastPollNanos = 0L;
    private static float visAnim = 0.0f;
    private static float displayedRatio = 0.0f;
    private static float cachedDrawX = 0.0f;
    private static float cachedDrawY = 0.0f;
    private static float cachedScale = 1.0f;
    private static String cachedStatusKey = "hud.etherloom.sky.ready";
    private static String cachedTimeText = "";
    private static int cachedBarColor = COL_BAR_READY;
    private static ItemStack cachedIcon = ItemStack.EMPTY;

    // Last FBO-captured fingerprint to skip redundant redraws while idle
    private static boolean pendingRedraw = true;
    private static int capturedRatioBucket = -1;
    private static int capturedVisBucket = -1;
    private static int capturedBarColor = 0;
    private static int capturedScalePct = -1;
    private static String capturedStatusKey = "";
    private static String capturedTimeText = "";
    private static ItemStack capturedIcon = ItemStack.EMPTY;
    private static boolean capturedFoil = false;
    private static int capturedThemeBucket = -1;

    private SkyFlightHudOverlay() {
    }

    public static void dispose() {
        HUD_LAYER.dispose();
        visAnim = 0.0f;
        lastPollNanos = 0L;
        pendingRedraw = true;
        capturedRatioBucket = -1;
        capturedVisBucket = -1;
        capturedThemeBucket = -1;
        cachedIcon = ItemStack.EMPTY;
        capturedIcon = ItemStack.EMPTY;
    }

    public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) {
            visAnim = 0.0f;
            return;
        }
        if (mc.screen instanceof SkyHudPositionScreen || LanternScreen.isPreviewingSkyHud(mc.screen)) {
            return; // Editor / GUI live preview renders its own HUD card
        }

        LocalPlayer player = mc.player;
        boolean hiddenMode = player.isCreative() || player.isSpectator();

        long now = System.nanoTime();
        if (lastPollNanos == 0L || (now - lastPollNanos >= ThrottledGuiLayer.FRAME_INTERVAL_NANOS)) {
            float dt = lastPollNanos == 0L
                    ? 0.016f
                    : Mth.clamp((now - lastPollNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
            lastPollNanos = now;
            EtherloomTheme.tick(dt);

            ActiveSkySource source = hiddenMode ? null : findActiveSkySource(player);
            boolean targetVisible = source != null;
            visAnim = UiMotion.expLerp(visAnim, targetVisible ? 1.0f : 0.0f, targetVisible ? 16.0f : 14.0f, dt);

            if (visAnim <= 0.005f) {
                visAnim = 0.0f;
                return;
            }

            if (source != null) {
                LanternFuelComponent data = DomainLanternItem.getFuelData(source.stack);
                LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(source.stack);

                boolean isPermanent = upgrades.isSkyPermanent();
                int maxTicks = isPermanent ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());
                int curTicks = source.isOmni ? data.skyTicks() : data.fuelTicks();
                float targetRatio = isPermanent ? 1.0f : (maxTicks > 0 ? Mth.clamp(curTicks / (float) maxTicks, 0.0f, 1.0f) : 0.0f);

                displayedRatio = UiMotion.expLerp(displayedRatio, targetRatio, 16.0f, dt);

                boolean flying = player.getAbilities().flying && (isPermanent || curTicks > 0);
                String statusKey;
                String timeText;
                int barColor;

                if (isPermanent) {
                    statusKey = flying ? "hud.etherloom.sky.flying" : "hud.etherloom.sky.permanent_ready";
                    timeText = Component.translatable("tooltip.etherloom.sky.permanent").getString();
                    barColor = COL_BAR_PERMANENT;
                } else if (curTicks <= 0) {
                    statusKey = "hud.etherloom.sky.charging";
                    timeText = formatHudDuration(0, false) + " / " + formatHudDuration(maxTicks, false);
                    barColor = COL_BAR_CHARGING;
                } else {
                    statusKey = flying ? "hud.etherloom.sky.flying" : "hud.etherloom.sky.ready";
                    timeText = formatHudDuration(curTicks, flying) + " / " + formatHudDuration(maxTicks, false);
                    barColor = (flying && targetRatio <= 0.25f) ? COL_BAR_LOW : COL_BAR_READY;
                }

                cachedStatusKey = statusKey;
                cachedTimeText = timeText;
                cachedBarColor = barColor;
                cachedIcon = source.stack;
            }

            int scalePct = EtherloomConfig.getFlightHudScale();
            float scale = scalePct / 100.0f;
            float x = computeX(graphics.guiWidth(), EtherloomConfig.getFlightHudX(), scale);
            float y = computeY(graphics.guiHeight(), EtherloomConfig.getFlightHudY(), scale);

            cachedScale = scale;
            cachedDrawX = x - FBO_PAD * scale;
            cachedDrawY = y - FBO_PAD * scale;

            int ratioBucket = Math.round(displayedRatio * 500.0f);
            int visBucket = Math.round(visAnim * 120.0f);
            int themeBucket = EtherloomTheme.darknessBucket();
            boolean foil = cachedIcon.hasFoil();
            if (ratioBucket != capturedRatioBucket
                    || visBucket != capturedVisBucket
                    || themeBucket != capturedThemeBucket
                    || cachedBarColor != capturedBarColor
                    || scalePct != capturedScalePct
                    || !cachedStatusKey.equals(capturedStatusKey)
                    || !cachedTimeText.equals(capturedTimeText)
                    || !ItemStack.isSameItem(cachedIcon, capturedIcon)
                    || foil != capturedFoil) {
                pendingRedraw = true;
            }
        }

        if (visAnim <= 0.005f || cachedIcon.isEmpty()) {
            return;
        }

        HUD_LAYER.renderRegion(
                graphics,
                cachedDrawX,
                cachedDrawY,
                REGION_W,
                REGION_H,
                cachedScale,
                pendingRedraw,
                g -> {
                    float easedVis = UiMotion.easeOutCubic(visAnim);
                    renderCard(
                            g,
                            FBO_PAD * cachedScale,
                            FBO_PAD * cachedScale,
                            cachedScale,
                            displayedRatio,
                            Component.translatable(cachedStatusKey),
                            cachedTimeText,
                            cachedBarColor,
                            cachedIcon,
                            easedVis
                    );
                    capturedRatioBucket = Math.round(displayedRatio * 500.0f);
                    capturedVisBucket = Math.round(visAnim * 120.0f);
                    capturedThemeBucket = EtherloomTheme.darknessBucket();
                    capturedBarColor = cachedBarColor;
                    capturedScalePct = EtherloomConfig.getFlightHudScale();
                    capturedStatusKey = cachedStatusKey;
                    capturedTimeText = cachedTimeText;
                    capturedIcon = cachedIcon.copy();
                    capturedFoil = cachedIcon.hasFoil();
                    pendingRedraw = false;
                }
        );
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
        renderCard(graphics, x, y, scale, ratio, statusLabel, timeText, barColor, iconStack, 1.0f);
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
            ItemStack iconStack,
            float alphaFactor
    ) {
        float clampedAlpha = Mth.clamp(alphaFactor, 0.0f, 1.0f);
        int fgA = Math.round(255.0f * clampedAlpha);
        if (fgA <= 8) {
            return;
        }

        float clampedScale = Mth.clamp(scale, 0.5f, 2.0f);
        float popScale = Mth.lerp(clampedAlpha, 0.93f, 1.0f);
        float slideY = (1.0f - clampedAlpha) * 5.0f;

        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0f);
        graphics.pose().scale(clampedScale, clampedScale, 1.0f);
        graphics.pose().translate(HUD_W * 0.5f, HUD_H * 0.5f + slideY, 0.0f);
        graphics.pose().scale(popScale, popScale, 1.0f);
        graphics.pose().translate(-HUD_W * 0.5f, -HUD_H * 0.5f, 0.0f);

        int shadowA = Math.round((EtherloomTheme.isDarkDominant() ? 54.0f : 28.0f) * clampedAlpha);
        SmoothVectorGui.drawSoftShadow(graphics, 0.0f, 0.0f, HUD_W, HUD_H, 9.5f, 4.5f, 1.5f,
                EtherloomTheme.shadowRgb(), shadowA);
        SmoothVectorGui.drawRoundedCard(graphics, 0.0f, 0.0f, HUD_W, HUD_H, 9.5f,
                EtherloomTheme.hudCardFill(clampedAlpha), EtherloomTheme.hudCardBorder(clampedAlpha));

        // Soft icon badge on left
        int badgeBase = EtherloomTheme.bentoBadgeFill(0x38BDF8, true);
        int badgeA = Math.round(((badgeBase >>> 24) & 0xFF) * clampedAlpha);
        SmoothVectorGui.fillCircle(graphics, 15.0f, HUD_H * 0.5f, 9.5f, EtherloomTheme.withAlpha(badgeBase, badgeA));
        if (clampedAlpha > 0.25f) {
            graphics.pose().pushPose();
            graphics.pose().translate(8.8f, 8.8f, 0.0f);
            graphics.pose().scale(0.78f, 0.78f, 1.0f);
            graphics.renderItem(iconStack, 0, 0);
            graphics.pose().popPose();
        }

        // Status label + Time text
        float contentX = 29.0f;
        float contentW = HUD_W - 38.0f;
        SmoothTextRenderer.drawString(graphics, statusLabel, contentX, 6.0f, 7.6f, true,
                EtherloomTheme.withAlpha(EtherloomTheme.textPrimary(), fgA));
        SmoothTextRenderer.drawRightAlignedString(graphics, timeText, contentX + contentW, 6.3f, 7.2f, true,
                EtherloomTheme.withAlpha(barColor == COL_BAR_LOW ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary(), fgA));

        // Smooth rounded gradient progress track & fill
        float barY = 18.8f;
        float barH = 5.2f;
        int trackCol = EtherloomTheme.trackBg();
        int trackA = Math.round(((trackCol >>> 24) & 0xFF) * clampedAlpha);
        SmoothVectorGui.fillRoundedRect(graphics, contentX, barY, contentW, barH, barH * 0.5f,
                EtherloomTheme.withAlpha(trackCol, trackA));
        float fillW = contentW * Mth.clamp(ratio, 0.0f, 1.0f);
        if (fillW > 0.8f) {
            int barEnd = switch (barColor) {
                case COL_BAR_LOW -> 0xFFF87171;
                case COL_BAR_CHARGING -> 0xFF38BDF8;
                case COL_BAR_PERMANENT -> 0xFF818CF8;
                default -> 0xFF38BDF8;
            };
            SmoothVectorGui.fillGradientRoundedRect(graphics, contentX, barY, Math.max(barH, fillW), barH,
                    barH * 0.5f, EtherloomTheme.withAlpha(barColor, fgA), EtherloomTheme.withAlpha(barEnd, fgA), true);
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
