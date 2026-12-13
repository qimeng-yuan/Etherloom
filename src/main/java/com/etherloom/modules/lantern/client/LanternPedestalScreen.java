package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity.EffectRangeSpec;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.domain.PedestalGuiController;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.item.PedestalPowerCoreItem;
import com.etherloom.modules.lantern.network.PedestalControlPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Standalone, resolution-independent, 60 FPS Light-Domain Pedestal management GUI.
 * <p>
 * Extends {@link ThrottledScreen} (never triggers JEI/REI overlays) and uses the exact same
 * clean daylight rounded-card design language as {@link LanternScreen}. Allows mounting/swapping/removing
 * pedestal-compatible Domain Lanterns, inserting/swapping/removing Pedestal Power Cores, and jumping
 * directly into the mounted lantern's control panel.
 */
public class LanternPedestalScreen extends ThrottledScreen {

    private static final float PANEL_W = 342.0f;
    private static final float PANEL_H = 266.0f;
    private static final float TOP_BAR_H = 32.0f;

    // Clean Daylight Settings Palette (matched to LanternScreen)
    private static final int COL_TOP_BAR = 0xFFF0F3F8;
    private static final int COL_CANVAS = 0xFFF4F6FA;
    private static final int COL_WHITE = 0xFFFFFFFF;
    private static final int COL_DIVIDER = 0xFFE5EAF2;
    private static final int COL_CARD_BORDER = 0xFFE2E7F0;
    private static final int COL_SOFT_BTN = 0xFFF2F5FA;
    private static final int COL_SOFT_BTN_HOVER = 0xFFE8EEF7;

    private static final int COL_BLUE = 0xFF3478F6;
    private static final int COL_BLUE_HOVER = 0xFF2563EB;
    private static final int COL_BLUE_SOFT = 0xFFEAF2FF;
    private static final int COL_BLUE_TEXT = 0xFF2563EB;

    private static final int COL_EMERALD = 0xFF10B981;
    private static final int COL_EMERALD_SOFT = 0xFFECFDF5;
    private static final int COL_EMERALD_BORDER = 0xFFA7F3D0;
    private static final int COL_EMERALD_TEXT = 0xFF047857;

    private static final int COL_AMBER_SOFT = 0xFFFFFBEB;
    private static final int COL_AMBER_BORDER = 0xFFFDE68A;
    private static final int COL_AMBER_TEXT = 0xFFB45309;

    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_TEXT_MUTED = 0xFF8A97AB;

    private static final int COL_SWITCH_OFF = 0xFFCFD6E2;
    private static final int COL_INFO_BADGE = 0xFFC5CDD9;

    private static final int COL_DANGER_TEXT = 0xFFC83737;
    private static final int COL_DANGER_BG_HOVER = 0xFFFEECEC;
    private static final int COL_DANGER_BORDER_HOVER = 0xFFF5B8B8;

    private static final float FONT_HEADING = 10.2f;
    private static final float FONT_BODY = 8.4f;
    private static final float FONT_SMALL = 7.3f;
    private static final float FONT_TINY = 6.6f;

    private static final int MAX_VISIBLE_SLOTS = 11;

    private final BlockPos pedestalPos;
    private ItemStack mountedLantern;
    private ItemStack socketedCore;
    private boolean redstonePaused;
    private boolean showRange;

    private float openAnim = 0.0f;
    private float rangeSwitchAnim;
    private boolean closing = false;
    private long lastPollMs = 0L;

    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private float panelX;
    private float panelY;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<TooltipRequest> deferredTooltips = new ArrayList<>();
    private ItemStack pedestalIcon = ItemStack.EMPTY;

    public LanternPedestalScreen(
            BlockPos pedestalPos,
            ItemStack mountedLantern,
            ItemStack socketedCore,
            boolean redstonePaused,
            boolean showRange
    ) {
        super(Component.translatable("gui.etherloom.pedestal.title"));
        this.pedestalPos = pedestalPos;
        this.mountedLantern = mountedLantern != null ? mountedLantern.copy() : ItemStack.EMPTY;
        this.socketedCore = socketedCore != null ? socketedCore.copy() : ItemStack.EMPTY;
        this.redstonePaused = redstonePaused;
        this.showRange = showRange;
        this.rangeSwitchAnim = showRange ? 1.0f : 0.0f;
    }

    public BlockPos pedestalPos() {
        return pedestalPos;
    }

    public void applyServerSync(
            ItemStack updatedLantern,
            ItemStack updatedCore,
            boolean updatedRedstonePaused,
            boolean updatedShowRange,
            String newFeedbackKey
    ) {
        this.mountedLantern = updatedLantern != null ? updatedLantern.copy() : ItemStack.EMPTY;
        this.socketedCore = updatedCore != null ? updatedCore.copy() : ItemStack.EMPTY;
        this.redstonePaused = updatedRedstonePaused;
        this.showRange = updatedShowRange;
        if (newFeedbackKey != null && !newFeedbackKey.isEmpty()) {
            this.feedbackKey = newFeedbackKey;
            this.feedbackTimeMs = System.currentTimeMillis();
        }
        invalidateGuiCache();
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - PANEL_W) * 0.5f;
        this.panelY = (this.height - PANEL_H) * 0.5f;
        if (this.pedestalIcon.isEmpty()) {
            this.pedestalIcon = new ItemStack(LanternItems.LANTERN_PEDESTAL.get());
        }
    }

    private void sendAction(PedestalGuiController.Action action, int arg1) {
        PacketDistributor.sendToServer(new PedestalControlPayload(this.pedestalPos, action.id(), arg1));
    }

    private void sendAction(PedestalGuiController.Action action) {
        sendAction(action, 0);
    }

    private static void playUiClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), pitch, 0.42f)
        );
    }

    private boolean hasMatchingCore() {
        return !mountedLantern.isEmpty()
                && socketedCore.getItem() instanceof PedestalPowerCoreItem powerCore
                && powerCore.matchesLantern(mountedLantern);
    }

    private boolean isRunning() {
        if (redstonePaused || mountedLantern.isEmpty() || !(mountedLantern.getItem() instanceof DomainLanternItem)) {
            return false;
        }
        LanternFuelComponent data = DomainLanternItem.getFuelData(mountedLantern);
        return hasMatchingCore() ? data.enabled() : data.isActive();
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

        long nowMs = System.currentTimeMillis();
        if (!closing && nowMs - lastPollMs > 700L) {
            lastPollMs = nowMs;
            sendAction(PedestalGuiController.Action.SYNC_POLL);
        }

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);

        // Soft backdrop scrim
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

        renderTopBar(graphics, mouseX, mouseY);

        float cardX = panelX + 12.0f;
        float cardW = PANEL_W - 24.0f;
        float lanternCardY = panelY + TOP_BAR_H + 8.0f;
        float cardH = 85.0f;

        renderLanternCard(graphics, mouseX, mouseY, cardX, lanternCardY, cardW, cardH);
        renderCoreCard(graphics, mouseX, mouseY, cardX, lanternCardY + cardH + 6.0f, cardW, cardH);
        renderRangePreviewCard(graphics, mouseX, mouseY, dt, cardX, lanternCardY + (cardH + 6.0f) * 2.0f, cardW, 38.0f);
        renderFeedbackToast(graphics, nowMs);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            renderSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY);
        }
    }

    private void renderTopBar(GuiGraphics graphics, int mouseX, int mouseY) {
        // Pedestal icon + title
        graphics.pose().pushPose();
        graphics.pose().translate(panelX + 10.0f, panelY + 8.0f, 0.0f);
        graphics.pose().scale(0.95f, 0.95f, 1.0f);
        graphics.renderItem(pedestalIcon, 0, 0);
        graphics.pose().popPose();

        String titleText = Component.translatable("gui.etherloom.pedestal.title").getString();
        float titleX = panelX + 30.0f;
        SmoothTextRenderer.drawString(graphics, titleText, titleX, panelY + 9.5f, FONT_HEADING, true, COL_TEXT_PRIMARY);

        // Coordinate badge
        float titleW = SmoothTextRenderer.measureWidth(titleText, FONT_HEADING, true);
        String coordText = pedestalPos.getX() + " · " + pedestalPos.getY() + " · " + pedestalPos.getZ();
        float coordW = SmoothTextRenderer.measureWidth(coordText, FONT_TINY, false) + 10.0f;
        float coordX = titleX + titleW + 8.0f;
        float coordY = panelY + 9.0f;
        SmoothVectorGui.drawRoundedCard(graphics, coordX, coordY, coordW, 14.0f, 7.0f, 0xFFE8EDF5, 0xFFD9E1EE);
        SmoothTextRenderer.drawCenteredString(graphics, coordText, coordX + coordW * 0.5f, coordY + 3.1f, FONT_TINY, false, COL_TEXT_MUTED);

        // Right-side circular close button
        float closeD = 16.0f;
        float closeX = panelX + PANEL_W - 10.0f - closeD;
        float closeY = panelY + (TOP_BAR_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? COL_DANGER_BG_HOVER : 0xFFE5EAF3);
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose));

        // Status pill next to close button
        String statusKey;
        int pillBg;
        int pillBorder;
        int pillFg;
        if (redstonePaused) {
            statusKey = "gui.etherloom.pedestal.status.redstone";
            pillBg = COL_AMBER_SOFT;
            pillBorder = COL_AMBER_BORDER;
            pillFg = COL_AMBER_TEXT;
        } else if (mountedLantern.isEmpty()) {
            statusKey = "gui.etherloom.pedestal.status.empty";
            pillBg = COL_SOFT_BTN;
            pillBorder = COL_DIVIDER;
            pillFg = COL_TEXT_MUTED;
        } else if (hasMatchingCore() && isRunning()) {
            statusKey = "gui.etherloom.pedestal.status.permanent";
            pillBg = COL_EMERALD_SOFT;
            pillBorder = COL_EMERALD_BORDER;
            pillFg = COL_EMERALD_TEXT;
        } else if (isRunning()) {
            statusKey = "gui.etherloom.pedestal.status.running";
            pillBg = COL_BLUE_SOFT;
            pillBorder = 0xFFC5DCFD;
            pillFg = COL_BLUE_TEXT;
        } else {
            statusKey = "gui.etherloom.pedestal.status.paused";
            pillBg = COL_SOFT_BTN;
            pillBorder = COL_DIVIDER;
            pillFg = COL_TEXT_SECONDARY;
        }

        String statusStr = Component.translatable(statusKey).getString();
        float statusW = SmoothTextRenderer.measureWidth(statusStr, FONT_SMALL, true) + 14.0f;
        float statusX = closeX - 6.0f - statusW;
        float statusY = panelY + 8.0f;
        SmoothVectorGui.drawRoundedCard(graphics, statusX, statusY, statusW, 16.0f, 8.0f, pillBg, pillBorder);
        SmoothTextRenderer.drawCenteredString(graphics, statusStr, statusX + statusW * 0.5f, statusY + 3.6f, FONT_SMALL, true, pillFg);
    }

    private void renderLanternCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 9.0f, COL_WHITE, COL_CARD_BORDER);

        boolean hasLantern = !mountedLantern.isEmpty();
        boolean permanent = hasMatchingCore();

        // Showcase slot
        float slotSize = 26.0f;
        float slotX = x + 10.0f;
        float slotY = y + 7.5f;
        int slotBg = hasLantern ? (permanent ? COL_EMERALD_SOFT : COL_BLUE_SOFT) : 0xFFF6F8FC;
        int slotBorder = hasLantern ? (permanent ? COL_EMERALD_BORDER : 0xFFC5DCFD) : COL_DIVIDER;
        SmoothVectorGui.drawRoundedCard(graphics, slotX, slotY, slotSize, slotSize, 6.5f, slotBg, slotBorder);

        if (hasLantern) {
            drawScaledItem(graphics, mountedLantern, slotX + 3.5f, slotY + 3.5f, 1.18f);
            if (isHover(mouseX, mouseY, slotX, slotY, slotSize, slotSize)) {
                List<Component> lines = new ArrayList<>();
                lines.add(mountedLantern.getHoverName());
                if (permanent) {
                    lines.add(Component.translatable("gui.etherloom.pedestal.core_match"));
                } else {
                    LanternFuelComponent fd = DomainLanternItem.getFuelData(mountedLantern);
                    lines.add(Component.translatable("gui.etherloom.pedestal.fuel_remaining",
                            DomainLanternItem.formatTicks(fd.fuelTicks())));
                }
                queueTooltip(lines);
            }
        } else {
            SmoothTextRenderer.drawCenteredString(graphics, "—", slotX + slotSize * 0.5f, slotY + 8.0f, FONT_BODY, false, COL_TEXT_MUTED);
        }

        // Right-side action buttons when a lantern is mounted
        float textRightLimit = x + w - 10.0f;
        if (hasLantern) {
            String removeLabel = Component.translatable("gui.etherloom.pedestal.btn.remove_lantern").getString();
            float removeW = Math.max(36.0f, SmoothTextRenderer.measureWidth(removeLabel, FONT_SMALL, false) + 14.0f);
            float removeX = x + w - 10.0f - removeW;
            float btnY = y + 10.5f;
            float btnH = 20.0f;
            renderActionPill(graphics, mouseX, mouseY, removeX, btnY, removeW, btnH,
                    removeLabel, null, PillStyle.DANGER_SOFT, () -> {
                        playUiClick(0.92f);
                        sendAction(PedestalGuiController.Action.REMOVE_LANTERN);
                    });

            String cfgLabel = Component.translatable("gui.etherloom.pedestal.btn.open_lantern_gui").getString();
            float cfgW = Math.max(54.0f, SmoothTextRenderer.measureWidth(cfgLabel, FONT_SMALL, true) + 16.0f);
            float cfgX = removeX - 5.0f - cfgW;
            renderActionPill(graphics, mouseX, mouseY, cfgX, btnY, cfgW, btnH,
                    cfgLabel, Component.translatable("gui.etherloom.pedestal.tip.open_lantern_gui"), PillStyle.PRIMARY_BLUE, () -> {
                        playUiClick(1.08f);
                        sendAction(PedestalGuiController.Action.OPEN_LANTERN_GUI);
                    });
            textRightLimit = cfgX - 8.0f;
        }

        // Mounted lantern title + subtitle
        float textX = slotX + slotSize + 9.0f;
        float maxTextW = Math.max(40.0f, textRightLimit - textX);
        String title = hasLantern
                ? mountedLantern.getHoverName().getString()
                : Component.translatable("gui.etherloom.pedestal.lantern_empty").getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(title, maxTextW, FONT_BODY, true),
                textX, y + 9.0f, FONT_BODY, true, hasLantern ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY);

        String sub;
        int subCol;
        if (!hasLantern) {
            sub = Component.translatable("gui.etherloom.pedestal.lantern_empty_sub").getString();
            subCol = COL_TEXT_MUTED;
        } else if (permanent) {
            sub = Component.translatable("gui.etherloom.pedestal.core_match").getString();
            subCol = COL_EMERALD_TEXT;
        } else {
            LanternFuelComponent fd = DomainLanternItem.getFuelData(mountedLantern);
            if (fd.hasFuel()) {
                sub = Component.translatable("gui.etherloom.pedestal.fuel_remaining",
                        DomainLanternItem.formatTicks(fd.fuelTicks())).getString();
                subCol = COL_TEXT_SECONDARY;
            } else {
                sub = Component.translatable("gui.etherloom.pedestal.fuel_empty").getString();
                subCol = COL_AMBER_TEXT;
            }
        }
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(sub, maxTextW, FONT_TINY, false),
                textX, y + 22.0f, FONT_TINY, false, subCol);

        // Section divider
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, x + 10.0f, y + 39.5f, w - 20.0f, hair, COL_DIVIDER);

        // Inventory strip header + clickable slots
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.pedestal.lantern_inv_hint"),
                x + 10.0f, y + 43.0f, FONT_TINY, false, COL_TEXT_MUTED);

        List<InvSlotItem> invLanterns = collectInventoryLanterns();
        float stripY = y + 55.0f;
        if (invLanterns.isEmpty()) {
            SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, stripY, w - 20.0f, 23.0f, 6.0f, 0xFFF7F9FC, 0xFFEAEFF7);
            SmoothTextRenderer.drawCenteredString(graphics,
                    Component.translatable("gui.etherloom.pedestal.no_inv_lanterns"),
                    x + w * 0.5f, stripY + 7.2f, FONT_TINY, false, COL_TEXT_MUTED);
        } else {
            renderInventorySlotStrip(graphics, mouseX, mouseY, x + 10.0f, stripY, invLanterns, false);
        }
    }

    private void renderCoreCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 9.0f, COL_WHITE, COL_CARD_BORDER);

        boolean hasCore = !socketedCore.isEmpty();
        boolean hasLantern = !mountedLantern.isEmpty();
        boolean matches = hasMatchingCore();

        // Showcase slot
        float slotSize = 26.0f;
        float slotX = x + 10.0f;
        float slotY = y + 7.5f;
        int slotBg;
        int slotBorder;
        if (!hasCore) {
            slotBg = 0xFFF6F8FC;
            slotBorder = COL_DIVIDER;
        } else if (matches) {
            slotBg = COL_EMERALD_SOFT;
            slotBorder = COL_EMERALD_BORDER;
        } else if (hasLantern) {
            slotBg = COL_AMBER_SOFT;
            slotBorder = COL_AMBER_BORDER;
        } else {
            slotBg = COL_BLUE_SOFT;
            slotBorder = 0xFFC5DCFD;
        }
        SmoothVectorGui.drawRoundedCard(graphics, slotX, slotY, slotSize, slotSize, 6.5f, slotBg, slotBorder);

        if (hasCore) {
            drawScaledItem(graphics, socketedCore, slotX + 3.5f, slotY + 3.5f, 1.18f);
            if (isHover(mouseX, mouseY, slotX, slotY, slotSize, slotSize)) {
                List<Component> lines = new ArrayList<>();
                lines.add(socketedCore.getHoverName());
                if (matches) {
                    lines.add(Component.translatable("gui.etherloom.pedestal.core_match"));
                } else if (hasLantern) {
                    lines.add(Component.translatable("gui.etherloom.pedestal.core_mismatch"));
                } else {
                    lines.add(Component.translatable("gui.etherloom.pedestal.core_waiting"));
                }
                queueTooltip(lines);
            }
        } else {
            SmoothTextRenderer.drawCenteredString(graphics, "✦", slotX + slotSize * 0.5f, slotY + 7.5f, FONT_BODY, false, COL_TEXT_MUTED);
        }

        // Remove Core action button
        float textRightLimit = x + w - 10.0f;
        if (hasCore) {
            String removeLabel = Component.translatable("gui.etherloom.pedestal.btn.remove_core").getString();
            float removeW = Math.max(48.0f, SmoothTextRenderer.measureWidth(removeLabel, FONT_SMALL, false) + 14.0f);
            float removeX = x + w - 10.0f - removeW;
            float btnY = y + 10.5f;
            float btnH = 20.0f;
            renderActionPill(graphics, mouseX, mouseY, removeX, btnY, removeW, btnH,
                    removeLabel, null, PillStyle.DANGER_SOFT, () -> {
                        playUiClick(0.92f);
                        sendAction(PedestalGuiController.Action.REMOVE_CORE);
                    });
            textRightLimit = removeX - 8.0f;
        }

        // Core title + status subtitle
        float textX = slotX + slotSize + 9.0f;
        float maxTextW = Math.max(40.0f, textRightLimit - textX);
        String title = hasCore
                ? socketedCore.getHoverName().getString()
                : Component.translatable("gui.etherloom.pedestal.core_empty").getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(title, maxTextW, FONT_BODY, true),
                textX, y + 9.0f, FONT_BODY, true, hasCore ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY);

        String sub;
        int subCol;
        if (!hasCore) {
            sub = Component.translatable("gui.etherloom.pedestal.core_empty_sub").getString();
            subCol = COL_TEXT_MUTED;
        } else if (matches) {
            sub = Component.translatable("gui.etherloom.pedestal.core_match").getString();
            subCol = COL_EMERALD_TEXT;
        } else if (hasLantern) {
            sub = Component.translatable("gui.etherloom.pedestal.core_mismatch").getString();
            subCol = COL_AMBER_TEXT;
        } else {
            sub = Component.translatable("gui.etherloom.pedestal.core_waiting").getString();
            subCol = COL_BLUE_TEXT;
        }
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(sub, maxTextW, FONT_TINY, false),
                textX, y + 22.0f, FONT_TINY, false, subCol);

        // Section divider
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, x + 10.0f, y + 39.5f, w - 20.0f, hair, COL_DIVIDER);

        // Inventory strip header + clickable core slots
        SmoothTextRenderer.drawString(graphics,
                Component.translatable("gui.etherloom.pedestal.core_inv_hint"),
                x + 10.0f, y + 43.0f, FONT_TINY, false, COL_TEXT_MUTED);

        List<InvSlotItem> invCores = collectInventoryCores();
        float stripY = y + 55.0f;
        if (invCores.isEmpty()) {
            SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, stripY, w - 20.0f, 23.0f, 6.0f, 0xFFF7F9FC, 0xFFEAEFF7);
            SmoothTextRenderer.drawCenteredString(graphics,
                    Component.translatable("gui.etherloom.pedestal.no_inv_cores"),
                    x + w * 0.5f, stripY + 7.2f, FONT_TINY, false, COL_TEXT_MUTED);
        } else {
            renderInventorySlotStrip(graphics, mouseX, mouseY, x + 10.0f, stripY, invCores, true);
        }
    }

    private void renderRangePreviewCard(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 9.0f, COL_WHITE, COL_CARD_BORDER);

        // Animated iOS switch on the right
        float target = showRange ? 1.0f : 0.0f;
        float lerp = 1.0f - (float) Math.exp(-15.0 * dt);
        rangeSwitchAnim = Mth.lerp(lerp, rangeSwitchAnim, target);
        if (Math.abs(rangeSwitchAnim - target) < 0.005f) {
            rangeSwitchAnim = target;
        }

        float swW = 29.0f;
        float swH = 15.5f;
        float swX = x + w - 10.0f - swW;
        float swY = y + (h - swH) * 0.5f;
        int trackCol = blendColor(COL_SWITCH_OFF, COL_BLUE, rangeSwitchAnim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, trackCol);
        float knobR = (swH - 3.6f) * 0.5f;
        float knobX = Mth.lerp(rangeSwitchAnim, swX + 1.8f + knobR, swX + swW - 1.8f - knobR);
        float knobY = swY + swH * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobX, knobY + 0.4f, knobR + 0.5f, 0x22000000);
        SmoothVectorGui.fillCircle(graphics, knobX, knobY, knobR, COL_WHITE);
        regions.add(new InteractiveRegion(swX - 2.0f, swY - 2.0f, swW + 4.0f, swH + 4.0f, () -> {
            playUiClick(showRange ? 0.92f : 1.12f);
            sendAction(PedestalGuiController.Action.TOGGLE_SHOW_RANGE);
        }));

        // Info badge beside switch
        float infoX = swX - 18.0f;
        float infoY = y + (h - 11.0f) * 0.5f;
        boolean infoHover = isHover(mouseX, mouseY, infoX, infoY, 11.0f, 11.0f);
        SmoothVectorGui.drawInfoIcon(graphics, infoX + 5.5f, infoY + 5.5f, 5.2f,
                infoHover ? COL_BLUE : COL_INFO_BADGE, COL_WHITE);
        if (infoHover) {
            queueTooltip(List.of(Component.translatable("gui.etherloom.pedestal.tip.show_range")));
        }

        // Title
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.pedestal.row.show_range"),
                x + 11.0f, y + 6.5f, FONT_BODY, true, COL_TEXT_PRIMARY);

        // Live color-coded legend for every active effect range
        List<EffectRangeSpec> specs = LanternPedestalBlockEntity.collectEffectRanges(pedestalPos, mountedLantern);
        float legendMaxX = infoX - 8.0f;
        float lx = x + 11.0f;
        float ly = y + 21.5f;

        if (specs.isEmpty()) {
            String hint = Component.translatable("gui.etherloom.pedestal.range_empty_hint").getString();
            SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(hint, legendMaxX - lx, FONT_TINY, false),
                    lx, ly, FONT_TINY, false, COL_TEXT_MUTED);
        } else {
            float legendStartX = lx;
            for (int i = 0; i < specs.size(); i++) {
                EffectRangeSpec spec = specs.get(i);
                String name = Component.translatable(spec.labelKey()).getString();
                String radStr = formatRangeNumber(spec.radiusDisplay());
                String chip = Component.translatable("gui.etherloom.pedestal.range_chip", name, radStr).getString();
                float chipW = 7.5f + SmoothTextRenderer.measureWidth(chip, FONT_TINY, false);
                if (lx + chipW > legendMaxX && i > 0) {
                    SmoothTextRenderer.drawString(graphics, "…", lx, ly, FONT_TINY, false, COL_TEXT_MUTED);
                    break;
                }
                SmoothVectorGui.fillCircle(graphics, lx + 2.5f, ly + 4.0f, 2.3f, 0xFF000000 | spec.colorRgb());
                SmoothTextRenderer.drawString(graphics, chip, lx + 7.0f, ly, FONT_TINY, false, COL_TEXT_SECONDARY);
                lx += chipW + 6.5f;
            }
            if (isHover(mouseX, mouseY, legendStartX, y + 18.0f, legendMaxX - legendStartX, 16.0f)) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.etherloom.pedestal.row.show_range"));
                for (EffectRangeSpec spec : specs) {
                    String name = Component.translatable(spec.labelKey()).getString();
                    String radStr = formatRangeNumber(spec.radiusDisplay());
                    lines.add(Component.translatable(
                            spec.spherical() ? "gui.etherloom.pedestal.range_detail_sphere" : "gui.etherloom.pedestal.range_detail_box",
                            name, radStr
                    ));
                }
                queueTooltip(lines);
            }
        }
    }

    private static String formatRangeNumber(double value) {
        long rounded = Math.round(value);
        if (Math.abs(value - rounded) < 0.05) {
            return String.valueOf(rounded);
        }
        return String.format(java.util.Locale.ROOT, "%.1f", value);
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

    private void renderInventorySlotStrip(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float startX,
            float y,
            List<InvSlotItem> items,
            boolean isCoreStrip
    ) {
        float slotSize = 23.0f;
        float gap = 4.0f;
        boolean overflow = items.size() > MAX_VISIBLE_SLOTS;
        int visibleCount = overflow ? (MAX_VISIBLE_SLOTS - 1) : items.size();

        for (int i = 0; i < visibleCount; i++) {
            InvSlotItem entry = items.get(i);
            float sx = startX + i * (slotSize + gap);
            boolean hover = isHover(mouseX, mouseY, sx, y, slotSize, slotSize);

            boolean coreMatchesCurrent = isCoreStrip
                    && !mountedLantern.isEmpty()
                    && entry.stack.getItem() instanceof PedestalPowerCoreItem pc
                    && pc.matchesLantern(mountedLantern);

            int bg;
            int border;
            if (coreMatchesCurrent) {
                bg = hover ? 0xFFD1FAE5 : COL_EMERALD_SOFT;
                border = hover ? COL_EMERALD : COL_EMERALD_BORDER;
            } else {
                bg = hover ? COL_BLUE_SOFT : COL_SOFT_BTN;
                border = hover ? COL_BLUE : COL_DIVIDER;
            }

            SmoothVectorGui.drawRoundedCard(graphics, sx, y, slotSize, slotSize, 6.0f, bg, border);
            drawScaledItem(graphics, entry.stack, sx + 3.5f, y + 3.5f, 1.0f);

            if (coreMatchesCurrent) {
                SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.0f, y + 4.0f, 2.3f, COL_EMERALD);
            }

            if (entry.stack.getCount() > 1) {
                String cnt = String.valueOf(entry.stack.getCount());
                SmoothTextRenderer.drawRightAlignedString(graphics, cnt, sx + slotSize - 2.0f, y + slotSize - 8.2f,
                        6.0f, true, COL_TEXT_PRIMARY);
            }

            if (hover) {
                List<Component> tip = new ArrayList<>();
                tip.add(entry.stack.getHoverName());
                if (coreMatchesCurrent) {
                    tip.add(Component.translatable("gui.etherloom.pedestal.tip.core_matches_hint"));
                }
                tip.add(Component.translatable(isCoreStrip
                        ? "gui.etherloom.pedestal.tip.insert_core"
                        : "gui.etherloom.pedestal.tip.mount_lantern"));
                queueTooltip(tip);
            }

            final int invSlot = entry.invSlot;
            regions.add(new InteractiveRegion(sx, y, slotSize, slotSize, () -> {
                playUiClick(1.06f);
                sendAction(isCoreStrip
                        ? PedestalGuiController.Action.INSERT_CORE
                        : PedestalGuiController.Action.MOUNT_LANTERN, invSlot);
            }));
        }

        if (overflow) {
            float sx = startX + visibleCount * (slotSize + gap);
            int remaining = items.size() - visibleCount;
            SmoothVectorGui.drawRoundedCard(graphics, sx, y, slotSize, slotSize, 6.0f, 0xFFF4F6FA, COL_DIVIDER);
            SmoothTextRenderer.drawCenteredString(graphics, "+" + remaining, sx + slotSize * 0.5f, y + 7.2f,
                    FONT_TINY, true, COL_TEXT_MUTED);
        }
    }

    private enum PillStyle {
        PRIMARY_BLUE, DANGER_SOFT
    }

    private void renderActionPill(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float x,
            float y,
            float w,
            float h,
            String label,
            Component tooltip,
            PillStyle style,
            Runnable onClick
    ) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int bg;
        int border;
        int fg;
        if (style == PillStyle.PRIMARY_BLUE) {
            bg = hover ? COL_BLUE_HOVER : COL_BLUE;
            border = bg;
            fg = COL_WHITE;
        } else {
            bg = hover ? COL_DANGER_BG_HOVER : COL_SOFT_BTN;
            border = hover ? COL_DANGER_BORDER_HOVER : COL_DIVIDER;
            fg = hover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY;
        }

        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, 6.5f, bg, border);
        SmoothTextRenderer.drawCenteredString(graphics, label, x + w * 0.5f,
                y + (h - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                FONT_SMALL, style == PillStyle.PRIMARY_BLUE, fg);

        if (hover && tooltip != null) {
            queueTooltip(List.of(tooltip));
        }
        regions.add(new InteractiveRegion(x, y, w, h, onClick));
    }

    private void renderFeedbackToast(GuiGraphics graphics, long nowMs) {
        if (feedbackKey.isEmpty()) {
            return;
        }
        long age = nowMs - feedbackTimeMs;
        if (age > 2600L) {
            feedbackKey = "";
            return;
        }
        float alpha = age > 2000L ? 1.0f - (age - 2000L) / 600.0f : 1.0f;
        int a = Mth.clamp((int) (alpha * 242.0f), 0, 242);
        if (a <= 10) {
            return;
        }

        String msg = Component.translatable(feedbackKey).getString();
        float tw = SmoothTextRenderer.measureWidth(msg, FONT_SMALL, false) + 22.0f;
        float th = 19.0f;
        float tx = panelX + (PANEL_W - tw) * 0.5f;
        float ty = panelY + PANEL_H - th - 8.0f;

        SmoothVectorGui.drawSoftShadow(graphics, tx, ty, tw, th, th * 0.5f, 3.5f, 1.2f, 0x0F172A, a / 6);
        SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, th * 0.5f, (a << 24) | 0x1E293B);
        SmoothTextRenderer.drawCenteredString(graphics, msg, tx + tw * 0.5f, ty + 4.6f, FONT_SMALL, false, (a << 24) | 0xFFFFFF);
    }

    private void renderSmoothTooltip(GuiGraphics graphics, List<Component> rawLines, int mouseX, int mouseY) {
        List<String> wrapped = new ArrayList<>();
        float maxW = 0.0f;
        for (int i = 0; i < rawLines.size(); i++) {
            List<String> sub = SmoothTextRenderer.wrapLines(rawLines.get(i).getString(), 180.0f, FONT_SMALL, i == 0);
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

    private static void drawScaledItem(GuiGraphics graphics, ItemStack stack, float x, float y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0f);
        if (scale != 1.0f) {
            graphics.pose().scale(scale, scale, 1.0f);
        }
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    private List<InvSlotItem> collectInventoryLanterns() {
        List<InvSlotItem> result = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return result;
        }
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && LanternPedestalBlockEntity.canMountLantern(stack)) {
                result.add(new InvSlotItem(i, stack));
            }
        }
        return result;
    }

    private List<InvSlotItem> collectInventoryCores() {
        List<InvSlotItem> result = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return result;
        }
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof PedestalPowerCoreItem) {
                result.add(new InvSlotItem(i, stack));
            }
        }
        return result;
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

    private void queueTooltip(List<Component> lines) {
        deferredTooltips.add(new TooltipRequest(lines));
    }

    private static boolean isHover(int mouseX, int mouseY, float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private record InvSlotItem(int invSlot, ItemStack stack) {
    }

    private record InteractiveRegion(float x, float y, float w, float h, Runnable action) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
