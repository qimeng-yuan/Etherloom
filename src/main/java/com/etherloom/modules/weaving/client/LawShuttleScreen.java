package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.WeavingItems;
import com.etherloom.modules.weaving.network.LawShuttleControlPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Standalone, 60 FPS Frosted Acrylic Glass (Style 3) + Modular Bento Dashboard (Style 4)
 * control screen for the {@link LawShuttleItem} with Day / Night / Auto-Rotating themes.
 */
public class LawShuttleScreen extends ThrottledScreen {

    private static final float PANEL_W = 432.0f;
    private static final float HEADER_H = 30.0f;
    private static final float ISLAND_GAP = 6.0f;
    private static final float BODY_H = 278.0f;
    private static final float TOTAL_H = HEADER_H + ISLAND_GAP + BODY_H;

    private static final float FONT_HEADING = 9.6f;
    private static final float FONT_BODY = 8.1f;
    private static final float FONT_SMALL = 7.1f;
    private static final float FONT_TINY = 6.3f;

    private final InteractionHand hand;
    private int mode;
    private String selectedTraitId;
    private boolean areaBrush3x3;
    private boolean showOverlay;
    private boolean backpackLinked;
    private int quickSelectMask;

    private float openAnim = 0.0f;
    private float brushSwitchAnim;
    private float overlaySwitchAnim;
    private float hudSwitchAnim;
    private boolean closing = false;
    private final UiMotion.SlidingPill modePill = new UiMotion.SlidingPill();
    private final Map<String, Float> tileAnims = new HashMap<>();
    private float modeHintAnim = 1.0f;
    private int currentModeGradStart = 0xFF2F76F6;
    private int currentModeGradEnd = 0xFF60A5FA;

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

    private ItemStack shuttleIcon = ItemStack.EMPTY;
    private ItemStack blankThreadIcon = ItemStack.EMPTY;
    private final ItemStack[] traitIcons = new ItemStack[LawTrait.values().length];

    public LawShuttleScreen(InteractionHand hand) {
        super(Component.translatable("gui.etherloom.weaving.title"));
        this.hand = hand;

        ShuttleConfig cfg = ShuttleConfig.DEFAULT;
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof LawShuttleItem) {
                cfg = LawShuttleItem.getConfig(held);
            }
        }
        this.mode = cfg.mode();
        this.selectedTraitId = cfg.selectedTraitId();
        this.areaBrush3x3 = cfg.areaBrush3x3();
        this.showOverlay = cfg.showOverlay();
        this.backpackLinked = cfg.backpackLinked();
        this.quickSelectMask = cfg.quickSelectMask();

        this.brushSwitchAnim = areaBrush3x3 ? 1.0f : 0.0f;
        this.overlaySwitchAnim = showOverlay ? 1.0f : 0.0f;
        this.hudSwitchAnim = EtherloomConfig.isWeaveHudEnabled() ? 1.0f : 0.0f;
        this.currentModeGradStart = modeGradStartColor(this.mode);
        this.currentModeGradEnd = modeGradEndColor(this.mode);
    }

    private static int modeGradStartColor(int modeId) {
        return switch (modeId) {
            case ShuttleConfig.MODE_EXTRACT -> 0xFF7C3AED;
            case ShuttleConfig.MODE_STRIP -> 0xFFE11D48;
            default -> 0xFF2F76F6;
        };
    }

    private static int modeGradEndColor(int modeId) {
        return switch (modeId) {
            case ShuttleConfig.MODE_EXTRACT -> 0xFFA855F7;
            case ShuttleConfig.MODE_STRIP -> 0xFFFB7185;
            default -> 0xFF60A5FA;
        };
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - PANEL_W) * 0.5f;
        this.panelY = (this.height - TOTAL_H) * 0.5f;
        this.bodyY = this.panelY + HEADER_H + ISLAND_GAP;
        if (this.shuttleIcon.isEmpty()) {
            this.shuttleIcon = new ItemStack(WeavingItems.LAW_SHUTTLE.get());
            this.blankThreadIcon = new ItemStack(WeavingItems.BLANK_LAW_THREAD.get());
            LawTrait[] all = LawTrait.values();
            for (int i = 0; i < all.length; i++) {
                this.traitIcons[i] = new ItemStack(all[i].threadItem());
            }
        }
    }

    private void syncConfigToServer() {
        ShuttleConfig updated = new ShuttleConfig(
                mode, selectedTraitId, areaBrush3x3, showOverlay, backpackLinked, quickSelectMask
        );
        this.quickSelectMask = updated.quickSelectMask();
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof LawShuttleItem) {
                LawShuttleItem.setConfig(held, updated);
            }
        }
        PacketDistributor.sendToServer(new LawShuttleControlPayload(
                hand.ordinal(),
                updated.mode(),
                updated.selectedTraitId(),
                updated.areaBrush3x3(),
                updated.showOverlay(),
                updated.quickSelectMask()
        ));
        invalidateGuiCache();
    }

    private static void playUiClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), pitch, 0.42f)
        );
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
            openAnim = Math.max(0.0f, openAnim - dt * 7.8f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 5.6f);
        }

        modeHintAnim = Math.min(1.0f, modeHintAnim + dt * 7.0f);
        displayedGridScroll = UiMotion.expLerp(displayedGridScroll, gridScroll, 18.0f, dt);
        float colorLerp = 1.0f - (float) Math.exp(-16.0 * Mth.clamp(dt, 0.001f, 0.08f));
        currentModeGradStart = EtherloomTheme.blendArgb(currentModeGradStart, modeGradStartColor(this.mode), colorLerp);
        currentModeGradEnd = EtherloomTheme.blendArgb(currentModeGradEnd, modeGradEndColor(this.mode), colorLerp);

        float eased = UiMotion.easeOutCubic(openAnim);
        float headerEase = closing ? eased : UiMotion.stagger(openAnim, 0, 0.0f, 0.82f);
        float bodyEase = closing ? eased : UiMotion.stagger(openAnim, 1, 0.12f, 0.88f);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(eased));

        regions.clear();
        deferredTooltips.clear();

        Player player = Minecraft.getInstance().player;

        // 1. Floating Header Island (gentle top-down staggered arrival)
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
        renderFloatingHeader(graphics, mouseX, mouseY, player);
        graphics.pose().popPose();

        // 2. Main Frosted Bento Body Island (gentle bottom-up staggered arrival)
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

        float modeY = bodyY + 8.0f;
        float modeH = 40.0f;
        renderModeCard(graphics, mouseX, mouseY, dt, contentX, modeY, contentW, modeH);

        float toggleY = modeY + modeH + 6.0f;
        float toggleH = 29.0f;
        renderControlsRow(graphics, mouseX, mouseY, dt, contentX, toggleY, contentW, toggleH);

        float gridHeaderY = toggleY + toggleH + 7.0f;
        renderTraitGridHeader(graphics, mouseX, mouseY, contentX, gridHeaderY, contentW);

        float gridY = gridHeaderY + 13.0f;
        renderTraitGrid(graphics, mouseX, mouseY, dt, player, contentX, gridY, contentW);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY, this.width, this.height, dt);
        } else {
            SmoothVectorGui.decayTooltipAnim(dt);
        }
    }

    // ==================== STYLE-3 FLOATING TOP HEADER BAR ====================

    private void renderFloatingHeader(GuiGraphics graphics, int mouseX, int mouseY, Player player) {
        drawScaledItem(graphics, shuttleIcon, panelX + 9.0f, panelY + 7.0f, 0.94f);

        String titleText = Component.translatable("gui.etherloom.weaving.title").getString();
        float titleX = panelX + 28.0f;
        SmoothTextRenderer.drawString(graphics, titleText, titleX, panelY + 9.1f, FONT_HEADING, true, EtherloomTheme.textPrimary());

        if (backpackLinked) {
            float titleW = SmoothTextRenderer.measureWidth(titleText, FONT_HEADING, true);
            String bpBadge = Component.translatable("gui.etherloom.weaving.backpack_badge").getString();
            float bpW = SmoothTextRenderer.measureWidth(bpBadge, FONT_TINY, true) + 12.0f;
            float bpX = titleX + titleW + 7.0f;
            float bpY = panelY + 8.0f;
            SmoothVectorGui.drawRoundedCard(graphics, bpX, bpY, bpW, 14.0f, 7.0f,
                    EtherloomTheme.amberSoftFill(), EtherloomTheme.amberSoftBorder());
            SmoothTextRenderer.drawCenteredString(graphics, bpBadge, bpX + bpW * 0.5f, bpY + 3.2f,
                    FONT_TINY, true, EtherloomTheme.amberText());
        }

        // Right controls: Close + Day/Night/Auto Theme Button + Blank Thread Stock Pill
        float closeD = 16.0f;
        float closeX = panelX + PANEL_W - 9.0f - closeD;
        float closeY = panelY + (HEADER_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill());
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary());
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose, null));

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

        // Blank thread stock badge
        int blankCount = player == null ? 0
                : (player.isCreative() ? 99 : LawShuttleItem.countAvailableThreads(player, WeavingItems.BLANK_LAW_THREAD.get(), backpackLinked));
        String countText = player != null && player.isCreative()
                ? Component.translatable("gui.etherloom.weaving.blank_creative").getString()
                : Component.translatable("gui.etherloom.weaving.blank_count", blankCount).getString();
        float pillW = SmoothTextRenderer.measureWidth(countText, FONT_TINY, true) + 23.0f;
        float pillH = 15.5f;
        float pillX = themeX - 6.0f - pillW;
        float pillY = panelY + (HEADER_H - pillH) * 0.5f;
        SmoothVectorGui.drawRoundedCard(graphics, pillX, pillY, pillW, pillH, 7.75f,
                EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        drawScaledItem(graphics, blankThreadIcon, pillX + 3.5f, pillY + 2.0f, 0.70f);
        SmoothTextRenderer.drawString(graphics, countText, pillX + 17.5f, pillY + 3.8f, FONT_TINY, true,
                blankCount > 0 ? EtherloomTheme.textPrimary() : EtherloomTheme.textMuted());
        if (isHover(mouseX, mouseY, pillX, pillY, pillW, pillH)) {
            queueTooltip(List.of(
                    Component.translatable("item.etherloom.blank_law_thread"),
                    Component.translatable("tooltip.etherloom.blank_law_thread")
            ));
        }
    }

    // ==================== BENTO MODE SELECTOR CARD ====================

    private void renderModeCard(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.5f,
                EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        float segX = x + 7.0f;
        float segY = y + 5.5f;
        float segW = w - 14.0f;
        float segH = 18.0f;
        SmoothVectorGui.drawRoundedCard(graphics, segX, segY, segW, segH, 9.0f,
                EtherloomTheme.segmentTrack(), EtherloomTheme.divider());

        float tabW = (segW - 4.0f) / 3.0f;
        int[] modeIds = {ShuttleConfig.MODE_WEAVE, ShuttleConfig.MODE_EXTRACT, ShuttleConfig.MODE_STRIP};
        String[] modeKeys = {
                "gui.etherloom.weaving.mode.weave",
                "gui.etherloom.weaving.mode.extract",
                "gui.etherloom.weaving.mode.strip"
        };

        float ty = segY + 2.0f;
        float th = segH - 4.0f;
        float activeTargetX = segX + 2.0f;
        for (int i = 0; i < 3; i++) {
            if (this.mode == modeIds[i]) {
                activeTargetX = segX + 2.0f + i * tabW;
            }
        }
        modePill.update(activeTargetX, tabW, dt);

        // Hover pills underneath the gliding gradient capsule
        for (int i = 0; i < 3; i++) {
            float tx = segX + 2.0f + i * tabW;
            boolean active = (this.mode == modeIds[i]);
            boolean hover = !active && isHover(mouseX, mouseY, tx, ty, tabW, th);
            float hovAnim = UiMotion.animateKey(tileAnims, "mode_hov_" + i, hover ? 1.0f : 0.0f, 18.0f, dt);
            if (!active && hovAnim > 0.02f) {
                int baseHov = EtherloomTheme.softBtnHover();
                int a = Math.round(((baseHov >>> 24) & 0xFF) * hovAnim);
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tabW, th, 7.0f, EtherloomTheme.withAlpha(baseHov, a));
            }
        }

        // Gliding gradient mode pill (color smoothly morphs Blue <-> Violet <-> Rose)
        SmoothVectorGui.fillGradientRoundedRect(graphics, modePill.x(), ty, modePill.w(), th, 7.0f,
                currentModeGradStart, currentModeGradEnd, true);

        for (int i = 0; i < 3; i++) {
            float tx = segX + 2.0f + i * tabW;
            boolean active = (this.mode == modeIds[i]);
            float activeAnim = UiMotion.animateKey(tileAnims, "mode_act_" + i, active ? 1.0f : 0.0f, 18.0f, dt);
            float hovAnim = tileAnims.getOrDefault("mode_hov_" + i, 0.0f);
            int baseTxt = EtherloomTheme.blendArgb(EtherloomTheme.textSecondary(), EtherloomTheme.textPrimary(), hovAnim);
            int fg = EtherloomTheme.blendArgb(baseTxt, 0xFFFFFFFF, activeAnim);

            String label = Component.translatable(modeKeys[i]).getString();
            SmoothTextRenderer.drawCenteredString(
                    graphics,
                    label,
                    tx + tabW * 0.5f,
                    ty + (th - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                    FONT_SMALL,
                    active,
                    fg
            );

            final int targetMode = modeIds[i];
            regions.add(new InteractiveRegion(tx, ty, tabW, th, () -> {
                if (this.mode != targetMode) {
                    this.mode = targetMode;
                    this.modeHintAnim = 0.0f;
                    playUiClick(1.06f);
                    syncConfigToServer();
                }
            }, null));
        }

        String hintKey = switch (this.mode) {
            case ShuttleConfig.MODE_EXTRACT -> "gui.etherloom.weaving.hint.extract";
            case ShuttleConfig.MODE_STRIP -> "gui.etherloom.weaving.hint.strip";
            default -> "gui.etherloom.weaving.hint.weave";
        };
        float hintEase = UiMotion.easeOutCubic(modeHintAnim);
        float hintSlideY = (1.0f - hintEase) * 3.2f;
        int hintCol = EtherloomTheme.withAlpha(EtherloomTheme.textSecondary(), Math.round(hintEase * 255.0f));
        String hintText = Component.translatable(hintKey).getString();
        SmoothTextRenderer.drawCenteredString(
                graphics,
                SmoothTextRenderer.trimToWidth(hintText, w - 16.0f, FONT_TINY, false),
                x + w * 0.5f,
                y + 27.6f + hintSlideY,
                FONT_TINY,
                false,
                hintCol
        );
    }

    // ==================== BENTO CONTROLS ROW ====================

    private void renderControlsRow(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        float gap = 5.0f;
        float brushW = 94.0f;
        float overlayW = 160.0f;
        float hudCardW = w - brushW - overlayW - gap * 2.0f;

        float lerp = 1.0f - (float) Math.exp(-15.0 * dt);
        brushSwitchAnim = approach(brushSwitchAnim, areaBrush3x3 ? 1.0f : 0.0f, lerp);
        overlaySwitchAnim = approach(overlaySwitchAnim, showOverlay ? 1.0f : 0.0f, lerp);
        hudSwitchAnim = approach(hudSwitchAnim, EtherloomConfig.isWeaveHudEnabled() ? 1.0f : 0.0f, lerp);

        // Card 1: 3x3 Planar Brush
        renderCompactToggleCard(
                graphics, mouseX, mouseY,
                x, y, brushW, h,
                0x3B82F6, areaBrush3x3,
                Component.translatable("gui.etherloom.weaving.toggle.brush"),
                Component.translatable("gui.etherloom.weaving.tip.brush"),
                brushSwitchAnim,
                () -> {
                    areaBrush3x3 = !areaBrush3x3;
                    playUiClick(areaBrush3x3 ? 1.12f : 0.92f);
                    syncConfigToServer();
                }
        );

        // Card 2: Weave Vision toggle + Type Filter button
        float ox = x + brushW + gap;
        boolean ovHover = isHover(mouseX, mouseY, ox, y, overlayW, h);
        float ovHovAmt = UiMotion.animateKey(tileAnims, "ctrl_ov_hov", ovHover ? 1.0f : 0.0f, 16.0f, dt);
        SmoothVectorGui.drawBentoCard(graphics, ox, y, overlayW, h, 8.5f,
                EtherloomTheme.bentoTileFillSmooth(0x06B6D4, overlaySwitchAnim, 0.0f, ovHovAmt),
                EtherloomTheme.bentoTileBorderSmooth(0x06B6D4, overlaySwitchAnim, 0.0f, ovHovAmt));

        int allMask = LawTrait.allTraitsBitMask();
        int visCount = Integer.bitCount(EtherloomConfig.getWeaveVisionMask() & allMask);
        int totalTraits = LawTrait.values().length;
        String filterLbl = visCount < totalTraits
                ? Component.translatable("gui.etherloom.weaving.btn.vision_filter_count", visCount, totalTraits).getString()
                : Component.translatable("gui.etherloom.weaving.btn.vision_filter").getString();
        float filterW = Math.max(40.0f, SmoothTextRenderer.measureWidth(filterLbl, FONT_TINY, true) + 12.0f);
        float filterH = 16.5f;
        float filterX = ox + overlayW - 6.0f - filterW;
        float filterY = y + (h - filterH) * 0.5f;
        boolean filterHover = isHover(mouseX, mouseY, filterX, filterY, filterW, filterH);
        boolean isFiltered = visCount < totalTraits;
        int fBg = filterHover ? 0xFF06B6D4
                : (isFiltered ? EtherloomTheme.bentoBadgeFill(0x06B6D4, true) : EtherloomTheme.accentSoftFill());
        int fBorder = filterHover ? 0xFF06B6D4 : EtherloomTheme.accentSoftBorder();
        int fFg = filterHover ? 0xFFFFFFFF : EtherloomTheme.accentText();
        SmoothVectorGui.drawRoundedCard(graphics, filterX, filterY, filterW, filterH, 8.25f, fBg, fBorder);
        SmoothTextRenderer.drawCenteredString(graphics, filterLbl, filterX + filterW * 0.5f,
                filterY + (filterH - SmoothTextRenderer.lineHeight(FONT_TINY)) * 0.5f,
                FONT_TINY, true, fFg);
        if (filterHover) {
            queueTooltip(List.of(
                    Component.translatable("gui.etherloom.weaving.vision_filter.title"),
                    Component.translatable("gui.etherloom.weaving.tip.vision_filter")
            ));
        }
        regions.add(new InteractiveRegion(filterX, filterY, filterW, filterH, () -> {
            playUiClick(1.08f);
            Minecraft.getInstance().setScreen(new WeaveVisionFilterScreen(this));
        }, null));

        float ovSwW = 24.0f;
        float ovSwH = 13.0f;
        float ovSwX = filterX - 5.0f - ovSwW;
        float ovSwY = y + (h - ovSwH) * 0.5f;
        drawIosSwitch(graphics, ovSwX, ovSwY, ovSwW, ovSwH, overlaySwitchAnim, 0xFF06B6D4);
        regions.add(new InteractiveRegion(ovSwX - 2.0f, ovSwY - 2.0f, ovSwW + 4.0f, ovSwH + 4.0f, () -> {
            showOverlay = !showOverlay;
            playUiClick(showOverlay ? 1.12f : 0.92f);
            syncConfigToServer();
        }, null));

        float ovTextW = Math.max(24.0f, ovSwX - (ox + 8.0f) - 4.0f);
        String ovLbl = Component.translatable("gui.etherloom.weaving.toggle.overlay").getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(ovLbl, ovTextW, FONT_SMALL, true),
                ox + 8.0f, y + (h - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                FONT_SMALL, true, EtherloomTheme.textPrimary());
        if (isHover(mouseX, mouseY, ox, y, ovSwX - ox, h)) {
            queueTooltip(List.of(
                    Component.translatable("gui.etherloom.weaving.toggle.overlay"),
                    Component.translatable("gui.etherloom.weaving.tip.overlay")
            ));
        }

        // Card 3: Pointer HUD toggle + Drag Editor button
        float hx = x + brushW + overlayW + gap * 2.0f;
        boolean hudHover = isHover(mouseX, mouseY, hx, y, hudCardW, h);
        float hudHovAmt = UiMotion.animateKey(tileAnims, "ctrl_hud_hov", hudHover ? 1.0f : 0.0f, 16.0f, dt);
        SmoothVectorGui.drawBentoCard(graphics, hx, y, hudCardW, h, 8.5f,
                EtherloomTheme.bentoTileFillSmooth(0x8B5CF6, hudSwitchAnim, 0.0f, hudHovAmt),
                EtherloomTheme.bentoTileBorderSmooth(0x8B5CF6, hudSwitchAnim, 0.0f, hudHovAmt));

        String editLabel = Component.translatable("gui.etherloom.weaving.btn.hud_layout").getString();
        float editW = Math.max(40.0f, SmoothTextRenderer.measureWidth(editLabel, FONT_TINY, true) + 12.0f);
        float editH = 16.5f;
        float editX = hx + hudCardW - 6.0f - editW;
        float editY = y + (h - editH) * 0.5f;
        boolean editHover = isHover(mouseX, mouseY, editX, editY, editW, editH);
        SmoothVectorGui.drawRoundedCard(graphics, editX, editY, editW, editH, 8.25f,
                editHover ? EtherloomTheme.accentPrimary() : EtherloomTheme.accentSoftFill(),
                editHover ? EtherloomTheme.accentPrimary() : EtherloomTheme.accentSoftBorder());
        SmoothTextRenderer.drawCenteredString(graphics, editLabel, editX + editW * 0.5f,
                editY + (editH - SmoothTextRenderer.lineHeight(FONT_TINY)) * 0.5f,
                FONT_TINY, true, editHover ? 0xFFFFFFFF : EtherloomTheme.accentText());
        if (editHover) {
            queueTooltip(List.of(
                    Component.translatable("gui.etherloom.weaving.hud_editor_title"),
                    Component.translatable("gui.etherloom.weaving.tip.hud_layout")
            ));
        }
        regions.add(new InteractiveRegion(editX, editY, editW, editH, () -> {
            playUiClick(1.08f);
            Minecraft.getInstance().setScreen(new WeaveHudPositionScreen(this));
        }, null));

        // Switch next to edit button
        float swW = 24.0f;
        float swH = 13.0f;
        float swX = editX - 5.0f - swW;
        float swY = y + (h - swH) * 0.5f;
        drawIosSwitch(graphics, swX, swY, swW, swH, hudSwitchAnim, 0xFF8B5CF6);
        regions.add(new InteractiveRegion(swX - 2.0f, swY - 2.0f, swW + 4.0f, swH + 4.0f, () -> {
            boolean next = !EtherloomConfig.isWeaveHudEnabled();
            EtherloomConfig.setWeaveHudEnabled(next);
            playUiClick(next ? 1.12f : 0.92f);
            invalidateGuiCache();
        }, null));

        // Label on left of HUD card
        float hudTextW = Math.max(24.0f, swX - (hx + 8.0f) - 4.0f);
        String hudLbl = Component.translatable("gui.etherloom.weaving.toggle.hud").getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(hudLbl, hudTextW, FONT_SMALL, true),
                hx + 8.0f, y + (h - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                FONT_SMALL, true, EtherloomTheme.textPrimary());
        if (isHover(mouseX, mouseY, hx, y, swX - hx, h)) {
            queueTooltip(List.of(
                    Component.translatable("gui.etherloom.weaving.toggle.hud"),
                    Component.translatable("gui.etherloom.weaving.tip.hud")
            ));
        }
    }

    private void renderCompactToggleCard(
            GuiGraphics graphics, int mouseX, int mouseY,
            float x, float y, float w, float h,
            int accentRgb, boolean enabled,
            Component label, Component tip, float anim, Runnable onToggle
    ) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        float hovAmt = UiMotion.animateKey(tileAnims, "ctrl_" + accentRgb, hover ? 1.0f : 0.0f, 16.0f, 0.016f);
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 8.5f,
                EtherloomTheme.bentoTileFillSmooth(accentRgb, anim, 0.0f, hovAmt),
                EtherloomTheme.bentoTileBorderSmooth(accentRgb, anim, 0.0f, hovAmt));

        float swW = 24.0f;
        float swH = 13.0f;
        float swX = x + w - 7.0f - swW;
        float swY = y + (h - swH) * 0.5f;
        drawIosSwitch(graphics, swX, swY, swW, swH, anim, 0xFF000000 | accentRgb);

        float textMaxW = Math.max(24.0f, swX - (x + 8.0f) - 4.0f);
        SmoothTextRenderer.drawString(
                graphics,
                SmoothTextRenderer.trimToWidth(label.getString(), textMaxW, FONT_SMALL, true),
                x + 8.0f,
                y + (h - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                FONT_SMALL,
                true,
                EtherloomTheme.textPrimary()
        );

        if (hover) {
            queueTooltip(List.of(label, tip));
        }
        regions.add(new InteractiveRegion(x, y, w, h, onToggle, null));
    }

    private void drawIosSwitch(GuiGraphics graphics, float x, float y, float w, float h, float anim, int activeArgb) {
        int trackCol = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), activeArgb, anim);
        SmoothVectorGui.fillRoundedRect(graphics, x, y, w, h, h * 0.5f, trackCol);
        float knobR = (h - 3.0f) * 0.5f;
        float knobX = Mth.lerp(anim, x + 1.5f + knobR, x + w - 1.5f - knobR);
        float knobY = y + h * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobX, knobY + 0.35f, knobR + 0.35f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobX, knobY, knobR, EtherloomTheme.switchKnob());
    }

    // ==================== 4x3 COLOR-CODED BENTO LAW GRID ====================

    private void renderTraitGridHeader(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w) {
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.section.traits"),
                x + 2.0f, y, FONT_SMALL, true, EtherloomTheme.textSecondary());

        int pinnedCount = Integer.bitCount(quickSelectMask & LawTrait.allTraitsBitMask());
        int totalTraits = LawTrait.values().length;

        String resetLbl = Component.translatable("gui.etherloom.weaving.btn.quick_all").getString();
        float resetW = SmoothTextRenderer.measureWidth(resetLbl, FONT_TINY, true) + 12.0f;
        float resetX = x + w - resetW;
        float resetY = y - 1.5f;
        boolean allPinned = pinnedCount == totalTraits;
        boolean resetHover = !allPinned && isHover(mouseX, mouseY, resetX, resetY, resetW, 12.0f);
        SmoothVectorGui.drawRoundedCard(graphics, resetX, resetY, resetW, 12.0f, 6.0f,
                resetHover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill(),
                resetHover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawCenteredString(graphics, resetLbl, resetX + resetW * 0.5f, resetY + 2.2f,
                FONT_TINY, true, allPinned ? EtherloomTheme.textMuted()
                        : (resetHover ? EtherloomTheme.accentText() : EtherloomTheme.textSecondary()));
        if (!allPinned) {
            regions.add(new InteractiveRegion(resetX, resetY, resetW, 12.0f, () -> {
                this.quickSelectMask = LawTrait.allTraitsBitMask();
                playUiClick(1.1f);
                syncConfigToServer();
            }, null));
        }

        String qsHint = Component.translatable("gui.etherloom.weaving.quick_hint", pinnedCount, totalTraits).getString();
        SmoothTextRenderer.drawRightAlignedString(graphics, qsHint, resetX - 6.0f, y + 0.2f,
                FONT_TINY, false, EtherloomTheme.textMuted());
    }

    private void renderTraitGrid(GuiGraphics graphics, int mouseX, int mouseY, float dt, Player player, float x, float y, float w) {
        LawTrait[] traits = LawTrait.values();
        int cols = 4;
        float gapX = 5.0f;
        float gapY = 5.0f;
        float cardH = 52.0f;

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

        boolean creative = player != null && player.isCreative();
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

            boolean selected = trait.id().equals(this.selectedTraitId);
            boolean pinned = (this.quickSelectMask & trait.bitMask()) != 0;
            boolean hover = mouseInViewport && isHover(mouseX, mouseY, cx, baseCy, cardW, cardH);

            float hoverAmt = UiMotion.animateKey(tileAnims, "law_hov_" + i, hover ? 1.0f : 0.0f, 16.0f, dt);
            float selectAmt = UiMotion.animateKey(tileAnims, "law_sel_" + i, selected ? 1.0f : 0.0f, 16.0f, dt);
            float cascadeY = closing ? 0.0f : (1.0f - UiMotion.stagger(openAnim, i, 0.024f, 0.68f)) * 7.5f;
            float cy = baseCy + cascadeY - hoverAmt * 0.95f;

            int rgb = trait.colorRgb();
            int accentArgb = 0xFF000000 | rgb;
            int tileFill = EtherloomTheme.bentoTileFillSmooth(rgb, 1.0f, selectAmt, hoverAmt);
            int tileBorder = EtherloomTheme.bentoTileBorderSmooth(rgb, 1.0f, selectAmt, hoverAmt);

            SmoothVectorGui.drawBentoCard(graphics, cx, cy, cardW, cardH, 9.0f, tileFill, tileBorder);
            if (selectAmt > 0.02f) {
                SmoothVectorGui.drawRoundedStroke(graphics, cx, cy, cardW, cardH, 9.0f, 1.25f,
                        EtherloomTheme.withAlpha(accentArgb, Math.round(selectAmt * 255.0f)));
            }

            // Color-coded Bento Icon Plate
            float badgeR = 9.5f;
            float badgeCx = cx + 14.5f;
            float badgeCy = cy + 15.5f;
            SmoothVectorGui.fillCircle(graphics, badgeCx, badgeCy, badgeR, EtherloomTheme.bentoBadgeFill(rgb, true));
            drawScaledItem(graphics, traitIcons[i], badgeCx - 6.8f, badgeCy - 6.8f, 0.85f);

            // Live combined stock pill (inventory + linked Sophisticated Backpacks)
            int invCount = player == null ? 0 : LawShuttleItem.countAvailableThreads(player, trait.threadItem(), backpackLinked);
            boolean hasStock = creative || invCount > 0;
            String stockStr = creative ? "∞" : ("×" + invCount);
            int stockBg = EtherloomTheme.bentoBadgeFill(rgb, hasStock);
            int stockFg = hasStock ? EtherloomTheme.bentoAccentText(rgb) : EtherloomTheme.textMuted();
            float stockW = Math.max(18.0f, SmoothTextRenderer.measureWidth(stockStr, 6.0f, true) + 7.5f);
            float stockX = cx + cardW - 5.0f - stockW;
            float stockY = cy + 5.0f;
            SmoothVectorGui.fillRoundedRect(graphics, stockX, stockY, stockW, 11.0f, 5.5f, stockBg);
            SmoothTextRenderer.drawCenteredString(graphics, stockStr, stockX + stockW * 0.5f, stockY + 2.0f, 6.0f, true, stockFg);

            // Trait name
            float textX = cx + 27.0f;
            float nameMaxW = Math.max(20.0f, stockX - textX - 2.0f);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.displayName().getString(), nameMaxW, FONT_BODY, true),
                    textX,
                    cy + 11.2f,
                    FONT_BODY,
                    true,
                    EtherloomTheme.textPrimary()
            );

            // Clickable Quick-Select Star Badge at bottom-right
            float starD = 12.0f;
            float starX = cx + cardW - 5.0f - starD;
            float starY = cy + cardH - 5.0f - starD;
            boolean starHover = mouseInViewport && isHover(mouseX, mouseY, starX, starY, starD, starD);
            int starBg = pinned ? EtherloomTheme.amberSoftFill()
                    : (starHover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
            int starBorder = pinned ? EtherloomTheme.amberSoftBorder() : EtherloomTheme.cardBorder();
            SmoothVectorGui.drawRoundedCard(graphics, starX, starY, starD, starD, 4.5f, starBg, starBorder);
            SmoothTextRenderer.drawCenteredString(graphics, pinned ? "★" : "☆",
                    starX + starD * 0.5f, starY + 2.2f, 6.8f, false,
                    pinned ? 0xFFF59E0B : (starHover ? EtherloomTheme.textSecondary() : EtherloomTheme.textMuted()));

            // Clickable Vision Visibility Eye Badge beside Star Badge
            int allVisionMask = LawTrait.allTraitsBitMask();
            int curVisionMask = EtherloomConfig.getWeaveVisionMask() & allVisionMask;
            boolean visShown = (curVisionMask & trait.bitMask()) != 0;
            float eyeW = 14.0f;
            float eyeH = 12.0f;
            float eyeX = starX - 3.0f - eyeW;
            float eyeY = starY;
            boolean eyeHover = mouseInViewport && isHover(mouseX, mouseY, eyeX, eyeY, eyeW, eyeH);
            int eyeBg = visShown
                    ? EtherloomTheme.bentoBadgeFill(rgb, true)
                    : (eyeHover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
            int eyeBorder = visShown
                    ? EtherloomTheme.bentoTileBorder(rgb, true, false, eyeHover)
                    : EtherloomTheme.cardBorder();
            SmoothVectorGui.drawRoundedCard(graphics, eyeX, eyeY, eyeW, eyeH, 4.5f, eyeBg, eyeBorder);
            SmoothVectorGui.drawEyeIcon(graphics, eyeX + eyeW * 0.5f, eyeY + eyeH * 0.5f, 3.6f, visShown,
                    visShown ? EtherloomTheme.bentoAccentText(rgb) : EtherloomTheme.textMuted());

            // Short summary on bottom-left
            float shortMaxW = Math.max(24.0f, eyeX - (cx + 6.5f) - 3.0f);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.shortName().getString(), shortMaxW, FONT_TINY, false),
                    cx + 6.5f,
                    cy + 30.0f,
                    FONT_TINY,
                    false,
                    EtherloomTheme.textSecondary()
            );
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.sourceHint().getString(), shortMaxW, 5.7f, false),
                    cx + 6.5f,
                    cy + 40.0f,
                    5.7f,
                    false,
                    EtherloomTheme.textMuted()
            );

            Runnable togglePin = () -> {
                int bit = trait.bitMask();
                int next = (this.quickSelectMask & bit) != 0 ? (this.quickSelectMask & ~bit) : (this.quickSelectMask | bit);
                if (next == 0) {
                    playUiClick(0.75f);
                    return; // Must keep at least 1 law in quick-select
                }
                this.quickSelectMask = next;
                playUiClick((next & bit) != 0 ? 1.2f : 0.9f);
                syncConfigToServer();
            };

            Runnable toggleVision = () -> {
                int bit = trait.bitMask();
                int next = (EtherloomConfig.getWeaveVisionMask() & allVisionMask) ^ bit;
                EtherloomConfig.setWeaveVisionMask(next);
                playUiClick((next & bit) != 0 ? 1.15f : 0.88f);
                invalidateGuiCache();
            };

            Runnable soloVision = () -> {
                int bit = trait.bitMask();
                int cur = EtherloomConfig.getWeaveVisionMask() & allVisionMask;
                int next = (cur == bit) ? allVisionMask : bit;
                EtherloomConfig.setWeaveVisionMask(next);
                playUiClick(next == bit ? 1.24f : 1.02f);
                invalidateGuiCache();
            };

            if (eyeHover) {
                queueTooltip(List.of(
                        Component.translatable(visShown
                                ? "gui.etherloom.weaving.vision_filter.state_shown"
                                : "gui.etherloom.weaving.vision_filter.state_hidden"),
                        Component.translatable("gui.etherloom.weaving.vision_filter.card_actions")
                ));
            } else if (starHover) {
                queueTooltip(List.of(
                        Component.translatable(pinned
                                ? "gui.etherloom.weaving.tip.quick_pinned"
                                : "gui.etherloom.weaving.tip.quick_unpinned"),
                        Component.translatable("gui.etherloom.weaving.tip.quick_toggle")
                ));
            } else if (hover) {
                List<Component> tip = new ArrayList<>();
                tip.add(trait.displayName());
                tip.add(trait.description());
                tip.add(Component.translatable("gui.etherloom.weaving.tip.sources", trait.sourceHint()));
                tip.add(Component.translatable("gui.etherloom.weaving.tip.extract_cost", trait.extractBlankCost()));
                tip.add(Component.translatable("gui.etherloom.weaving.tip.card_actions"));
                queueTooltip(tip);
            }

            // Card click: Left selects trait, Right toggles quick-select pin (clipped to viewport)
            addClippedRegion(cx, baseCy, cardW, cardH, viewTop, viewBottom, () -> {
                boolean changed = !trait.id().equals(this.selectedTraitId);
                this.selectedTraitId = trait.id();
                if (this.mode == ShuttleConfig.MODE_STRIP) {
                    this.mode = ShuttleConfig.MODE_WEAVE;
                    this.modeHintAnim = 0.0f;
                    changed = true;
                }
                if (changed) {
                    playUiClick(1.12f);
                    syncConfigToServer();
                }
            }, togglePin);

            // Eye badge intercepts left-click (toggle visibility) & right-click (solo this law)
            addClippedRegion(eyeX, eyeY, eyeW, eyeH, viewTop, viewBottom, toggleVision, soloVision);

            // Star badge overlay intercepts left-click directly to toggle pin
            addClippedRegion(starX, starY, starD, starD, viewTop, viewBottom, togglePin, togglePin);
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

    private void addClippedRegion(
            float x, float y, float w, float h,
            float clipTop, float clipBottom,
            Runnable leftAction, Runnable rightAction
    ) {
        float y0 = Math.max(y, clipTop);
        float y1 = Math.min(y + h, clipBottom);
        if (y1 > y0 + 0.5f) {
            regions.add(new InteractiveRegion(x, y0, w, y1 - y0, leftAction, rightAction));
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

    private static float approach(float cur, float target, float lerp) {
        float next = Mth.lerp(lerp, cur, target);
        return Math.abs(next - target) < 0.005f ? target : next;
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
