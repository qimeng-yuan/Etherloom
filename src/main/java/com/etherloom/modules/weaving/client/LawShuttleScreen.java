package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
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
import java.util.List;

/**
 * Standalone, 60 FPS Frosted Acrylic Glass (Style 3) + Modular Bento Dashboard (Style 4)
 * control screen for the {@link LawShuttleItem} with Day / Night / Auto-Rotating themes.
 */
public class LawShuttleScreen extends ThrottledScreen {

    private static final float PANEL_W = 416.0f;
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

    private float panelX;
    private float panelY;
    private float bodyY;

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
            openAnim = Math.max(0.0f, openAnim - dt * 8.2f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 6.4f);
        }

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(eased));

        regions.clear();
        deferredTooltips.clear();

        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W * 0.5f;
        float cy = panelY + TOTAL_H * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        // Style-3 Floating Dual-Island Frosted Acrylic Glass Shells
        SmoothVectorGui.drawFrostedGlassPanel(
                graphics, panelX, panelY, PANEL_W, HEADER_H, 13.0f,
                EtherloomTheme.glassHeaderTop(), EtherloomTheme.glassHeaderBottom(),
                EtherloomTheme.glassBorder(), EtherloomTheme.shadowRgb(),
                EtherloomTheme.windowShadowAlpha(), EtherloomTheme.glassInnerGlowLeft()
        );
        SmoothVectorGui.drawFrostedGlassPanel(
                graphics, panelX, bodyY, PANEL_W, BODY_H, 14.0f,
                EtherloomTheme.glassShellTop(), EtherloomTheme.glassShellBottom(),
                EtherloomTheme.glassBorder(), EtherloomTheme.shadowRgb(),
                EtherloomTheme.windowShadowAlpha(), EtherloomTheme.glassInnerGlowRight()
        );

        Player player = Minecraft.getInstance().player;

        renderFloatingHeader(graphics, mouseX, mouseY, player);

        float contentX = panelX + 10.0f;
        float contentW = PANEL_W - 20.0f;

        float modeY = bodyY + 8.0f;
        float modeH = 40.0f;
        renderModeCard(graphics, mouseX, mouseY, contentX, modeY, contentW, modeH);

        float toggleY = modeY + modeH + 6.0f;
        float toggleH = 29.0f;
        renderControlsRow(graphics, mouseX, mouseY, dt, contentX, toggleY, contentW, toggleH);

        float gridHeaderY = toggleY + toggleH + 7.0f;
        renderTraitGridHeader(graphics, mouseX, mouseY, contentX, gridHeaderY, contentW);

        float gridY = gridHeaderY + 13.0f;
        renderTraitGrid(graphics, mouseX, mouseY, player, contentX, gridY, contentW);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY, this.width, this.height);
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

    private void renderModeCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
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
        int[] modeGradStart = {0xFF2F76F6, 0xFF7C3AED, 0xFFE11D48};
        int[] modeGradEnd = {0xFF60A5FA, 0xFFA855F7, 0xFFFB7185};

        for (int i = 0; i < 3; i++) {
            float tx = segX + 2.0f + i * tabW;
            float ty = segY + 2.0f;
            float tw = tabW;
            float th = segH - 4.0f;
            boolean active = (this.mode == modeIds[i]);
            boolean hover = isHover(mouseX, mouseY, tx, ty, tw, th);

            if (active) {
                SmoothVectorGui.fillGradientRoundedRect(graphics, tx, ty, tw, th, 7.0f,
                        modeGradStart[i], modeGradEnd[i], true);
            } else if (hover) {
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, 7.0f, EtherloomTheme.softBtnHover());
            }

            String label = Component.translatable(modeKeys[i]).getString();
            SmoothTextRenderer.drawCenteredString(
                    graphics,
                    label,
                    tx + tw * 0.5f,
                    ty + (th - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                    FONT_SMALL,
                    active,
                    active ? 0xFFFFFFFF : (hover ? EtherloomTheme.textPrimary() : EtherloomTheme.textSecondary())
            );

            final int targetMode = modeIds[i];
            regions.add(new InteractiveRegion(tx, ty, tw, th, () -> {
                if (this.mode != targetMode) {
                    this.mode = targetMode;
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
        String hintText = Component.translatable(hintKey).getString();
        SmoothTextRenderer.drawCenteredString(
                graphics,
                SmoothTextRenderer.trimToWidth(hintText, w - 16.0f, FONT_TINY, false),
                x + w * 0.5f,
                y + 27.6f,
                FONT_TINY,
                false,
                EtherloomTheme.textSecondary()
        );
    }

    // ==================== BENTO CONTROLS ROW ====================

    private void renderControlsRow(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        float gap = 5.0f;
        float brushW = 114.0f;
        float overlayW = 114.0f;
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

        // Card 2: Weave Vision
        renderCompactToggleCard(
                graphics, mouseX, mouseY,
                x + brushW + gap, y, overlayW, h,
                0x06B6D4, showOverlay,
                Component.translatable("gui.etherloom.weaving.toggle.overlay"),
                Component.translatable("gui.etherloom.weaving.tip.overlay"),
                overlaySwitchAnim,
                () -> {
                    showOverlay = !showOverlay;
                    playUiClick(showOverlay ? 1.12f : 0.92f);
                    syncConfigToServer();
                }
        );

        // Card 3: Pointer HUD toggle + Drag Editor button
        float hx = x + brushW + overlayW + gap * 2.0f;
        boolean hudEnabled = EtherloomConfig.isWeaveHudEnabled();
        boolean hudHover = isHover(mouseX, mouseY, hx, y, hudCardW, h);
        SmoothVectorGui.drawBentoCard(graphics, hx, y, hudCardW, h, 8.5f,
                EtherloomTheme.bentoTileFill(0x8B5CF6, hudEnabled, false, hudHover),
                EtherloomTheme.bentoTileBorder(0x8B5CF6, hudEnabled, false, hudHover));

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
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 8.5f,
                EtherloomTheme.bentoTileFill(accentRgb, enabled, false, hover),
                EtherloomTheme.bentoTileBorder(accentRgb, enabled, false, hover));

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

    private void renderTraitGrid(GuiGraphics graphics, int mouseX, int mouseY, Player player, float x, float y, float w) {
        LawTrait[] traits = LawTrait.values();
        int cols = 4;
        float gapX = 5.0f;
        float gapY = 5.0f;
        float cardW = (w - gapX * (cols - 1)) / cols;
        float cardH = 52.0f;

        boolean creative = player != null && player.isCreative();

        for (int i = 0; i < traits.length; i++) {
            LawTrait trait = traits[i];
            int col = i % cols;
            int row = i / cols;
            float cx = x + col * (cardW + gapX);
            float cy = y + row * (cardH + gapY);

            boolean selected = trait.id().equals(this.selectedTraitId);
            boolean pinned = (this.quickSelectMask & trait.bitMask()) != 0;
            boolean hover = isHover(mouseX, mouseY, cx, cy, cardW, cardH);

            int rgb = trait.colorRgb();
            int accentArgb = 0xFF000000 | rgb;
            int tileFill = EtherloomTheme.bentoTileFill(rgb, true, selected, hover);
            int tileBorder = EtherloomTheme.bentoTileBorder(rgb, true, selected, hover);

            SmoothVectorGui.drawBentoCard(graphics, cx, cy, cardW, cardH, 9.0f, tileFill, tileBorder);
            if (selected) {
                SmoothVectorGui.drawRoundedStroke(graphics, cx, cy, cardW, cardH, 9.0f, 1.25f, accentArgb);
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
            boolean starHover = isHover(mouseX, mouseY, starX, starY, starD, starD);
            int starBg = pinned ? EtherloomTheme.amberSoftFill()
                    : (starHover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
            int starBorder = pinned ? EtherloomTheme.amberSoftBorder() : EtherloomTheme.cardBorder();
            SmoothVectorGui.drawRoundedCard(graphics, starX, starY, starD, starD, 4.5f, starBg, starBorder);
            SmoothTextRenderer.drawCenteredString(graphics, pinned ? "★" : "☆",
                    starX + starD * 0.5f, starY + 2.2f, 6.8f, false,
                    pinned ? 0xFFF59E0B : (starHover ? EtherloomTheme.textSecondary() : EtherloomTheme.textMuted()));

            // Short summary on bottom-left
            float shortMaxW = Math.max(24.0f, starX - (cx + 6.5f) - 3.0f);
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

            if (starHover) {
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

            // Card click: Left selects trait, Right toggles quick-select pin
            regions.add(new InteractiveRegion(cx, cy, cardW, cardH, () -> {
                boolean changed = !trait.id().equals(this.selectedTraitId);
                this.selectedTraitId = trait.id();
                if (this.mode == ShuttleConfig.MODE_STRIP) {
                    this.mode = ShuttleConfig.MODE_WEAVE;
                    changed = true;
                }
                if (changed) {
                    playUiClick(1.12f);
                    syncConfigToServer();
                }
            }, togglePin));

            // Star badge overlay intercepts left-click directly to toggle pin
            regions.add(new InteractiveRegion(starX, starY, starD, starD, togglePin, togglePin));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if ((button != 0 && button != 1) || closing) {
            return super.mouseClicked(mouseX, mouseY, button);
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
