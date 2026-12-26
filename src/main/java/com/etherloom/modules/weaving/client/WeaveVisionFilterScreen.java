package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.WeavingItems;
import com.etherloom.modules.weaving.network.WeaveVisionFilterNotifyPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Standalone, 60 FPS Frosted Acrylic Glass + Modular Bento filter screen for choosing which
 * Law Trait outlines are displayed by Weave Goggles and the Law Shuttle's Weave Vision.
 * Supports left-click toggle, right-click solo isolation, and All / None / Invert presets.
 */
public class WeaveVisionFilterScreen extends ThrottledScreen {

    private static final float PANEL_W = 416.0f;
    private static final float HEADER_H = 30.0f;
    private static final float ISLAND_GAP = 6.0f;
    private static final float BODY_H = 236.0f;
    private static final float TOTAL_H = HEADER_H + ISLAND_GAP + BODY_H;

    private static final float FONT_HEADING = 9.6f;
    private static final float FONT_BODY = 8.1f;
    private static final float FONT_SMALL = 7.1f;
    private static final float FONT_TINY = 6.3f;

    @Nullable
    private final Screen parent;

    private float openAnim = 0.0f;
    private float masterSwitchAnim;
    private boolean closing = false;

    private float panelX;
    private float panelY;
    private float bodyY;

    private double gridScroll = 0.0;
    private double displayedGridScroll = 0.0;
    private float gridMaxScroll = 0.0f;
    private float gridViewTop = 0.0f;
    private float gridViewBottom = 0.0f;
    private boolean draggingScrollbar = false;
    private float scrollbarTrackX = 0.0f;
    private float scrollbarTrackY = 0.0f;
    private float scrollbarTrackH = 1.0f;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<TooltipRequest> deferredTooltips = new ArrayList<>();
    private final Map<String, Float> tileAnims = new HashMap<>();

    private ItemStack gogglesIcon = ItemStack.EMPTY;
    private final ItemStack[] traitIcons = new ItemStack[LawTrait.values().length];

    public WeaveVisionFilterScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.etherloom.weaving.vision_filter.title"));
        this.parent = parent;
        this.masterSwitchAnim = EtherloomConfig.isWeaveVisionEnabled() ? 1.0f : 0.0f;
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - PANEL_W) * 0.5f;
        this.panelY = (this.height - TOTAL_H) * 0.5f;
        this.bodyY = this.panelY + HEADER_H + ISLAND_GAP;
        if (this.gogglesIcon.isEmpty()) {
            this.gogglesIcon = new ItemStack(WeavingItems.WEAVE_GOGGLES.get());
            LawTrait[] all = LawTrait.values();
            for (int i = 0; i < all.length; i++) {
                this.traitIcons[i] = new ItemStack(all[i].threadItem());
            }
        }
    }

    private static void playUiClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), pitch, 0.42f)
        );
    }

    private static void notifyFilterChanged() {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(WeaveVisionFilterNotifyPayload.INSTANCE);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (!closing) {
            closing = true;
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void renderThrottled(GuiGraphics graphics, int mouseX, int mouseY, float dt) {
        EtherloomTheme.tick(dt);

        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 8.0f);
            if (openAnim <= 0.01f) {
                if (parent != null) {
                    Minecraft.getInstance().setScreen(parent);
                } else {
                    super.onClose();
                }
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 5.8f);
        }

        displayedGridScroll = UiMotion.expLerp(displayedGridScroll, gridScroll, 18.0f, dt);

        float eased = UiMotion.easeOutCubic(openAnim);
        float headerEase = closing ? eased : UiMotion.stagger(openAnim, 0, 0.0f, 0.82f);
        float bodyEase = closing ? eased : UiMotion.stagger(openAnim, 1, 0.12f, 0.88f);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(eased));

        regions.clear();
        deferredTooltips.clear();

        int allMask = LawTrait.allTraitsBitMask();
        int visibleMask = EtherloomConfig.getWeaveVisionMask() & allMask;

        // 1. Floating Header Island
        float headerScale = Mth.lerp(headerEase, 0.96f, 1.0f);
        float headerLiftY = -(1.0f - headerEase) * 7.0f;
        float hCx = panelX + PANEL_W * 0.5f;
        float hCy = panelY + HEADER_H * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().translate(hCx, hCy + headerLiftY, 0.0f);
        graphics.pose().scale(headerScale, headerScale, 1.0f);
        graphics.pose().translate(-hCx, -hCy, 0.0f);

        SmoothVectorGui.drawFrostedGlassPanel(
                graphics, panelX, panelY, PANEL_W, HEADER_H, 13.0f,
                EtherloomTheme.glassHeaderTop(), EtherloomTheme.glassHeaderBottom(),
                EtherloomTheme.glassBorder(), EtherloomTheme.shadowRgb(),
                EtherloomTheme.windowShadowAlpha(), EtherloomTheme.glassInnerGlowLeft()
        );
        renderFloatingHeader(graphics, mouseX, mouseY, visibleMask);
        graphics.pose().popPose();

        // 2. Main Frosted Bento Body Island
        float bodyScale = Mth.lerp(bodyEase, 0.945f, 1.0f);
        float bodyLiftY = (1.0f - bodyEase) * 11.0f;
        float bCx = panelX + PANEL_W * 0.5f;
        float bCy = bodyY + BODY_H * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().translate(bCx, bCy + bodyLiftY, 0.0f);
        graphics.pose().scale(bodyScale, bodyScale, 1.0f);
        graphics.pose().translate(-bCx, -bCy, 0.0f);

        SmoothVectorGui.drawFrostedGlassPanel(
                graphics, panelX, bodyY, PANEL_W, BODY_H, 14.0f,
                EtherloomTheme.glassShellTop(), EtherloomTheme.glassShellBottom(),
                EtherloomTheme.glassBorder(), EtherloomTheme.shadowRgb(),
                EtherloomTheme.windowShadowAlpha(), EtherloomTheme.glassInnerGlowRight()
        );

        float contentX = panelX + 10.0f;
        float contentW = PANEL_W - 20.0f;

        float barY = bodyY + 9.0f;
        float barH = 34.0f;
        renderControlBar(graphics, mouseX, mouseY, dt, contentX, barY, contentW, barH, visibleMask, allMask);

        float hintY = barY + barH + 7.0f;
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.vision_filter.hint"),
                contentX + 2.0f, hintY, FONT_TINY, false, EtherloomTheme.textMuted());

        float gridY = hintY + 12.0f;
        renderTraitFilterGrid(graphics, mouseX, mouseY, dt, contentX, gridY, contentW, visibleMask, allMask);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY, this.width, this.height, dt);
        } else {
            SmoothVectorGui.decayTooltipAnim(dt);
        }
    }

    private void renderFloatingHeader(GuiGraphics graphics, int mouseX, int mouseY, int visibleMask) {
        drawScaledItem(graphics, gogglesIcon, panelX + 9.0f, panelY + 7.0f, 0.94f);

        String title = Component.translatable("gui.etherloom.weaving.vision_filter.title").getString();
        SmoothTextRenderer.drawString(graphics, title, panelX + 28.0f, panelY + 9.1f,
                FONT_HEADING, true, EtherloomTheme.textPrimary());

        // Close button
        float closeD = 16.0f;
        float closeX = panelX + PANEL_W - 9.0f - closeD;
        float closeY = panelY + (HEADER_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill());
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary());
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose, null));

        // Day / Night / Auto theme button
        float themeD = 16.0f;
        float themeX = closeX - 5.0f - themeD;
        float themeY = panelY + (HEADER_H - themeD) * 0.5f;
        boolean themeHover = isHover(mouseX, mouseY, themeX, themeY, themeD, themeD);
        EtherloomTheme.drawThemeToggleButton(graphics, themeX, themeY, themeD, themeHover);
        if (themeHover) {
            queueTooltip(EtherloomTheme.themeToggleTooltip());
        }
        regions.add(new InteractiveRegion(themeX, themeY, themeD, themeD, () -> {
            EtherloomConfig.cycleGuiThemeMode();
            EtherloomTheme.triggerThemeSwitchAnim();
            playUiClick(1.14f);
            invalidateGuiCache();
        }, null));

        // Active visible count pill
        int visCount = Integer.bitCount(visibleMask);
        int total = LawTrait.values().length;
        String countStr = Component.translatable("gui.etherloom.weaving.vision_filter.count", visCount, total).getString();
        float pillW = SmoothTextRenderer.measureWidth(countStr, FONT_TINY, true) + 22.0f;
        float pillH = 15.5f;
        float pillX = themeX - 6.0f - pillW;
        float pillY = panelY + (HEADER_H - pillH) * 0.5f;
        boolean anyVisible = visCount > 0;
        SmoothVectorGui.drawRoundedCard(graphics, pillX, pillY, pillW, pillH, 7.75f,
                anyVisible ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill(),
                anyVisible ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder());
        SmoothVectorGui.drawEyeIcon(graphics, pillX + 8.5f, pillY + pillH * 0.5f, 3.8f, anyVisible,
                anyVisible ? EtherloomTheme.accentText() : EtherloomTheme.textMuted());
        SmoothTextRenderer.drawString(graphics, countStr, pillX + 15.5f, pillY + 3.8f, FONT_TINY, true,
                anyVisible ? EtherloomTheme.accentText() : EtherloomTheme.textMuted());
    }

    private void renderControlBar(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            int visibleMask,
            int allMask
    ) {
        boolean gogglesOn = EtherloomConfig.isWeaveVisionEnabled();
        masterSwitchAnim = UiMotion.expLerp(masterSwitchAnim, gogglesOn ? 1.0f : 0.0f, 15.0f, dt);

        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.5f,
                EtherloomTheme.bentoTileFillSmooth(0x06B6D4, masterSwitchAnim, 0.0f, 0.0f),
                EtherloomTheme.bentoTileBorderSmooth(0x06B6D4, masterSwitchAnim, 0.0f, 0.0f));

        // Left: Master Weave Goggles Vision switch + label
        float swW = 26.0f;
        float swH = 14.0f;
        float swX = x + 10.0f;
        float swY = y + (h - swH) * 0.5f;
        int trackCol = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), 0xFF06B6D4, masterSwitchAnim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, trackCol);
        float knobR = (swH - 3.2f) * 0.5f;
        float knobX = Mth.lerp(masterSwitchAnim, swX + 1.6f + knobR, swX + swW - 1.6f - knobR);
        SmoothVectorGui.fillCircle(graphics, knobX, swY + swH * 0.5f + 0.35f, knobR + 0.35f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobX, swY + swH * 0.5f, knobR, EtherloomTheme.switchKnob());

        regions.add(new InteractiveRegion(swX - 2.0f, swY - 3.0f, swW + 4.0f, swH + 6.0f, () -> {
            boolean next = !EtherloomConfig.isWeaveVisionEnabled();
            EtherloomConfig.setWeaveVisionEnabled(next);
            playUiClick(next ? 1.14f : 0.90f);
            invalidateGuiCache();
        }, null));

        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.vision_filter.master"),
                swX + swW + 8.0f, y + 6.2f, FONT_BODY, true, EtherloomTheme.textPrimary());
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.vision_filter.subtitle"),
                swX + swW + 8.0f, y + 18.8f, FONT_TINY, false, EtherloomTheme.textSecondary());

        // Right: All / None / Invert quick action pills
        float btnH = 18.5f;
        float btnY = y + (h - btnH) * 0.5f;
        float gap = 4.5f;

        String invLbl = Component.translatable("gui.etherloom.weaving.vision_filter.btn_invert").getString();
        String noneLbl = Component.translatable("gui.etherloom.weaving.vision_filter.btn_none").getString();
        String allLbl = Component.translatable("gui.etherloom.weaving.vision_filter.btn_all").getString();

        float invW = Math.max(36.0f, SmoothTextRenderer.measureWidth(invLbl, FONT_TINY, true) + 14.0f);
        float noneW = Math.max(36.0f, SmoothTextRenderer.measureWidth(noneLbl, FONT_TINY, true) + 14.0f);
        float allW = Math.max(36.0f, SmoothTextRenderer.measureWidth(allLbl, FONT_TINY, true) + 14.0f);

        float invX = x + w - 9.0f - invW;
        float noneX = invX - gap - noneW;
        float allX = noneX - gap - allW;

        drawQuickPill(graphics, mouseX, mouseY, allX, btnY, allW, btnH, allLbl, visibleMask == allMask, () -> {
            EtherloomConfig.setWeaveVisionMask(allMask);
            notifyFilterChanged();
            playUiClick(1.15f);
            invalidateGuiCache();
        });
        drawQuickPill(graphics, mouseX, mouseY, noneX, btnY, noneW, btnH, noneLbl, visibleMask == 0, () -> {
            EtherloomConfig.setWeaveVisionMask(0);
            notifyFilterChanged();
            playUiClick(0.88f);
            invalidateGuiCache();
        });
        drawQuickPill(graphics, mouseX, mouseY, invX, btnY, invW, btnH, invLbl, false, () -> {
            EtherloomConfig.setWeaveVisionMask((~visibleMask) & allMask);
            notifyFilterChanged();
            playUiClick(1.06f);
            invalidateGuiCache();
        });
    }

    private void drawQuickPill(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float x,
            float y,
            float w,
            float h,
            String label,
            boolean active,
            Runnable onClick
    ) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int bg = active
                ? EtherloomTheme.accentSoftFill()
                : (hover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
        int border = active || hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder();
        int fg = active || hover ? EtherloomTheme.accentText() : EtherloomTheme.textSecondary();
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, h * 0.5f, bg, border);
        SmoothTextRenderer.drawCenteredString(graphics, label, x + w * 0.5f,
                y + (h - SmoothTextRenderer.lineHeight(FONT_TINY)) * 0.5f, FONT_TINY, true, fg);
        regions.add(new InteractiveRegion(x, y, w, h, onClick, null));
    }

    private void renderTraitFilterGrid(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            int visibleMask,
            int allMask
    ) {
        LawTrait[] traits = LawTrait.values();
        int cols = 4;
        float gapX = 5.5f;
        float gapY = 5.5f;
        float cardH = 51.0f;

        float viewTop = y - 2.0f;
        float viewBottom = bodyY + BODY_H - 8.0f;
        float viewH = Math.max(1.0f, viewBottom - viewTop);
        gridViewTop = viewTop;
        gridViewBottom = viewBottom;

        int rows = (traits.length + cols - 1) / cols;
        float totalH = rows * cardH + Math.max(0, rows - 1) * gapY + 4.0f;
        gridMaxScroll = Math.max(0.0f, totalH - viewH);
        gridScroll = Mth.clamp(gridScroll, 0.0, gridMaxScroll);
        displayedGridScroll = Mth.clamp(displayedGridScroll, 0.0, gridMaxScroll);

        boolean hasScroll = gridMaxScroll > 0.5f;
        float gridW = hasScroll ? (w - 6.0f) : w;
        float cardW = (gridW - gapX * (cols - 1)) / cols;
        boolean mouseInViewport = mouseX >= panelX + 4.0f && mouseX <= panelX + PANEL_W - 4.0f
                && mouseY >= viewTop && mouseY <= viewBottom;

        graphics.enableScissor(
                Math.round(panelX + 4.0f),
                Math.round(viewTop),
                Math.round(panelX + PANEL_W - 4.0f),
                Math.round(viewBottom)
        );

        for (int i = 0; i < traits.length; i++) {
            LawTrait trait = traits[i];
            int col = i % cols;
            int row = i / cols;
            float cx = x + col * (cardW + gapX);
            float baseCy = y + row * (cardH + gapY) - (float) displayedGridScroll;
            if (baseCy + cardH < viewTop - 8.0f || baseCy > viewBottom + 8.0f) {
                continue;
            }

            boolean shown = (visibleMask & trait.bitMask()) != 0;
            boolean hover = mouseInViewport && isHover(mouseX, mouseY, cx, baseCy, cardW, cardH);

            float shownAmt = UiMotion.animateKey(tileAnims, "vf_en_" + i, shown ? 1.0f : 0.0f, 16.0f, dt);
            float hoverAmt = UiMotion.animateKey(tileAnims, "vf_hov_" + i, hover ? 1.0f : 0.0f, 16.0f, dt);
            float cascadeY = closing ? 0.0f : (1.0f - UiMotion.stagger(openAnim, i, 0.024f, 0.68f)) * 7.5f;
            float cy = baseCy + cascadeY - hoverAmt * 0.9f;

            int rgb = trait.colorRgb();
            int fill = EtherloomTheme.bentoTileFillSmooth(rgb, shownAmt, shownAmt * 0.45f, hoverAmt);
            int border = EtherloomTheme.bentoTileBorderSmooth(rgb, shownAmt, shownAmt * 0.45f, hoverAmt);

            SmoothVectorGui.drawBentoCard(graphics, cx, cy, cardW, cardH, 9.0f, fill, border);

            // Icon plate
            float badgeR = 9.5f;
            float badgeCx = cx + 14.5f;
            float badgeCy = cy + 16.0f;
            SmoothVectorGui.fillCircle(graphics, badgeCx, badgeCy, badgeR, EtherloomTheme.bentoBadgeFill(rgb, shown));
            drawScaledItem(graphics, traitIcons[i], badgeCx - 6.8f, badgeCy - 6.8f, 0.85f);

            // Top-right crisp Vector Eye Pill
            float eyeW = 16.0f;
            float eyeH = 12.5f;
            float eyeX = cx + cardW - 5.5f - eyeW;
            float eyeY = cy + 6.0f;
            SmoothVectorGui.fillRoundedRect(graphics, eyeX, eyeY, eyeW, eyeH, 6.25f,
                    EtherloomTheme.bentoBadgeFill(rgb, shown));
            SmoothVectorGui.drawEyeIcon(graphics, eyeX + eyeW * 0.5f, eyeY + eyeH * 0.5f, 4.0f, shown,
                    shown ? EtherloomTheme.bentoAccentText(rgb) : EtherloomTheme.textMuted());

            // Law title
            float textX = cx + 27.0f;
            float nameMaxW = Math.max(18.0f, eyeX - textX - 2.0f);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.displayName().getString(), nameMaxW, FONT_BODY, true),
                    textX,
                    cy + 11.8f,
                    FONT_BODY,
                    true,
                    EtherloomTheme.blendArgb(EtherloomTheme.textMuted(), EtherloomTheme.textPrimary(), shownAmt)
            );

            // Short summary
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.shortName().getString(), cardW - 13.0f, FONT_TINY, false),
                    cx + 6.5f,
                    cy + 32.0f,
                    FONT_TINY,
                    false,
                    EtherloomTheme.blendArgb(EtherloomTheme.textMuted(), EtherloomTheme.textSecondary(), shownAmt)
            );

            if (hover) {
                queueTooltip(List.of(
                        trait.displayName(),
                        Component.translatable(shown
                                ? "gui.etherloom.weaving.vision_filter.state_shown"
                                : "gui.etherloom.weaving.vision_filter.state_hidden"),
                        Component.translatable("gui.etherloom.weaving.vision_filter.card_actions")
                ));
            }

            final int bit = trait.bitMask();
            Runnable toggleOne = () -> {
                int cur = EtherloomConfig.getWeaveVisionMask() & allMask;
                int next = cur ^ bit;
                EtherloomConfig.setWeaveVisionMask(next);
                notifyFilterChanged();
                playUiClick((next & bit) != 0 ? 1.15f : 0.88f);
                invalidateGuiCache();
            };
            Runnable soloOne = () -> {
                int cur = EtherloomConfig.getWeaveVisionMask() & allMask;
                int next = (cur == bit) ? allMask : bit;
                EtherloomConfig.setWeaveVisionMask(next);
                notifyFilterChanged();
                playUiClick(next == bit ? 1.24f : 1.02f);
                invalidateGuiCache();
            };
            float clipY0 = Math.max(baseCy, viewTop);
            float clipY1 = Math.min(baseCy + cardH, viewBottom);
            if (clipY1 > clipY0 + 0.5f) {
                regions.add(new InteractiveRegion(cx, clipY0, cardW, clipY1 - clipY0, toggleOne, soloOne));
            }
        }

        graphics.disableScissor();

        scrollbarTrackX = x + w - 3.0f;
        scrollbarTrackY = viewTop + 3.0f;
        scrollbarTrackH = Math.max(1.0f, viewH - 6.0f);
        if (hasScroll) {
            float thumbRatio = Mth.clamp(viewH / Math.max(1.0f, totalH), 0.18f, 1.0f);
            float thumbH = Math.max(20.0f, scrollbarTrackH * thumbRatio);
            float thumbY = scrollbarTrackY + (float) (displayedGridScroll / gridMaxScroll) * (scrollbarTrackH - thumbH);
            SmoothVectorGui.fillRoundedRect(graphics, scrollbarTrackX, scrollbarTrackY, 3.0f, scrollbarTrackH, 1.5f, EtherloomTheme.trackBg());
            SmoothVectorGui.fillRoundedRect(graphics, scrollbarTrackX, thumbY, 3.0f, thumbH, 1.5f, EtherloomTheme.scrollThumb());
        }
    }

    private void updateScrollbarFromMouse(double mouseY) {
        float ratio = Mth.clamp((float) ((mouseY - scrollbarTrackY) / Math.max(1.0f, scrollbarTrackH)), 0.0f, 1.0f);
        gridScroll = ratio * gridMaxScroll;
        displayedGridScroll = gridScroll;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (gridMaxScroll > 0.5f && !closing
                && mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= gridViewTop - 4.0f && mouseY <= gridViewBottom + 4.0f) {
            gridScroll = Mth.clamp(gridScroll - scrollY * 22.0, 0.0, gridMaxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingScrollbar && gridMaxScroll > 0.5f) {
            updateScrollbarFromMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if ((button != 0 && button != 1) || closing) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == 0 && gridMaxScroll > 0.5f
                && mouseX >= scrollbarTrackX - 4.0f && mouseX <= scrollbarTrackX + 7.0f
                && mouseY >= scrollbarTrackY && mouseY <= scrollbarTrackY + scrollbarTrackH) {
            draggingScrollbar = true;
            updateScrollbarFromMouse(mouseY);
            return true;
        }
        for (int i = regions.size() - 1; i >= 0; i--) {
            InteractiveRegion r = regions.get(i);
            if (mouseX >= r.x && mouseX < r.x + r.w && mouseY >= r.y && mouseY < r.y + r.h) {
                if (button == 1) {
                    if (r.rightAction != null) {
                        r.rightAction.run();
                        return true;
                    }
                } else if (r.leftAction != null) {
                    r.leftAction.run();
                    return true;
                }
            }
        }
        boolean inHeader = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= panelY && mouseY <= panelY + HEADER_H;
        boolean inBody = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= bodyY && mouseY <= bodyY + BODY_H;
        if (button == 0 && !inHeader && !inBody) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static void drawScaledItem(GuiGraphics graphics, ItemStack stack, float x, float y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0f);
        if (scale != 1.0f) {
            graphics.pose().scale(scale, scale, 1.0f);
        }
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    private void queueTooltip(List<Component> lines) {
        deferredTooltips.add(new TooltipRequest(lines));
    }

    private static boolean isHover(int mouseX, int mouseY, float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private record InteractiveRegion(float x, float y, float w, float h, Runnable leftAction, Runnable rightAction) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
