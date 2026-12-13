package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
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
 * Extends {@link ThrottledScreen} (zero JEI/REI interference) and follows Etherloom's clean
 * daylight rounded-card design language.
 */
public class LawShuttleScreen extends ThrottledScreen {

    private static final float PANEL_W = 356.0f;
    private static final float PANEL_H = 274.0f;
    private static final float TOP_BAR_H = 32.0f;

    private static final int COL_TOP_BAR = 0xFFF0F3F8;
    private static final int COL_CANVAS = 0xFFF4F6FA;
    private static final int COL_WHITE = 0xFFFFFFFF;
    private static final int COL_DIVIDER = 0xFFE5EAF2;
    private static final int COL_CARD_BORDER = 0xFFE2E7F0;
    private static final int COL_SOFT_BTN = 0xFFF2F5FA;

    private static final int COL_BLUE = 0xFF3478F6;
    private static final int COL_VIOLET = 0xFF7C3AED;
    private static final int COL_ROSE = 0xFFE11D48;

    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_TEXT_MUTED = 0xFF8A97AB;

    private static final int COL_SWITCH_OFF = 0xFFCFD6E2;
    private static final int COL_INFO_BADGE = 0xFFC5CDD9;

    private static final int COL_DANGER_TEXT = 0xFFC83737;
    private static final int COL_DANGER_BG_HOVER = 0xFFFEECEC;

    private static final float FONT_HEADING = 10.2f;
    private static final float FONT_BODY = 8.4f;
    private static final float FONT_SMALL = 7.3f;
    private static final float FONT_TINY = 6.6f;

    private final InteractionHand hand;
    private int mode;
    private String selectedTraitId;
    private boolean areaBrush3x3;
    private boolean showOverlay;

    private float openAnim = 0.0f;
    private float brushSwitchAnim;
    private float overlaySwitchAnim;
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
        this.brushSwitchAnim = areaBrush3x3 ? 1.0f : 0.0f;
        this.overlaySwitchAnim = showOverlay ? 1.0f : 0.0f;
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
        ShuttleConfig updated = new ShuttleConfig(mode, selectedTraitId, areaBrush3x3, showOverlay);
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
                updated.showOverlay()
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

        // Diffused window drop shadow + unified rounded canvas
        SmoothVectorGui.drawSoftShadow(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, 9.5f, 3.0f, 0x0F172A, 38);
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, COL_CANVAS);
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, TOP_BAR_H, 12.0f, 12.0f, 0.0f, 0.0f, COL_TOP_BAR);

        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, panelX, panelY + TOP_BAR_H, PANEL_W, hair, COL_DIVIDER);
        SmoothVectorGui.drawRoundedStroke(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, hair, 0xFFDCE3EE);

        Player player = Minecraft.getInstance().player;

        renderTopBar(graphics, mouseX, mouseY, player);

        float contentX = panelX + 12.0f;
        float contentW = PANEL_W - 24.0f;

        float modeY = panelY + TOP_BAR_H + 8.0f;
        float modeH = 44.0f;
        renderModeCard(graphics, mouseX, mouseY, contentX, modeY, contentW, modeH);

        float toggleY = modeY + modeH + 6.0f;
        float toggleH = 32.0f;
        renderToggleRow(graphics, mouseX, mouseY, dt, contentX, toggleY, contentW, toggleH);

        float gridHeaderY = toggleY + toggleH + 7.0f;
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.weaving.section.traits"),
                contentX + 2.0f, gridHeaderY, FONT_SMALL, true, COL_TEXT_SECONDARY);
        SmoothTextRenderer.drawRightAlignedString(graphics,
                Component.translatable("gui.etherloom.weaving.max_stack_hint", LawTrait.MAX_TRAITS_PER_BLOCK).getString(),
                contentX + contentW - 2.0f, gridHeaderY + 0.3f, FONT_TINY, false, COL_TEXT_MUTED);

        float gridY = gridHeaderY + 13.0f;
        renderTraitGrid(graphics, mouseX, mouseY, player, contentX, gridY, contentW);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            renderSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY);
        }
    }

    private void renderTopBar(GuiGraphics graphics, int mouseX, int mouseY, Player player) {
        drawScaledItem(graphics, shuttleIcon, panelX + 10.0f, panelY + 8.0f, 0.95f);

        String titleText = Component.translatable("gui.etherloom.weaving.title").getString();
        SmoothTextRenderer.drawString(graphics, titleText, panelX + 30.0f, panelY + 9.5f, FONT_HEADING, true, COL_TEXT_PRIMARY);

        // Close button
        float closeD = 16.0f;
        float closeX = panelX + PANEL_W - 10.0f - closeD;
        float closeY = panelY + (TOP_BAR_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? COL_DANGER_BG_HOVER : 0xFFE5EAF3);
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose));

        // Blank thread stock badge
        int blankCount = player == null ? 0
                : (player.isCreative() ? 99 : LawShuttleItem.countItemInInventory(player, WeavingItems.BLANK_LAW_THREAD.get()));
        String countText = player != null && player.isCreative()
                ? Component.translatable("gui.etherloom.weaving.blank_creative").getString()
                : Component.translatable("gui.etherloom.weaving.blank_count", blankCount).getString();
        float pillW = SmoothTextRenderer.measureWidth(countText, FONT_TINY, true) + 24.0f;
        float pillH = 16.0f;
        float pillX = closeX - 6.0f - pillW;
        float pillY = panelY + (TOP_BAR_H - pillH) * 0.5f;
        SmoothVectorGui.drawRoundedCard(graphics, pillX, pillY, pillW, pillH, 8.0f, COL_WHITE, COL_CARD_BORDER);
        drawScaledItem(graphics, blankThreadIcon, pillX + 3.5f, pillY + 2.0f, 0.72f);
        SmoothTextRenderer.drawString(graphics, countText, pillX + 18.0f, pillY + 4.0f, FONT_TINY, true,
                blankCount > 0 ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
        if (isHover(mouseX, mouseY, pillX, pillY, pillW, pillH)) {
            queueTooltip(List.of(
                    Component.translatable("item.etherloom.blank_law_thread"),
                    Component.translatable("tooltip.etherloom.blank_law_thread")
            ));
        }
    }

    private void renderModeCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 9.0f, COL_WHITE, COL_CARD_BORDER);

        float segX = x + 8.0f;
        float segY = y + 6.5f;
        float segW = w - 16.0f;
        float segH = 19.0f;
        SmoothVectorGui.drawRoundedCard(graphics, segX, segY, segW, segH, 6.5f, COL_SOFT_BTN, COL_DIVIDER);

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
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, 5.0f, modeAccents[i]);
            } else if (hover) {
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, 5.0f, 0xFFE7EDF6);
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
            }));
        }

        // Dynamic mode instruction line
        String hintKey = switch (this.mode) {
            case ShuttleConfig.MODE_EXTRACT -> "gui.etherloom.weaving.hint.extract";
            case ShuttleConfig.MODE_STRIP -> "gui.etherloom.weaving.hint.strip";
            default -> "gui.etherloom.weaving.hint.weave";
        };
        String hintText = Component.translatable(hintKey).getString();
        SmoothTextRenderer.drawCenteredString(
                graphics,
                SmoothTextRenderer.trimToWidth(hintText, w - 18.0f, FONT_TINY, false),
                x + w * 0.5f,
                y + 30.2f,
                FONT_TINY,
                false,
                COL_TEXT_SECONDARY
        );
    }

    private void renderToggleRow(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        float gap = 6.0f;
        float halfW = (w - gap) * 0.5f;

        float lerp = 1.0f - (float) Math.exp(-15.0 * dt);
        brushSwitchAnim = approach(brushSwitchAnim, areaBrush3x3 ? 1.0f : 0.0f, lerp);
        overlaySwitchAnim = approach(overlaySwitchAnim, showOverlay ? 1.0f : 0.0f, lerp);

        renderToggleCard(
                graphics, mouseX, mouseY,
                x, y, halfW, h,
                Component.translatable("gui.etherloom.weaving.toggle.brush"),
                Component.translatable("gui.etherloom.weaving.tip.brush"),
                brushSwitchAnim,
                () -> {
                    areaBrush3x3 = !areaBrush3x3;
                    playUiClick(areaBrush3x3 ? 1.12f : 0.92f);
                    syncConfigToServer();
                }
        );

        renderToggleCard(
                graphics, mouseX, mouseY,
                x + halfW + gap, y, halfW, h,
                Component.translatable("gui.etherloom.weaving.toggle.overlay"),
                Component.translatable("gui.etherloom.weaving.tip.overlay"),
                overlaySwitchAnim,
                () -> {
                    showOverlay = !showOverlay;
                    playUiClick(showOverlay ? 1.12f : 0.92f);
                    syncConfigToServer();
                }
        );
    }

    private void renderToggleCard(
            GuiGraphics graphics, int mouseX, int mouseY,
            float x, float y, float w, float h,
            Component label, Component tip, float anim, Runnable onToggle
    ) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.5f, COL_WHITE, COL_CARD_BORDER);

        float swW = 28.0f;
        float swH = 15.0f;
        float swX = x + w - 9.0f - swW;
        float swY = y + (h - swH) * 0.5f;
        int trackCol = blendColor(COL_SWITCH_OFF, COL_BLUE, anim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, trackCol);
        float knobR = (swH - 3.4f) * 0.5f;
        float knobX = Mth.lerp(anim, swX + 1.7f + knobR, swX + swW - 1.7f - knobR);
        float knobY = swY + swH * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobX, knobY + 0.4f, knobR + 0.4f, 0x22000000);
        SmoothVectorGui.fillCircle(graphics, knobX, knobY, knobR, COL_WHITE);

        // Info icon next to switch
        float infoX = swX - 15.0f;
        float infoY = y + (h - 10.5f) * 0.5f;
        boolean infoHover = isHover(mouseX, mouseY, infoX, infoY, 10.5f, 10.5f);
        SmoothVectorGui.drawInfoIcon(graphics, infoX + 5.25f, infoY + 5.25f, 4.9f,
                infoHover ? COL_BLUE : COL_INFO_BADGE, COL_WHITE);
        if (infoHover) {
            queueTooltip(List.of(label, tip));
        }

        float textMaxW = Math.max(30.0f, infoX - (x + 10.0f) - 4.0f);
        SmoothTextRenderer.drawString(
                graphics,
                SmoothTextRenderer.trimToWidth(label.getString(), textMaxW, FONT_BODY, true),
                x + 10.0f,
                y + (h - SmoothTextRenderer.lineHeight(FONT_BODY)) * 0.5f,
                FONT_BODY,
                true,
                COL_TEXT_PRIMARY
        );

        regions.add(new InteractiveRegion(swX - 2.0f, swY - 2.0f, swW + 4.0f, swH + 4.0f, onToggle));
    }

    private void renderTraitGrid(GuiGraphics graphics, int mouseX, int mouseY, Player player, float x, float y, float w) {
        LawTrait[] traits = LawTrait.values();
        int cols = 3;
        float gapX = 6.0f;
        float gapY = 6.0f;
        float cardW = (w - gapX * (cols - 1)) / cols;
        float cardH = 58.0f;

        boolean creative = player != null && player.isCreative();

        for (int i = 0; i < traits.length; i++) {
            LawTrait trait = traits[i];
            int col = i % cols;
            int row = i / cols;
            float cx = x + col * (cardW + gapX);
            float cy = y + row * (cardH + gapY);

            boolean selected = trait.id().equals(this.selectedTraitId);
            boolean hover = isHover(mouseX, mouseY, cx, cy, cardW, cardH);

            int rgb = trait.colorRgb();
            int accentArgb = 0xFF000000 | rgb;
            int softTint = blendColor(COL_WHITE, accentArgb, selected ? 0.12f : (hover ? 0.06f : 0.0f));
            int borderCol = selected ? accentArgb : (hover ? blendColor(COL_CARD_BORDER, accentArgb, 0.55f) : COL_CARD_BORDER);

            SmoothVectorGui.drawFloatingCard(graphics, cx, cy, cardW, cardH, 8.5f, softTint, borderCol);
            if (selected) {
                SmoothVectorGui.drawRoundedStroke(graphics, cx, cy, cardW, cardH, 8.5f, 1.15f, accentArgb);
            }

            // Soft tinted circular icon plate
            float badgeR = 11.0f;
            float badgeCx = cx + 16.5f;
            float badgeCy = cy + 17.5f;
            int plateBg = blendColor(COL_WHITE, accentArgb, 0.16f);
            SmoothVectorGui.fillCircle(graphics, badgeCx, badgeCy, badgeR, plateBg);
            drawScaledItem(graphics, traitIcons[i], badgeCx - 7.5f, badgeCy - 7.5f, 0.94f);

            // Live inventory count pill in top-right
            int invCount = player == null ? 0 : LawShuttleItem.countItemInInventory(player, trait.threadItem());
            String stockStr = creative ? "∞" : ("×" + invCount);
            int stockBg = (creative || invCount > 0) ? blendColor(COL_WHITE, accentArgb, 0.15f) : COL_SOFT_BTN;
            int stockFg = (creative || invCount > 0) ? darkenForText(rgb) : COL_TEXT_MUTED;
            float stockW = Math.max(20.0f, SmoothTextRenderer.measureWidth(stockStr, FONT_TINY, true) + 9.0f);
            float stockX = cx + cardW - 6.0f - stockW;
            float stockY = cy + 6.0f;
            SmoothVectorGui.fillRoundedRect(graphics, stockX, stockY, stockW, 12.5f, 6.25f, stockBg);
            SmoothTextRenderer.drawCenteredString(graphics, stockStr, stockX + stockW * 0.5f, stockY + 2.4f, FONT_TINY, true, stockFg);

            // Trait display name
            float textX = cx + 31.5f;
            float nameMaxW = Math.max(24.0f, stockX - textX - 3.0f);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(trait.displayName().getString(), nameMaxW, FONT_BODY, true),
                    textX,
                    cy + 13.0f,
                    FONT_BODY,
                    true,
                    COL_TEXT_PRIMARY
            );

            // Short effect summary across lower half
            String shortDesc = trait.shortName().getString();
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(shortDesc, cardW - 14.0f, FONT_TINY, false),
                    cx + 7.5f,
                    cy + 34.0f,
                    FONT_TINY,
                    false,
                    COL_TEXT_SECONDARY
            );

            // Source hint footer
            String srcLine = trait.sourceHint().getString();
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(srcLine, cardW - 14.0f, 6.1f, false),
                    cx + 7.5f,
                    cy + 44.5f,
                    6.1f,
                    false,
                    COL_TEXT_MUTED
            );

            if (hover) {
                List<Component> tip = new ArrayList<>();
                tip.add(trait.displayName());
                tip.add(trait.description());
                tip.add(Component.translatable("gui.etherloom.weaving.tip.sources", trait.sourceHint()));
                if (!selected) {
                    tip.add(Component.translatable("gui.etherloom.weaving.tip.select_trait"));
                }
                queueTooltip(tip);
            }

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
            }));
        }
    }

    private void renderSmoothTooltip(GuiGraphics graphics, List<Component> rawLines, int mouseX, int mouseY) {
        List<String> wrapped = new ArrayList<>();
        float maxW = 0.0f;
        for (int i = 0; i < rawLines.size(); i++) {
            List<String> sub = SmoothTextRenderer.wrapLines(rawLines.get(i).getString(), 185.0f, FONT_SMALL, i == 0);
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
        if (button != 0 || closing) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (int i = regions.size() - 1; i >= 0; i--) {
            InteractiveRegion r = regions.get(i);
            if (mouseX >= r.x && mouseX < r.x + r.w && mouseY >= r.y && mouseY < r.y + r.h) {
                r.action.run();
                return true;
            }
        }
        if (mouseX < panelX || mouseX > panelX + PANEL_W || mouseY < panelY || mouseY > panelY + PANEL_H) {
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

    private record InteractiveRegion(float x, float y, float w, float h, Runnable action) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
