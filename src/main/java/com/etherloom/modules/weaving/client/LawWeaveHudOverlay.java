package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledGuiLayer;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.List;

/**
 * Resolution-independent 60 FPS floating HUD pill for Law Weaving.
 * <p>
 * Supports customizable X/Y position, 50%–200% scale, on/off toggle (synced with
 * {@code config/etherloom-common.toml}), smooth appear/disappear fade + slide-in, dynamic card
 * width/height morphing, and selection pulse animations — backed by a dirty-state FBO
 * (0 redraws/sec when idle, capped at 60 FPS while animating).
 */
public final class LawWeaveHudOverlay {

    public static final float HUD_REF_W = 196.0f;
    public static final float HUD_REF_H = 38.0f;

    private static final float FBO_PAD = 10.0f;
    private static final float MAX_CARD_W = 244.0f;
    private static final float CARD_H_SINGLE = 22.0f;
    private static final float CARD_H_DOUBLE = 38.0f;
    private static final float REGION_W = MAX_CARD_W + FBO_PAD * 2.0f;
    private static final float REGION_H = CARD_H_DOUBLE + FBO_PAD * 2.0f + 8.0f;

    private static final int COL_BLUE_RGB = 0x3478F6;
    private static final int COL_VIOLET_RGB = 0x7C3AED;
    private static final int COL_ROSE_RGB = 0xE11D48;

    private static final ThrottledGuiLayer HUD_LAYER = new ThrottledGuiLayer();

    private static long lastPollNanos = 0L;
    private static boolean pendingRedraw = true;

    // Animated transition states
    private static float visAnim = 0.0f;
    private static float animW = 128.0f;
    private static float animH = CARD_H_SINGLE;
    private static float pulseAnim = 0.0f;
    private static int pulseRgb = COL_BLUE_RGB;

    // Last active data snapshot (preserved during fade-out)
    private static boolean snapHoldingShuttle = false;
    private static int snapMode = 0;
    private static String snapTraitId = LawTrait.BOUNCY.id();
    private static boolean snapBrush = false;
    private static int snapStock = 0;
    private static int snapLookedMask = 0;
    private static int snapExtractTraitOrd = -1;

    private static String lastContentFp = "";
    private static String lastRenderFp = "";
    private static float cachedScale = 1.0f;
    private static float cachedDrawX = 0.0f;
    private static float cachedDrawY = 0.0f;

    private LawWeaveHudOverlay() {
    }

    public static void dispose() {
        HUD_LAYER.dispose();
        lastPollNanos = 0L;
        visAnim = 0.0f;
        pulseAnim = 0.0f;
        pendingRedraw = true;
        lastContentFp = "";
        lastRenderFp = "";
    }

    public static float scaledRefWidth(float scale) {
        return HUD_REF_W * Mth.clamp(scale, 0.5f, 2.0f);
    }

    public static float scaledRefHeight(float scale) {
        return HUD_REF_H * Mth.clamp(scale, 0.5f, 2.0f);
    }

    public static float computeX(int guiWidth, int xPercent, float scale) {
        return Math.max(0.0f, (guiWidth - scaledRefWidth(scale)) * (Mth.clamp(xPercent, 0, 100) / 100.0f));
    }

    public static float computeY(int guiHeight, int yPercent, float scale) {
        return Math.max(0.0f, (guiHeight - scaledRefHeight(scale)) * (Mth.clamp(yPercent, 0, 100) / 100.0f));
    }

    public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) {
            visAnim = 0.0f;
            return;
        }
        if (mc.screen instanceof WeaveHudPositionScreen) {
            return; // Live drag editor renders its own preview card
        }

        long now = System.nanoTime();
        if (lastPollNanos == 0L || (now - lastPollNanos >= ThrottledGuiLayer.FRAME_INTERVAL_NANOS)) {
            float dt = lastPollNanos == 0L
                    ? 0.016f
                    : Mth.clamp((now - lastPollNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
            lastPollNanos = now;
            EtherloomTheme.tick(dt);

            LocalPlayer player = mc.player;
            boolean enabled = EtherloomConfig.isWeaveHudEnabled() && mc.screen == null;
            boolean targetVisible = false;

            if (enabled) {
                ItemStack shuttle = findHeldShuttle(player);
                boolean holdingShuttle = !shuttle.isEmpty();

                int lookedMask = 0;
                int extractTraitOrd = -1;
                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    BlockPos pos = hit.getBlockPos();
                    lookedMask = LawWeaveManager.getClientInspectableMask(mc.level, pos);
                    if (holdingShuttle) {
                        ShuttleConfig cfg = LawShuttleItem.getConfig(shuttle);
                        if (cfg.mode() == ShuttleConfig.MODE_EXTRACT) {
                            LawTrait src = LawTrait.fromSourceBlock(mc.level.getBlockState(pos));
                            if (src != null) {
                                extractTraitOrd = src.ordinal();
                            }
                        }
                    }
                }

                if (holdingShuttle || lookedMask != 0) {
                    targetVisible = true;
                    int mode = 0;
                    String traitId = LawTrait.BOUNCY.id();
                    boolean brush = false;
                    int stock = 0;
                    if (holdingShuttle) {
                        ShuttleConfig cfg = LawShuttleItem.getConfig(shuttle);
                        mode = cfg.mode();
                        traitId = cfg.selectedTraitId();
                        brush = cfg.areaBrush3x3();
                        if (player.isCreative()) {
                            stock = -1;
                        } else if (mode == ShuttleConfig.MODE_EXTRACT) {
                            stock = LawShuttleItem.countAvailableThreads(player, WeavingItems.BLANK_LAW_THREAD.get(), cfg.backpackLinked());
                        } else if (mode == ShuttleConfig.MODE_WEAVE) {
                            stock = LawShuttleItem.countAvailableThreads(player, cfg.selectedTrait().threadItem(), cfg.backpackLinked());
                        }
                    }

                    // Trigger crisp accent pulse when switching mode or selected law while HUD is visible
                    if (visAnim > 0.25f && holdingShuttle && snapHoldingShuttle
                            && (mode != snapMode || !traitId.equals(snapTraitId))) {
                        pulseAnim = 1.0f;
                        if (mode == ShuttleConfig.MODE_EXTRACT) {
                            pulseRgb = COL_VIOLET_RGB;
                        } else if (mode == ShuttleConfig.MODE_STRIP) {
                            pulseRgb = COL_ROSE_RGB;
                        } else {
                            LawTrait t = LawTrait.byId(traitId);
                            pulseRgb = t != null ? t.colorRgb() : COL_BLUE_RGB;
                        }
                    }

                    snapHoldingShuttle = holdingShuttle;
                    snapMode = mode;
                    snapTraitId = traitId;
                    snapBrush = brush;
                    snapStock = stock;
                    snapLookedMask = lookedMask;
                    snapExtractTraitOrd = extractTraitOrd;
                }
            }

            // Smooth fade/slide-in animation
            float visTarget = targetVisible ? 1.0f : 0.0f;
            float visLerp = 1.0f - (float) Math.exp((targetVisible ? -18.0 : -15.0) * dt);
            visAnim = Mth.lerp(visLerp, visAnim, visTarget);
            if (Math.abs(visAnim - visTarget) < 0.006f) {
                visAnim = visTarget;
            }

            if (pulseAnim > 0.0f) {
                pulseAnim = Math.max(0.0f, pulseAnim - dt * 3.2f);
            }

            if (visAnim <= 0.005f) {
                return;
            }

            CardMetrics metrics = measureCurrentCard();
            if (visAnim < 0.08f) {
                // Snap initial size when first appearing so it doesn't morph from old hidden dimensions
                animW = metrics.targetW;
                animH = metrics.targetH;
            } else {
                float sizeLerp = 1.0f - (float) Math.exp(-18.0 * dt);
                animW = Mth.lerp(sizeLerp, animW, metrics.targetW);
                animH = Mth.lerp(sizeLerp, animH, metrics.targetH);
                if (Math.abs(animW - metrics.targetW) < 0.25f) animW = metrics.targetW;
                if (Math.abs(animH - metrics.targetH) < 0.25f) animH = metrics.targetH;
            }

            int scalePct = EtherloomConfig.getWeaveHudScale();
            float scale = scalePct / 100.0f;
            float anchorX = computeX(graphics.guiWidth(), EtherloomConfig.getWeaveHudX(), scale);
            float anchorY = computeY(graphics.guiHeight(), EtherloomConfig.getWeaveHudY(), scale);
            float centerX = anchorX + scaledRefWidth(scale) * 0.5f;

            cachedScale = scale;
            cachedDrawX = centerX - (REGION_W * 0.5f) * scale;
            cachedDrawY = anchorY - FBO_PAD * scale;

            String contentFp = snapHoldingShuttle + "|" + snapMode + "|" + snapTraitId + "|" + snapBrush
                    + "|" + snapStock + "|" + snapLookedMask + "|" + snapExtractTraitOrd;
            String renderFp = contentFp + "|" + scalePct
                    + "|" + EtherloomTheme.darknessBucket()
                    + "|" + Math.round(visAnim * 120.0f)
                    + "|" + Math.round(animW * 4.0f)
                    + "|" + Math.round(animH * 4.0f)
                    + "|" + Math.round(pulseAnim * 40.0f);

            if (!renderFp.equals(lastRenderFp)) {
                lastContentFp = contentFp;
                lastRenderFp = renderFp;
                pendingRedraw = true;
            }
        }

        if (visAnim <= 0.005f) {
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
                    renderAnimatedCard(g, cachedScale);
                    pendingRedraw = false;
                }
        );
    }

    /**
     * Renders a crisp static sample card for {@link WeaveHudPositionScreen} live drag &amp; resize preview.
     */
    public static void renderPreviewCard(GuiGraphics graphics, float x, float y, float scale) {
        float clampedScale = Mth.clamp(scale, 0.5f, 2.0f);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0f);
        graphics.pose().scale(clampedScale, clampedScale, 1.0f);

        String modeLbl = LawShuttleItem.modeDisplayName(ShuttleConfig.MODE_WEAVE).getString();
        LawTrait sampleSel = LawTrait.BOUNCY;
        String detailText = sampleSel.displayName().getString() + " ×16 · 3×3";
        List<LawTrait> sampleChips = List.of(LawTrait.BOUNCY, LawTrait.GLOWING, LawTrait.PHANTOM);

        drawCardBody(
                graphics,
                0.0f, 0.0f,
                HUD_REF_W, HUD_REF_H,
                1.0f, 0.0f, COL_BLUE_RGB,
                true, modeLbl, COL_BLUE_RGB, sampleSel.colorRgb(), detailText,
                sampleChips, -1
        );
        graphics.pose().popPose();
    }

    private static void renderAnimatedCard(GuiGraphics graphics, float scale) {
        CardMetrics m = measureCurrentCard();
        float easedVis = 1.0f - (float) Math.pow(1.0f - Mth.clamp(visAnim, 0.0f, 1.0f), 3.0);
        float popScale = Mth.lerp(easedVis, 0.93f, 1.0f);
        float slideY = (1.0f - easedVis) * 5.0f;

        float cx = REGION_W * 0.5f;
        float cy = FBO_PAD + animH * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(cx, cy + slideY, 0.0f);
        graphics.pose().scale(popScale, popScale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        float cardX = (REGION_W - animW) * 0.5f;
        float cardY = FBO_PAD;

        drawCardBody(
                graphics,
                cardX, cardY,
                animW, animH,
                easedVis, pulseAnim, pulseRgb,
                snapHoldingShuttle, m.modeLabel, m.modeAccentRgb, m.detailDotRgb, m.detailText,
                m.lookedTraits, snapExtractTraitOrd
        );

        graphics.pose().popPose();
    }

    private static void drawCardBody(
            GuiGraphics graphics,
            float x, float y,
            float cardW, float cardH,
            float alphaFactor,
            float pulse,
            int pulseColorRgb,
            boolean holdingShuttle,
            String modeLabel,
            int modeAccentRgb,
            int detailDotRgb,
            String detailText,
            List<LawTrait> lookedTraits,
            int extractTraitOrd
    ) {
        int shadowA = Math.round((EtherloomTheme.isDarkDominant() ? 52.0f : 26.0f) * alphaFactor);
        int fgA = Math.round(255.0f * alphaFactor);
        if (fgA <= 8) {
            return;
        }

        int bgCol = EtherloomTheme.hudCardFill(alphaFactor);
        int borderCol = EtherloomTheme.hudCardBorder(alphaFactor);
        int primaryTextCol = EtherloomTheme.withAlpha(EtherloomTheme.textPrimary(), fgA);

        SmoothVectorGui.drawSoftShadow(graphics, x, y, cardW, cardH, 9.0f, 4.0f, 1.4f,
                EtherloomTheme.shadowRgb(), shadowA);
        SmoothVectorGui.drawRoundedCard(graphics, x, y, cardW, cardH, 9.0f, bgCol, borderCol);

        if (pulse > 0.02f) {
            int pAlpha = Math.round(180.0f * pulse * alphaFactor);
            SmoothVectorGui.drawRoundedStroke(graphics, x, y, cardW, cardH, 9.0f, 1.3f, (pAlpha << 24) | pulseColorRgb);
        }

        boolean hasSecondRow = holdingShuttle && (!lookedTraits.isEmpty() || extractTraitOrd >= 0);

        if (holdingShuttle) {
            float curX = x + 7.0f;
            float row1Y = y + 4.5f;
            float modePillW = SmoothTextRenderer.measureWidth(modeLabel, 6.8f, true) + 10.0f;
            SmoothVectorGui.fillRoundedRect(graphics, curX, row1Y, modePillW, 13.0f, 6.5f, (fgA << 24) | modeAccentRgb);
            SmoothTextRenderer.drawCenteredString(graphics, modeLabel, curX + modePillW * 0.5f, row1Y + 2.8f,
                    6.8f, true, (fgA << 24) | 0xFFFFFF);
            curX += modePillW + 6.0f;

            if (detailDotRgb >= 0) {
                SmoothVectorGui.fillCircle(graphics, curX + 3.0f, row1Y + 6.5f, 2.6f, (fgA << 24) | detailDotRgb);
                curX += 8.5f;
            }
            float maxDetailW = Math.max(20.0f, (x + cardW - 7.0f) - curX);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(detailText, maxDetailW, 7.2f, false),
                    curX,
                    row1Y + 2.2f,
                    7.2f,
                    false,
                    primaryTextCol
            );

            if (hasSecondRow && cardH >= 31.0f) {
                float row2Alpha = Mth.clamp((cardH - 27.0f) / 9.0f, 0.0f, 1.0f) * alphaFactor;
                int r2A = Math.round(255.0f * row2Alpha);
                if (r2A > 12) {
                    float hair = Math.max(0.5f, SmoothVectorGui.pixelUnit());
                    SmoothVectorGui.fillRect(graphics, x + 7.0f, y + 20.5f, cardW - 14.0f, hair,
                            EtherloomTheme.withAlpha(EtherloomTheme.divider(), r2A));
                    renderTraitChipsRow(graphics, x, y + 23.0f, cardW, lookedTraits, extractTraitOrd, r2A);
                }
            }
        } else {
            renderTraitChipsRow(graphics, x, y + 4.8f, cardW, lookedTraits, -1, fgA);
        }
    }

    private static CardMetrics measureCurrentCard() {
        List<LawTrait> lookedTraits = LawTrait.fromMask(snapLookedMask);
        boolean hasSecondRow = snapHoldingShuttle && (!lookedTraits.isEmpty() || snapExtractTraitOrd >= 0);
        float targetH = hasSecondRow ? CARD_H_DOUBLE : CARD_H_SINGLE;

        float row1W = 0.0f;
        String modeLabel = "";
        int modeAccentRgb = COL_BLUE_RGB;
        String detailText = "";
        int detailDotRgb = -1;

        if (snapHoldingShuttle) {
            modeLabel = LawShuttleItem.modeDisplayName(snapMode).getString();
            modeAccentRgb = switch (snapMode) {
                case ShuttleConfig.MODE_EXTRACT -> COL_VIOLET_RGB;
                case ShuttleConfig.MODE_STRIP -> COL_ROSE_RGB;
                default -> COL_BLUE_RGB;
            };
            if (snapMode == ShuttleConfig.MODE_WEAVE) {
                LawTrait sel = LawTrait.byId(snapTraitId);
                if (sel == null) {
                    sel = LawTrait.BOUNCY;
                }
                detailDotRgb = sel.colorRgb();
                String stockStr = snapStock < 0 ? "∞" : ("×" + snapStock);
                detailText = sel.displayName().getString() + " " + stockStr;
            } else if (snapMode == ShuttleConfig.MODE_EXTRACT) {
                String stockStr = snapStock < 0 ? "∞" : ("×" + snapStock);
                detailText = Component.translatable("hud.etherloom.weaving.blank_short", stockStr).getString();
            } else {
                detailText = Component.translatable("hud.etherloom.weaving.strip_short").getString();
            }
            if (snapBrush && snapMode != ShuttleConfig.MODE_EXTRACT) {
                detailText += " · 3×3";
            }
            float modePillW = SmoothTextRenderer.measureWidth(modeLabel, 6.8f, true) + 10.0f;
            float detailW = SmoothTextRenderer.measureWidth(detailText, 7.2f, false) + (detailDotRgb >= 0 ? 10.0f : 0.0f);
            row1W = 14.0f + modePillW + 6.0f + detailW;
        }

        float chipsW = computeChipsWidth(lookedTraits, snapExtractTraitOrd);
        float targetW = Math.min(MAX_CARD_W, Math.max(82.0f, Math.max(row1W, chipsW + 16.0f)));
        return new CardMetrics(targetW, targetH, modeLabel, modeAccentRgb, detailDotRgb, detailText, lookedTraits);
    }

    private static float computeChipsWidth(List<LawTrait> traits, int extractTraitOrd) {
        if (!traits.isEmpty()) {
            float total = 0.0f;
            for (int i = 0; i < traits.size(); i++) {
                String lbl = traits.get(i).displayName().getString();
                total += 8.5f + SmoothTextRenderer.measureWidth(lbl, 7.0f, true);
                if (i + 1 < traits.size()) {
                    total += 8.0f;
                }
            }
            return total;
        }
        if (extractTraitOrd >= 0 && extractTraitOrd < LawTrait.values().length) {
            LawTrait src = LawTrait.values()[extractTraitOrd];
            String text = Component.translatable("hud.etherloom.weaving.extractable", src.displayName()).getString();
            return 8.5f + SmoothTextRenderer.measureWidth(text, 7.0f, true);
        }
        return 0.0f;
    }

    private static void renderTraitChipsRow(
            GuiGraphics graphics,
            float cardX,
            float y,
            float cardW,
            List<LawTrait> traits,
            int extractTraitOrd,
            int alpha
    ) {
        if (!traits.isEmpty()) {
            float totalW = computeChipsWidth(traits, -1);
            float cx = cardX + (cardW - totalW) * 0.5f;
            for (int i = 0; i < traits.size(); i++) {
                LawTrait t = traits.get(i);
                SmoothVectorGui.fillCircle(graphics, cx + 2.6f, y + 5.8f, 2.5f, (alpha << 24) | t.colorRgb());
                String lbl = t.displayName().getString();
                SmoothTextRenderer.drawString(graphics, lbl, cx + 7.5f, y + 1.5f, 7.0f, true,
                        EtherloomTheme.withAlpha(EtherloomTheme.textPrimary(), alpha));
                cx += 8.5f + SmoothTextRenderer.measureWidth(lbl, 7.0f, true) + 8.0f;
            }
        } else if (extractTraitOrd >= 0 && extractTraitOrd < LawTrait.values().length) {
            LawTrait src = LawTrait.values()[extractTraitOrd];
            String text = Component.translatable("hud.etherloom.weaving.extractable", src.displayName()).getString();
            float totalW = 8.5f + SmoothTextRenderer.measureWidth(text, 7.0f, true);
            float cx = cardX + (cardW - totalW) * 0.5f;
            SmoothVectorGui.fillCircle(graphics, cx + 2.6f, y + 5.8f, 2.5f, (alpha << 24) | src.colorRgb());
            SmoothTextRenderer.drawString(graphics, text, cx + 7.5f, y + 1.5f, 7.0f, true,
                    EtherloomTheme.withAlpha(EtherloomTheme.textSecondary(), alpha));
        }
    }

    private static ItemStack findHeldShuttle(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof LawShuttleItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof LawShuttleItem) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private record CardMetrics(
            float targetW,
            float targetH,
            String modeLabel,
            int modeAccentRgb,
            int detailDotRgb,
            String detailText,
            List<LawTrait> lookedTraits
    ) {
    }
}
