package com.etherloom.modules.weaving.client;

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
import com.mojang.blaze3d.systems.RenderSystem;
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
 * Standalone, resolution-independent 60 FPS control screen for the {@link LawShuttleItem}.
 * Supports all 12 Law Traits in a clean 4x3 grid, customizable Ctrl+Scroll quick-select pins,
 * 3x3 brush &amp; Weave Vision toggles, and inline pointer HUD toggle + drag-position editor.
 */
public class LawShuttleScreen extends ThrottledScreen {

    private static final float PANEL_W = 412.0f;
    private static final float PANEL_H = 308.0f;
    private static final float TOP_BAR_H = 30.0f;

    private static final int COL_TOP_BAR = 0xFFF0F3F8;
    private static final int COL_CANVAS = 0xFFF4F6FA;
    private static final int COL_WHITE = 0xFFFFFFFF;
    private static final int COL_DIVIDER = 0xFFE5EAF2;
    private static final int COL_CARD_BORDER = 0xFFE2E7F0;
    private static final int COL_SOFT_BTN = 0xFFF2F5FA;
    private static final int COL_BLUE_SOFT = 0xFFEAF2FF;
    private static final int COL_BLUE_TEXT = 0xFF2563EB;

    private static final int COL_BLUE = 0xFF3478F6;
    private static final int COL_VIOLET = 0xFF7C3AED;
    private static final int COL_ROSE = 0xFFE11D48;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_AMBER_SOFT = 0xFFFFFBEB;
    private static final int COL_AMBER_BORDER = 0xFFFDE68A;
    private static final int COL_AMBER_TEXT = 0xFFB45309;

    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_TEXT_MUTED = 0xFF8A97AB;

    private static final int COL_SWITCH_OFF = 0xFFCFD6E2;
    private static final int COL_DANGER_TEXT = 0xFFC83737;
    private static final int COL_DANGER_BG_HOVER = 0xFFFEECEC;

    private static final float FONT_HEADING = 10.0f;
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
        this.panelY = (this.height - PANEL_H) * 0.5f;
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
        int scrimAlpha = (int) (eased * 82.0f);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, (scrimAlpha << 24) | 0x0F172A);

        regions.clear();
        deferredTooltips.clear();

        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W * 0.5f;
        float cy = panelY + PANEL_H * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        SmoothVectorGui.drawSoftShadow(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, 9.5f, 3.0f, 0x0F172A, 38);
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, COL_CANVAS);
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, TOP_BAR_H, 12.0f, 12.0f, 0.0f, 0.0f, COL_TOP_BAR);

        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, panelX, panelY + TOP_BAR_H, PANEL_W, hair, COL_DIVIDER);
        SmoothVectorGui.drawRoundedStroke(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, hair, 0xFFDCE3EE);

        Player player = Minecraft.getInstance().player;

        renderTopBar(graphics, mouseX, mouseY, player);

        float contentX = panelX + 10.0f;
        float contentW = PANEL_W - 20.0f;

        float modeY = panelY + TOP_BAR_H + 7.0f;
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
            renderSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY);
        }
    }

    private void renderTopBar(GuiGraphics graphics, int mouseX, int mouseY, Player player) {
        drawScaledItem(graphics, shuttleIcon, panelX + 9.0f, panelY + 7.0f, 0.92f);

        String titleText = Component.translatable("gui.etherloom.weaving.title").getString();
        float titleX = panelX + 28.0f;
        SmoothTextRenderer.drawString(graphics, titleText, titleX, panelY + 9.0f, FONT_HEADING, true, COL_TEXT_PRIMARY);

        if (backpackLinked) {
            float titleW = SmoothTextRenderer.measureWidth(titleText, FONT_HEADING, true);
            String bpBadge = Component.translatable("gui.etherloom.weaving.backpack_badge").getString();
            float bpW = SmoothTextRenderer.measureWidth(bpBadge, FONT_TINY, true) + 12.0f;
            float bpX = titleX + titleW + 7.0f;
            float bpY = panelY + 8.0f;
            SmoothVectorGui.drawRoundedCard(graphics, bpX, bpY, bpW, 14.0f, 7.0f, COL_AMBER_SOFT, COL_AMBER_BORDER);
            SmoothTextRenderer.drawCenteredString(graphics, bpBadge, bpX + bpW * 0.5f, bpY + 3.2f, FONT_TINY, true, COL_AMBER_TEXT);
        }

        // Close button
        float closeD = 15.5f;
        float closeX = panelX + PANEL_W - 9.0f - closeD;
        float closeY = panelY + (TOP_BAR_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? COL_DANGER_BG_HOVER : 0xFFE5EAF3);
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 2.9f, 0.9f,
                closeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose, null));

        // Blank thread stock badge
        int blankCount = player == null ? 0
                : (player.isCreative() ? 99 : LawShuttleItem.countAvailableThreads(player, WeavingItems.BLANK_LAW_THREAD.get(), backpackLinked));
        String countText = player != null && player.isCreative()
                ? Component.translatable("gui.etherloom.weaving.blank_creative").getString()
                : Component.translatable("gui.etherloom.weaving.blank_count", blankCount).getString();
        float pillW = SmoothTextRenderer.measureWidth(countText, FONT_TINY, true) + 23.0f;
        float pillH = 15.5f;
        float pillX = closeX - 6.0f - pillW;
        float pillY = panelY + (TOP_BAR_H - pillH) * 0.5f;
        SmoothVectorGui.drawRoundedCard(graphics, pillX, pillY, pillW, pillH, 7.75f, COL_WHITE, COL_CARD_BORDER);
        drawScaledItem(graphics, blankThreadIcon, pillX + 3.5f, pillY + 2.0f, 0.70f);
        SmoothTextRenderer.drawString(graphics, countText, pillX + 17.5f, pillY + 3.8f, FONT_TINY, true,
                blankCount > 0 ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
        if (isHover(mouseX, mouseY, pillX, pillY, pillW, pillH)) {
            queueTooltip(List.of(
                    Component.translatable("item.etherloom.blank_law_thread"),
                    Component.translatable("tooltip.etherloom.blank_law_thread")
            ));
        }
    }

    private void renderModeCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.5f, COL_WHITE, COL_CARD_BORDER);

        float segX = x + 7.0f;
        float segY = y + 5.5f;
        float segW = w - 14.0f;
        float segH = 18.0f;
        SmoothVectorGui.drawRoundedCard(graphics, segX, segY, segW, segH, 6.0f, COL_SOFT_BTN, COL_DIVIDER);

        float tabW = (segW - 4.0f) / 3.0f;
        int[] modeIds = {ShuttleConfig.MODE_WEAVE, ShuttleConfig.MODE_EXTRACT, ShuttleConfig.MODE_STRIP};
        String[] modeKeys = {
                "gui.etherloom.weaving.mode.weave",
                "gui.etherloom.weaving.mode.extract",
                "gui.etherloom.weaving.mode.strip"
        };
        int[] modeAccents = {COL_BLUE, COL_VIOLET, COL_ROSE};

        for (int i = 0; i < 3; i++) {
            float tx = segX + 2.0f + i * tabW;
            float ty = segY + 2.0f;
            float tw = tabW;
            float th = segH - 4.0f;
            boolean active = (this.mode == modeIds[i]);
            boolean hover = isHover(mouseX, mouseY, tx, ty, tw, th);

            if (active) {
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, 4.5f, modeAccents[i]);
            } else if (hover) {
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, 4.5f, 0xFFE7EDF6);
            }

            String label = Component.translatable(modeKeys[i]).getString();
            SmoothTextRenderer.drawCenteredString(
                    graphics,
                    label,
                    tx + tw * 0.5f,
                    ty + (th - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                    FONT_SMALL,
                    active,
                    active ? COL_WHITE : (hover ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY)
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
                COL_TEXT_SECONDARY
        );
    }

    private void renderControlsRow(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        float gap = 5.0f;
        float brushW = 112.0f;
        float overlayW = 112.0f;
        float hudCardW = w - brushW - overlayW - gap * 2.0f;

        float lerp = 1.0f - (float) Math.exp(-15.0 * dt);
        brushSwitchAnim = approach(brushSwitchAnim, areaBrush3x3 ? 1.0f : 0.0f, lerp);
        overlaySwitchAnim = approach(overlaySwitchAnim, showOverlay ? 1.0f : 0.0f, lerp);
        hudSwitchAnim = approach(hudSwitchAnim, EtherloomConfig.isWeaveHudEnabled() ? 1.0f : 0.0f, lerp);

        // Card 1: 3x3 Planar Brush
        renderCompactToggleCard(
                graphics, mouseX, mouseY,
                x, y, brushW, h,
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
        SmoothVectorGui.drawFloatingCard(graphics, hx, y, hudCardW, h, 8.0f, COL_WHITE, COL_CARD_BORDER);

        String editLabel = Component.translatable("gui.etherloom.weaving.btn.hud_layout").getString();
        float editW = Math.max(40.0f, SmoothTextRenderer.measureWidth(editLabel, FONT_TINY, true) + 12.0f);
        float editH = 16.5f;
        float editX = hx + hudCardW - 6.0f - editW;
        float editY = y + (h - editH) * 0.5f;
        boolean editHover = isHover(mouseX, mouseY, editX, editY, editW, editH);
        SmoothVectorGui.drawRoundedCard(graphics, editX, editY, editW, editH, 5.5f,
                editHover ? COL_BLUE : COL_BLUE_SOFT, editHover ? COL_BLUE : 0xFFC5DCFD);
        SmoothTextRenderer.drawCenteredString(graphics, editLabel, editX + editW * 0.5f,
                editY + (editH - SmoothTextRenderer.lineHeight(FONT_TINY)) * 0.5f,
                FONT_TINY, true, editHover ? COL_WHITE : COL_BLUE_TEXT);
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
        drawIosSwitch(graphics, swX, swY, swW, swH, hudSwitchAnim);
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
                FONT_SMALL, true, COL_TEXT_PRIMARY);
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
            Component label, Component tip, float anim, Runnable onToggle
    ) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.0f, COL_WHITE, COL_CARD_BORDER);

        float swW = 24.0f;
        float swH = 13.0f;
        float swX = x + w - 7.0f - swW;
        float swY = y + (h - swH) * 0.5f;
        drawIosSwitch(graphics, swX, swY, swW, swH, anim);

        float textMaxW = Math.max(24.0f, swX - (x + 8.0f) - 4.0f);
        SmoothTextRenderer.drawString(
                graphics,
                SmoothTextRenderer.trimToWidth(label.getString(), textMaxW, FONT_SMALL, true),
                x + 8.0f,
                y + (h - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                FONT_SMALL,
                true,
                COL_TEXT_PRIMARY
        );

        if (isHover(mouseX, mouseY, x, y, w, h)) {
            queueTooltip(List.of(label, tip));
        }
        regions.add(new InteractiveRegion(x, y, w, h, onToggle, null));
    }

    private void drawIosSwitch(GuiGraphics graphics, float x, float y, float w, float h, float anim) {
        int trackCol = blendColor(COL_SWITCH_OFF, COL_BLUE, anim);
        SmoothVectorGui.fillRoundedRect(graphics, x, y, w, h, h * 0.5f, trackCol);
        float knobR = (h - 3.0f) * 0.5f;
        float knobX = Mth.lerp(anim, x + 1.5f + knobR, x + w - 1.5f - knobR);
        float knobY = y + h * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobX, knobY + 0.35f, knobR + 0.35f, 0x22000000);
        SmoothVectorGui.fillCircle(graphics, knobX, knobY, knobR, COL_WHITE);
    }

    private void renderTraitGridHeader(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w) {
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.section.traits"),
                x + 2.0f, y, FONT_SMALL, true, COL_TEXT_SECONDARY);

        // Quick-select count & Reset-All button on right
        int pinnedCount = Integer.bitCount(quickSelectMask & LawTrait.allTraitsBitMask());
        int totalTraits = LawTrait.values().length;

        String resetLbl = Component.translatable("gui.etherloom.weaving.btn.quick_all").getString();
        float resetW = SmoothTextRenderer.measureWidth(resetLbl, FONT_TINY, true) + 10.0f;
        float resetX = x + w - resetW;
        float resetY = y - 1.5f;
        boolean allPinned = pinnedCount == totalTraits;
        boolean resetHover = !allPinned && isHover(mouseX, mouseY, resetX, resetY, resetW, 11.5f);
        SmoothVectorGui.drawRoundedCard(graphics, resetX, resetY, resetW, 11.5f, 5.75f,
                resetHover ? COL_BLUE_SOFT : COL_SOFT_BTN, resetHover ? 0xFFC5DCFD : COL_DIVIDER);
        SmoothTextRenderer.drawCenteredString(graphics, resetLbl, resetX + resetW * 0.5f, resetY + 2.0f,
                FONT_TINY, true, allPinned ? COL_TEXT_MUTED : (resetHover ? COL_BLUE_TEXT : COL_TEXT_SECONDARY));
        if (!allPinned) {
            regions.add(new InteractiveRegion(resetX, resetY, resetW, 11.5f, () -> {
                this.quickSelectMask = LawTrait.allTraitsBitMask();
                playUiClick(1.1f);
                syncConfigToServer();
            }, null));
        }

        String qsHint = Component.translatable("gui.etherloom.weaving.quick_hint", pinnedCount, totalTraits).getString();
        SmoothTextRenderer.drawRightAlignedString(graphics, qsHint, resetX - 6.0f, y + 0.2f, FONT_TINY, false, COL_TEXT_MUTED);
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
            int softTint = blendColor(COL_WHITE, accentArgb, selected ? 0.13f : (hover ? 0.06f : 0.0f));
            int borderCol = selected ? accentArgb : (hover ? blendColor(COL_CARD_BORDER, accentArgb, 0.55f) : COL_CARD_BORDER);

            SmoothVectorGui.drawFloatingCard(graphics, cx, cy, cardW, cardH, 8.0f, softTint, borderCol);
            if (selected) {
                SmoothVectorGui.drawRoundedStroke(graphics, cx, cy, cardW, cardH, 8.0f, 1.15f, accentArgb);
            }

            // Icon plate
            float badgeR = 9.5f;
            float badgeCx = cx + 14.5f;
            float badgeCy = cy + 15.5f;
            SmoothVectorGui.fillCircle(graphics, badgeCx, badgeCy, badgeR, blendColor(COL_WHITE, accentArgb, 0.16f));
            drawScaledItem(graphics, traitIcons[i], badgeCx - 6.8f, badgeCy - 6.8f, 0.85f);

            // Live combined stock pill (inventory + linked Sophisticated Backpacks)
            int invCount = player == null ? 0 : LawShuttleItem.countAvailableThreads(player, trait.threadItem(), backpackLinked);
            String stockStr = creative ? "∞" : ("×" + invCount);
            int stockBg = (creative || invCount > 0) ? blendColor(COL_WHITE, accentArgb, 0.15f) : COL_SOFT_BTN;
            int stockFg = (creative || invCount > 0) ? darkenForText(rgb) : COL_TEXT_MUTED;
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
                    COL_TEXT_PRIMARY
            );

            // Clickable Quick-Select Star Badge at bottom-right
            float starD = 12.0f;
            float starX = cx + cardW - 5.0f - starD;
            float starY = cy + cardH - 5.0f - starD;
            boolean starHover = isHover(mouseX, mouseY, starX, starY, starD, starD);
            int starBg = pinned ? COL_AMBER_SOFT : (starHover ? 0xFFE9EEF7 : COL_SOFT_BTN);
            int starBorder = pinned ? COL_AMBER_BORDER : COL_DIVIDER;
            SmoothVectorGui.drawRoundedCard(graphics, starX, starY, starD, starD, 4.0f, starBg, starBorder);
            SmoothTextRenderer.drawCenteredString(graphics, pinned ? "★" : "☆",
                    starX + starD * 0.5f, starY + 2.2f, 6.8f, false,
                    pinned ? COL_AMBER : (starHover ? COL_TEXT_SECONDARY : COL_TEXT_MUTED));

            // Short summary on bottom-left
            float shortMaxW = Math.max(24.0f, starX - (cx + 6.5f) - 3.0f);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.shortName().getString(), shortMaxW, FONT_TINY, false),
                    cx + 6.5f,
                    cy + 30.0f,
                    FONT_TINY,
                    false,
                    COL_TEXT_SECONDARY
            );
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.sourceHint().getString(), shortMaxW, 5.7f, false),
                    cx + 6.5f,
                    cy + 40.0f,
                    5.7f,
                    false,
                    COL_TEXT_MUTED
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

    private void renderSmoothTooltip(GuiGraphics graphics, List<Component> rawLines, int mouseX, int mouseY) {
        List<String> wrapped = new ArrayList<>();
        float maxW = 0.0f;
        for (int i = 0; i < rawLines.size(); i++) {
            List<String> sub = SmoothTextRenderer.wrapLines(rawLines.get(i).getString(), 190.0f, FONT_SMALL, i == 0);
            for (String s : sub) {
                wrapped.add(s);
                maxW = Math.max(maxW, SmoothTextRenderer.measureWidth(s, FONT_SMALL, i == 0));
            }
        }
        if (wrapped.isEmpty()) {
            return;
        }
        float lh = SmoothTextRenderer.lineHeight(FONT_SMALL);
        float padX = 9.0f;
        float padY = 6.5f;
        float tipW = maxW + padX * 2.0f;
        float tipH = wrapped.size() * lh + padY * 2.0f - 1.5f;

        float tx = mouseX + 10.0f;
        float ty = mouseY - tipH * 0.5f;
        if (tx + tipW > this.width - 6.0f) {
            tx = mouseX - tipW - 10.0f;
        }
        tx = Mth.clamp(tx, 6.0f, Math.max(6.0f, this.width - tipW - 6.0f));
        ty = Mth.clamp(ty, 6.0f, Math.max(6.0f, this.height - tipH - 6.0f));

        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, 400.0f);
        RenderSystem.disableDepthTest();
        SmoothVectorGui.drawSoftShadow(graphics, tx, ty, tipW, tipH, 7.0f, 4.5f, 1.8f, 0x0F172A, 34);
        SmoothVectorGui.drawRoundedCard(graphics, tx, ty, tipW, tipH, 7.0f, 0xFCFFFFFF, 0xFFD8E1EE);

        float ly = ty + padY;
        for (int i = 0; i < wrapped.size(); i++) {
            boolean primary = (i == 0);
            SmoothTextRenderer.drawString(graphics, wrapped.get(i), tx + padX, ly, FONT_SMALL,
                    primary && wrapped.size() > 1, primary ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY);
            ly += lh;
        }
        RenderSystem.enableDepthTest();
        graphics.pose().popPose();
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
        if (button == 0 && (mouseX < panelX || mouseX > panelX + PANEL_W || mouseY < panelY || mouseY > panelY + PANEL_H)) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static float approach(float cur, float target, float lerp) {
        float next = Mth.lerp(lerp, cur, target);
        return Math.abs(next - target) < 0.005f ? target : next;
    }

    private static int blendColor(int c1, int c2, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(Mth.lerp(clamped, a1, a2));
        int r = Math.round(Mth.lerp(clamped, r1, r2));
        int g = Math.round(Mth.lerp(clamped, g1, g2));
        int b = Math.round(Mth.lerp(clamped, b1, b2));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int darkenForText(int rgb) {
        int r = Math.round(((rgb >>> 16) & 0xFF) * 0.62f);
        int g = Math.round(((rgb >>> 8) & 0xFF) * 0.62f);
        int b = Math.round((rgb & 0xFF) * 0.62f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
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
