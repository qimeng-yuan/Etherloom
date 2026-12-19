package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity.EffectRangeSpec;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.domain.PedestalGuiController;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.item.PedestalPowerCoreItem;
import com.etherloom.modules.lantern.network.LanternNetwork;
import com.etherloom.modules.lantern.network.PedestalControlPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Standalone, 60 FPS Frosted Acrylic Glass (Style 3) + 2-Column Modular Bento Dashboard (Style 4)
 * Light-Domain Pedestal management screen with Day / Night / Auto-Rotating themes.
 */
public class LanternPedestalScreen extends ThrottledScreen {

    private static final float PANEL_W = 412.0f;
    private static final float HEADER_H = 30.0f;
    private static final float ISLAND_GAP = 6.0f;
    private static final float BODY_H = 198.0f;
    private static final float TOTAL_H = HEADER_H + ISLAND_GAP + BODY_H;

    private static final float FONT_HEADING = 9.6f;
    private static final float FONT_BODY = 8.3f;
    private static final float FONT_SMALL = 7.2f;
    private static final float FONT_TINY = 6.4f;

    private final BlockPos pedestalPos;
    private ItemStack mountedLantern;
    private ItemStack socketedCore;
    private boolean redstonePaused;
    private boolean showRange;

    private float openAnim = 0.0f;
    private float rangeSwitchAnim;
    private float displayedGaugeRatio = 0.0f;
    private float coreMatchAnim = 0.0f;
    private boolean closing = false;
    private long lastPollMs = 0L;
    private final Map<String, Float> slotHoverAnims = new HashMap<>();
    private float frameDt = 0.016f;

    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private float panelX;
    private float panelY;
    private float bodyY;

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
        this.coreMatchAnim = hasMatchingCore() ? 1.0f : 0.0f;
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
        this.panelY = (this.height - TOTAL_H) * 0.5f;
        this.bodyY = this.panelY + HEADER_H + ISLAND_GAP;
        if (this.pedestalIcon.isEmpty()) {
            this.pedestalIcon = new ItemStack(LanternItems.LANTERN_PEDESTAL.get());
        }
    }

    private void sendAction(PedestalGuiController.Action action, int arg1) {
        LanternNetwork.sendToServer(new PedestalControlPayload(this.pedestalPos, action.id(), arg1));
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void renderThrottled(GuiGraphics graphics, int mouseX, int mouseY, float dt) {
        this.frameDt = dt;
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

        long nowMs = System.currentTimeMillis();
        if (!closing && nowMs - lastPollMs > 700L) {
            lastPollMs = nowMs;
            sendAction(PedestalGuiController.Action.SYNC_POLL);
        }

        float targetGauge = 0.0f;
        if (!mountedLantern.isEmpty() && mountedLantern.getItem() instanceof DomainLanternItem) {
            targetGauge = hasMatchingCore() ? 1.0f : DomainLanternItem.getFuelData(mountedLantern).fuelRatio();
        }
        displayedGaugeRatio = UiMotion.expLerp(displayedGaugeRatio, targetGauge, 12.0f, dt);
        coreMatchAnim = UiMotion.expLerp(coreMatchAnim, hasMatchingCore() ? 1.0f : 0.0f, 12.0f, dt);

        float eased = UiMotion.easeOutCubic(openAnim);
        float headerEase = closing ? eased : UiMotion.stagger(openAnim, 0, 0.0f, 0.82f);
        float bodyEase = closing ? eased : UiMotion.stagger(openAnim, 1, 0.12f, 0.88f);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(eased));

        regions.clear();
        deferredTooltips.clear();

        // 1. Floating Header Island (top-down staggered arrival)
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
        renderFloatingHeader(graphics, mouseX, mouseY);
        graphics.pose().popPose();

        // 2. Main Frosted Bento Body Island (bottom-up staggered arrival)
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

        // Style-4 2-Column Bento Body with staggered 3-card cascade
        float pad = 10.0f;
        float colGap = 8.0f;
        float innerX = panelX + pad;
        float innerY = bodyY + pad;
        float innerW = PANEL_W - pad * 2.0f; // 392
        float innerH = BODY_H - pad * 2.0f;  // 178

        float leftW = 162.0f;
        float rightX = innerX + leftW + colGap;
        float rightW = innerW - leftW - colGap; // 222

        float c0Off = closing ? 0.0f : (1.0f - UiMotion.stagger(openAnim, 0, 0.08f, 0.78f)) * 7.0f;
        float c1Off = closing ? 0.0f : (1.0f - UiMotion.stagger(openAnim, 1, 0.08f, 0.78f)) * 7.0f;
        float c2Off = closing ? 0.0f : (1.0f - UiMotion.stagger(openAnim, 2, 0.08f, 0.78f)) * 7.0f;

        renderLanternHeroCard(graphics, mouseX, mouseY, innerX, innerY + c0Off, leftW, innerH);

        float coreH = 98.0f;
        float rangeH = innerH - coreH - 8.0f; // 72
        renderCoreCard(graphics, mouseX, mouseY, rightX, innerY + c1Off, rightW, coreH);
        renderRangePreviewCard(graphics, mouseX, mouseY, dt, rightX, innerY + coreH + 8.0f + c2Off, rightW, rangeH);

        renderFeedbackToast(graphics, nowMs);

        graphics.pose().popPose();

        if (!deferredTooltips.isEmpty() && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, deferredTooltips.get(deferredTooltips.size() - 1).lines(), mouseX, mouseY, this.width, this.height, dt);
        } else {
            SmoothVectorGui.decayTooltipAnim(dt);
        }
    }

    // ==================== STYLE-3 FLOATING TOP HEADER BAR ====================

    private void renderFloatingHeader(GuiGraphics graphics, int mouseX, int mouseY) {
        drawScaledItem(graphics, pedestalIcon, panelX + 9.0f, panelY + 7.2f, 0.94f);

        String titleText = Component.translatable("gui.etherloom.pedestal.title").getString();
        float titleX = panelX + 28.0f;
        SmoothTextRenderer.drawString(graphics, titleText, titleX, panelY + 9.1f, FONT_HEADING, true, EtherloomTheme.textPrimary());

        // Coordinate pill
        float titleW = SmoothTextRenderer.measureWidth(titleText, FONT_HEADING, true);
        String coordText = pedestalPos.getX() + " · " + pedestalPos.getY() + " · " + pedestalPos.getZ();
        float coordW = SmoothTextRenderer.measureWidth(coordText, FONT_TINY, false) + 12.0f;
        float coordX = titleX + titleW + 7.0f;
        float coordY = panelY + 8.0f;
        SmoothVectorGui.drawRoundedCard(graphics, coordX, coordY, coordW, 14.0f, 7.0f,
                EtherloomTheme.softBtnFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawCenteredString(graphics, coordText, coordX + coordW * 0.5f, coordY + 3.0f,
                FONT_TINY, false, EtherloomTheme.textMuted());

        // Right controls: Close + Day/Night/Auto Theme Button + Status Pill
        float closeD = 16.0f;
        float closeX = panelX + PANEL_W - 9.0f - closeD;
        float closeY = panelY + (HEADER_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill());
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary());
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose));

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
        }));

        // Status pill
        String statusKey;
        int pillBg;
        int pillBorder;
        int pillFg;
        int dotCol;
        if (redstonePaused) {
            statusKey = "gui.etherloom.pedestal.status.redstone";
            pillBg = EtherloomTheme.amberSoftFill();
            pillBorder = EtherloomTheme.amberSoftBorder();
            pillFg = EtherloomTheme.amberText();
            dotCol = 0xFFF59E0B;
        } else if (mountedLantern.isEmpty()) {
            statusKey = "gui.etherloom.pedestal.status.empty";
            pillBg = EtherloomTheme.softBtnFill();
            pillBorder = EtherloomTheme.cardBorder();
            pillFg = EtherloomTheme.textMuted();
            dotCol = EtherloomTheme.textMuted();
        } else if (hasMatchingCore() && isRunning()) {
            statusKey = "gui.etherloom.pedestal.status.permanent";
            pillBg = EtherloomTheme.emeraldSoftFill();
            pillBorder = EtherloomTheme.emeraldSoftBorder();
            pillFg = EtherloomTheme.emeraldText();
            dotCol = EtherloomTheme.emeraldFill();
        } else if (isRunning()) {
            statusKey = "gui.etherloom.pedestal.status.running";
            pillBg = EtherloomTheme.accentSoftFill();
            pillBorder = EtherloomTheme.accentSoftBorder();
            pillFg = EtherloomTheme.accentText();
            dotCol = EtherloomTheme.accentPrimary();
        } else {
            statusKey = "gui.etherloom.pedestal.status.paused";
            pillBg = EtherloomTheme.softBtnFill();
            pillBorder = EtherloomTheme.cardBorder();
            pillFg = EtherloomTheme.textSecondary();
            dotCol = EtherloomTheme.textMuted();
        }

        String statusStr = Component.translatable(statusKey).getString();
        float statusW = SmoothTextRenderer.measureWidth(statusStr, FONT_TINY, true) + 18.0f;
        float statusX = themeX - 6.0f - statusW;
        float statusY = panelY + 7.5f;
        SmoothVectorGui.drawRoundedCard(graphics, statusX, statusY, statusW, 15.0f, 7.5f, pillBg, pillBorder);
        SmoothVectorGui.fillCircle(graphics, statusX + 6.5f, statusY + 7.5f, 2.2f, dotCol);
        SmoothTextRenderer.drawString(graphics, statusStr, statusX + 11.5f, statusY + 3.6f, FONT_TINY, true, pillFg);
    }

    // ==================== LEFT COLUMN: MOUNTED LANTERN HERO BENTO CARD ====================

    private void renderLanternHeroCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        boolean hasLantern = !mountedLantern.isEmpty();
        boolean permanent = hasMatchingCore();

        String boundId = (hasLantern && mountedLantern.getItem() instanceof DomainLanternItem dl)
                ? dl.getBoundFuelId()
                : "omni";
        int accentRgb = permanent ? 0x10B981 : EtherloomTheme.domainAccentRgb(boundId);
        int secondRgb = permanent ? 0x34D399 : EtherloomTheme.domainSecondaryRgb(boundId);

        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 11.0f,
                EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        // Radial Circular Arc Gauge
        float ringCx = x + w * 0.5f;
        float ringCy = y + 36.5f;
        float ringR = 25.0f;
        SmoothVectorGui.drawRadialArcGauge(
                graphics, ringCx, ringCy, ringR, 4.4f, hasLantern ? displayedGaugeRatio : 0.0f,
                EtherloomTheme.trackBg(), accentRgb, secondRgb
        );

        // Center halo + Mounted Lantern showcase
        SmoothVectorGui.fillCircle(graphics, ringCx, ringCy, 18.5f,
                hasLantern ? EtherloomTheme.bentoBadgeFill(accentRgb, true) : EtherloomTheme.softBtnFill());
        if (hasLantern) {
            drawScaledItem(graphics, mountedLantern, ringCx - 10.8f, ringCy - 10.8f, 1.35f);
            if (isHover(mouseX, mouseY, ringCx - ringR, ringCy - ringR, ringR * 2.0f, ringR * 2.0f)) {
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
            SmoothTextRenderer.drawCenteredString(graphics, "—", ringCx, ringCy - 4.2f,
                    FONT_HEADING, false, EtherloomTheme.textMuted());
        }

        // Title + Status subtitle
        float maxTextW = w - 16.0f;
        String title = hasLantern
                ? mountedLantern.getHoverName().getString()
                : Component.translatable("gui.etherloom.pedestal.lantern_empty").getString();
        SmoothTextRenderer.drawCenteredString(graphics, SmoothTextRenderer.trimToWidth(title, maxTextW, FONT_BODY, true),
                ringCx, y + 67.5f, FONT_BODY, true, hasLantern ? EtherloomTheme.textPrimary() : EtherloomTheme.textSecondary());

        String sub;
        int subCol;
        if (!hasLantern) {
            sub = Component.translatable("gui.etherloom.pedestal.lantern_empty_sub").getString();
            subCol = EtherloomTheme.textMuted();
        } else if (permanent) {
            sub = Component.translatable("gui.etherloom.pedestal.core_match").getString();
            subCol = EtherloomTheme.emeraldText();
        } else {
            LanternFuelComponent fd = DomainLanternItem.getFuelData(mountedLantern);
            if (fd.hasFuel()) {
                sub = Component.translatable("gui.etherloom.pedestal.fuel_remaining",
                        DomainLanternItem.formatTicks(fd.fuelTicks())).getString();
                subCol = EtherloomTheme.textSecondary();
            } else {
                sub = Component.translatable("gui.etherloom.pedestal.fuel_empty").getString();
                subCol = EtherloomTheme.amberText();
            }
        }
        SmoothTextRenderer.drawCenteredString(graphics, SmoothTextRenderer.trimToWidth(sub, maxTextW, FONT_TINY, false),
                ringCx, y + 80.0f, FONT_TINY, false, subCol);

        // Action pills row when mounted
        if (hasLantern) {
            float btnY = y + 95.0f;
            float btnH = 19.5f;
            float innerBtnW = w - 18.0f;
            float removeW = 46.0f;
            float cfgW = innerBtnW - removeW - 5.0f;
            float cfgX = x + 9.0f;
            float removeX = cfgX + cfgW + 5.0f;

            String cfgLabel = Component.translatable("gui.etherloom.pedestal.btn.open_lantern_gui").getString();
            renderActionPill(graphics, mouseX, mouseY, cfgX, btnY, cfgW, btnH,
                    SmoothTextRenderer.trimToWidth(cfgLabel, cfgW - 8.0f, FONT_SMALL, true),
                    Component.translatable("gui.etherloom.pedestal.tip.open_lantern_gui"),
                    PillStyle.PRIMARY_BLUE, () -> {
                        playUiClick(1.08f);
                        sendAction(PedestalGuiController.Action.OPEN_LANTERN_GUI);
                    });

            String removeLabel = Component.translatable("gui.etherloom.pedestal.btn.remove_lantern").getString();
            renderActionPill(graphics, mouseX, mouseY, removeX, btnY, removeW, btnH,
                    SmoothTextRenderer.trimToWidth(removeLabel, removeW - 6.0f, FONT_SMALL, false),
                    null, PillStyle.DANGER_SOFT, () -> {
                        playUiClick(0.92f);
                        sendAction(PedestalGuiController.Action.REMOVE_LANTERN);
                    });
        }

        // Hairline divider
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, x + 9.0f, y + 122.0f, w - 18.0f, hair, EtherloomTheme.divider());

        // Inventory lantern picker strip
        SmoothTextRenderer.drawString(graphics,
                SmoothTextRenderer.trimToWidth(
                        Component.translatable("gui.etherloom.pedestal.lantern_inv_hint").getString(),
                        w - 18.0f, FONT_TINY, false),
                x + 9.0f, y + 128.0f, FONT_TINY, false, EtherloomTheme.textMuted());

        List<InvSlotItem> invLanterns = collectInventoryLanterns();
        float stripY = y + 143.0f;
        if (invLanterns.isEmpty()) {
            SmoothVectorGui.drawRoundedCard(graphics, x + 9.0f, stripY, w - 18.0f, 24.0f, 7.0f,
                    EtherloomTheme.cardSubtleFill(), EtherloomTheme.divider());
            SmoothTextRenderer.drawCenteredString(graphics,
                    SmoothTextRenderer.trimToWidth(
                            Component.translatable("gui.etherloom.pedestal.no_inv_lanterns").getString(),
                            w - 26.0f, FONT_TINY, false),
                    x + w * 0.5f, stripY + 7.8f, FONT_TINY, false, EtherloomTheme.textMuted());
        } else {
            renderInventorySlotStrip(graphics, mouseX, mouseY, x + 9.0f, stripY, invLanterns, false, 5, 24.0f, 4.5f);
        }
    }

    // ==================== RIGHT COLUMN TOP: POWER CORE BENTO CARD ====================

    private void renderCoreCard(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        boolean hasCore = !socketedCore.isEmpty();
        boolean hasLantern = !mountedLantern.isEmpty();
        boolean matches = hasMatchingCore();

        int mismatchFill = (hasCore && hasLantern && !matches)
                ? EtherloomTheme.bentoTileFill(0xF59E0B, true, false, false)
                : EtherloomTheme.cardFill();
        int mismatchBorder = (hasCore && hasLantern && !matches)
                ? EtherloomTheme.amberSoftBorder()
                : EtherloomTheme.cardBorder();
        int cardFill = EtherloomTheme.blendArgb(mismatchFill,
                EtherloomTheme.bentoTileFill(0x10B981, true, false, false), coreMatchAnim);
        int cardBorder = EtherloomTheme.blendArgb(mismatchBorder,
                EtherloomTheme.emeraldSoftBorder(), coreMatchAnim);
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 11.0f, cardFill, cardBorder);

        // Showcase slot
        float slotSize = 27.0f;
        float slotX = x + 10.0f;
        float slotY = y + 9.0f;
        int slotBg;
        int slotBorder;
        if (!hasCore) {
            slotBg = EtherloomTheme.cardSubtleFill();
            slotBorder = EtherloomTheme.divider();
        } else if (matches) {
            slotBg = EtherloomTheme.emeraldSoftFill();
            slotBorder = EtherloomTheme.emeraldSoftBorder();
        } else if (hasLantern) {
            slotBg = EtherloomTheme.amberSoftFill();
            slotBorder = EtherloomTheme.amberSoftBorder();
        } else {
            slotBg = EtherloomTheme.accentSoftFill();
            slotBorder = EtherloomTheme.accentSoftBorder();
        }
        SmoothVectorGui.drawRoundedCard(graphics, slotX, slotY, slotSize, slotSize, 7.5f, slotBg, slotBorder);

        if (hasCore) {
            drawScaledItem(graphics, socketedCore, slotX + 4.0f, slotY + 4.0f, 1.18f);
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
            SmoothTextRenderer.drawCenteredString(graphics, "✦", slotX + slotSize * 0.5f, slotY + 8.0f,
                    FONT_BODY, false, EtherloomTheme.textMuted());
        }

        // Remove Core pill
        float textRightLimit = x + w - 10.0f;
        if (hasCore) {
            String removeLabel = Component.translatable("gui.etherloom.pedestal.btn.remove_core").getString();
            float removeW = Math.max(46.0f, SmoothTextRenderer.measureWidth(removeLabel, FONT_SMALL, false) + 14.0f);
            float removeX = x + w - 10.0f - removeW;
            float btnY = y + 12.5f;
            float btnH = 20.0f;
            renderActionPill(graphics, mouseX, mouseY, removeX, btnY, removeW, btnH,
                    removeLabel, null, PillStyle.DANGER_SOFT, () -> {
                        playUiClick(0.92f);
                        sendAction(PedestalGuiController.Action.REMOVE_CORE);
                    });
            textRightLimit = removeX - 8.0f;
        }

        // Core title + subtitle
        float textX = slotX + slotSize + 9.0f;
        float maxTextW = Math.max(40.0f, textRightLimit - textX);
        String title = hasCore
                ? socketedCore.getHoverName().getString()
                : Component.translatable("gui.etherloom.pedestal.core_empty").getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(title, maxTextW, FONT_BODY, true),
                textX, y + 10.5f, FONT_BODY, true, hasCore ? EtherloomTheme.textPrimary() : EtherloomTheme.textSecondary());

        String sub;
        int subCol;
        if (!hasCore) {
            sub = Component.translatable("gui.etherloom.pedestal.core_empty_sub").getString();
            subCol = EtherloomTheme.textMuted();
        } else if (matches) {
            sub = Component.translatable("gui.etherloom.pedestal.core_match").getString();
            subCol = EtherloomTheme.emeraldText();
        } else if (hasLantern) {
            sub = Component.translatable("gui.etherloom.pedestal.core_mismatch").getString();
            subCol = EtherloomTheme.amberText();
        } else {
            sub = Component.translatable("gui.etherloom.pedestal.core_waiting").getString();
            subCol = EtherloomTheme.accentText();
        }
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(sub, maxTextW, FONT_TINY, false),
                textX, y + 23.5f, FONT_TINY, false, subCol);

        // Divider
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, x + 10.0f, y + 43.0f, w - 20.0f, hair, EtherloomTheme.divider());

        // Core inventory strip
        SmoothTextRenderer.drawString(graphics,
                SmoothTextRenderer.trimToWidth(
                        Component.translatable("gui.etherloom.pedestal.core_inv_hint").getString(),
                        w - 20.0f, FONT_TINY, false),
                x + 10.0f, y + 48.0f, FONT_TINY, false, EtherloomTheme.textMuted());

        List<InvSlotItem> invCores = collectInventoryCores();
        float stripY = y + 63.0f;
        if (invCores.isEmpty()) {
            SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, stripY, w - 20.0f, 24.0f, 7.0f,
                    EtherloomTheme.cardSubtleFill(), EtherloomTheme.divider());
            SmoothTextRenderer.drawCenteredString(graphics,
                    Component.translatable("gui.etherloom.pedestal.no_inv_cores"),
                    x + w * 0.5f, stripY + 7.8f, FONT_TINY, false, EtherloomTheme.textMuted());
        } else {
            renderInventorySlotStrip(graphics, mouseX, mouseY, x + 10.0f, stripY, invCores, true, 7, 24.0f, 4.5f);
        }
    }

    // ==================== RIGHT COLUMN BOTTOM: RANGE PREVIEW BENTO CARD ====================

    private void renderRangePreviewCard(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w, float h) {
        // Smooth animated switch & smooth card tint
        float target = showRange ? 1.0f : 0.0f;
        rangeSwitchAnim = UiMotion.expLerp(rangeSwitchAnim, target, 15.0f, dt);

        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 11.0f,
                EtherloomTheme.bentoTileFillSmooth(0x3B82F6, rangeSwitchAnim, 0.0f, 0.0f),
                EtherloomTheme.bentoTileBorderSmooth(0x3B82F6, rangeSwitchAnim, 0.0f, 0.0f));

        float swW = 28.0f;
        float swH = 15.0f;
        float swX = x + w - 10.0f - swW;
        float swY = y + 8.0f;
        int trackCol = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), EtherloomTheme.accentPrimary(), rangeSwitchAnim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, trackCol);
        float knobR = (swH - 3.6f) * 0.5f;
        float knobX = Mth.lerp(rangeSwitchAnim, swX + 1.8f + knobR, swX + swW - 1.8f - knobR);
        float knobY = swY + swH * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobX, knobY + 0.4f, knobR + 0.5f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobX, knobY, knobR, EtherloomTheme.switchKnob());
        regions.add(new InteractiveRegion(swX - 2.0f, swY - 2.0f, swW + 4.0f, swH + 4.0f, () -> {
            playUiClick(showRange ? 0.92f : 1.12f);
            sendAction(PedestalGuiController.Action.TOGGLE_SHOW_RANGE);
        }));

        // Info badge
        float infoX = swX - 17.0f;
        float infoY = swY + (swH - 11.0f) * 0.5f;
        boolean infoHover = isHover(mouseX, mouseY, infoX, infoY, 11.0f, 11.0f);
        SmoothVectorGui.drawInfoIcon(graphics, infoX + 5.5f, infoY + 5.5f, 5.2f,
                infoHover ? EtherloomTheme.accentPrimary() : EtherloomTheme.infoBadgeBg(), 0xFFFFFFFF);
        if (infoHover) {
            queueTooltip(List.of(Component.translatable("gui.etherloom.pedestal.tip.show_range")));
        }

        // Title
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.pedestal.row.show_range"),
                x + 10.0f, y + 10.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

        // Divider
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, x + 10.0f, y + 29.0f, w - 20.0f, hair, EtherloomTheme.divider());

        // Wrapping color-coded Bento range chips (up to 2 neat rows)
        List<EffectRangeSpec> specs = LanternPedestalBlockEntity.collectEffectRanges(pedestalPos, mountedLantern);
        float areaX = x + 10.0f;
        float areaW = w - 20.0f;
        float lx = areaX;
        float ly = y + 35.5f;
        float chipH = 13.5f;

        if (specs.isEmpty()) {
            String hint = Component.translatable("gui.etherloom.pedestal.range_empty_hint").getString();
            SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(hint, areaW, FONT_TINY, false),
                    areaX, y + 44.0f, FONT_TINY, false, EtherloomTheme.textMuted());
        } else {
            int row = 0;
            for (int i = 0; i < specs.size(); i++) {
                EffectRangeSpec spec = specs.get(i);
                String name = Component.translatable(spec.labelKey()).getString();
                String radStr = formatRangeNumber(spec.radiusDisplay());
                String chip = Component.translatable("gui.etherloom.pedestal.range_chip", name, radStr).getString();
                float chipW = 15.0f + SmoothTextRenderer.measureWidth(chip, FONT_TINY, false);

                if (lx > areaX && lx + chipW > areaX + areaW) {
                    row++;
                    if (row >= 2) {
                        SmoothTextRenderer.drawString(graphics, "…", lx, ly + 2.5f, FONT_TINY, false, EtherloomTheme.textMuted());
                        break;
                    }
                    lx = areaX;
                    ly += chipH + 4.0f;
                }

                int rgb = spec.colorRgb();
                SmoothVectorGui.drawRoundedCard(graphics, lx, ly, Math.min(chipW, areaW), chipH, chipH * 0.5f,
                        EtherloomTheme.bentoBadgeFill(rgb, true),
                        EtherloomTheme.bentoTileBorder(rgb, true, false, false));
                SmoothVectorGui.fillCircle(graphics, lx + 6.0f, ly + chipH * 0.5f, 2.2f, 0xFF000000 | rgb);
                SmoothTextRenderer.drawString(graphics,
                        SmoothTextRenderer.trimToWidth(chip, areaW - 14.0f, FONT_TINY, false),
                        lx + 10.5f, ly + 2.6f, FONT_TINY, true, EtherloomTheme.bentoAccentText(rgb));
                lx += chipW + 4.5f;
            }

            if (isHover(mouseX, mouseY, areaX, y + 32.0f, areaW, h - 36.0f)) {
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
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private void renderInventorySlotStrip(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float startX,
            float y,
            List<InvSlotItem> items,
            boolean isCoreStrip,
            int maxVisibleSlots,
            float slotSize,
            float gap
    ) {
        boolean overflow = items.size() > maxVisibleSlots;
        int visibleCount = overflow ? (maxVisibleSlots - 1) : items.size();

        for (int i = 0; i < visibleCount; i++) {
            InvSlotItem entry = items.get(i);
            float sx = startX + i * (slotSize + gap);
            boolean hover = isHover(mouseX, mouseY, sx, y, slotSize, slotSize);
            float hovAmt = UiMotion.animateKey(slotHoverAnims, (isCoreStrip ? "c_" : "l_") + entry.invSlot,
                    hover ? 1.0f : 0.0f, 18.0f, frameDt);
            float drawY = y - hovAmt * 0.9f;

            boolean coreMatchesCurrent = isCoreStrip
                    && !mountedLantern.isEmpty()
                    && entry.stack.getItem() instanceof PedestalPowerCoreItem pc
                    && pc.matchesLantern(mountedLantern);

            int bg;
            int border;
            if (coreMatchesCurrent) {
                bg = EtherloomTheme.bentoTileFillSmooth(0x10B981, 1.0f, hovAmt, hovAmt);
                border = EtherloomTheme.blendArgb(EtherloomTheme.emeraldSoftBorder(), EtherloomTheme.emeraldFill(), hovAmt);
            } else {
                bg = EtherloomTheme.blendArgb(EtherloomTheme.softBtnFill(), EtherloomTheme.accentSoftFill(), hovAmt);
                border = EtherloomTheme.blendArgb(EtherloomTheme.cardBorder(), EtherloomTheme.accentPrimary(), hovAmt);
            }

            SmoothVectorGui.drawRoundedCard(graphics, sx, drawY, slotSize, slotSize, 6.5f, bg, border);
            drawScaledItem(graphics, entry.stack, sx + (slotSize - 16.0f) * 0.5f, drawY + (slotSize - 16.0f) * 0.5f, 1.0f);

            if (coreMatchesCurrent) {
                SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.0f, drawY + 4.0f, 2.3f, EtherloomTheme.emeraldFill());
            }

            if (entry.stack.getCount() > 1) {
                String cnt = String.valueOf(entry.stack.getCount());
                SmoothTextRenderer.drawRightAlignedString(graphics, cnt, sx + slotSize - 2.0f, drawY + slotSize - 8.2f,
                        6.0f, true, EtherloomTheme.textPrimary());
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
            SmoothVectorGui.drawRoundedCard(graphics, sx, y, slotSize, slotSize, 6.5f,
                    EtherloomTheme.cardSubtleFill(), EtherloomTheme.divider());
            SmoothTextRenderer.drawCenteredString(graphics, "+" + remaining, sx + slotSize * 0.5f, y + 7.6f,
                    FONT_TINY, true, EtherloomTheme.textMuted());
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
            bg = hover ? EtherloomTheme.accentPrimaryHover() : EtherloomTheme.accentPrimary();
            border = bg;
            fg = 0xFFFFFFFF;
        } else {
            bg = hover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill();
            border = hover ? EtherloomTheme.dangerSoftBorder() : EtherloomTheme.cardBorder();
            fg = hover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary();
        }

        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, h * 0.5f, bg, border);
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
        float alpha = UiMotion.toastAlpha(age, 2600L);
        int a = Mth.clamp((int) (alpha * 242.0f), 0, 242);
        if (a <= 10) {
            return;
        }

        String msg = Component.translatable(feedbackKey).getString();
        float tw = SmoothTextRenderer.measureWidth(msg, FONT_SMALL, false) + 22.0f;
        float th = 19.0f;
        float tx = panelX + (PANEL_W - tw) * 0.5f;
        float ty = bodyY + BODY_H - th - 8.0f + UiMotion.toastSlideY(age, 2600L);

        SmoothVectorGui.drawSoftShadow(graphics, tx, ty, tw, th, th * 0.5f, 3.5f, 1.2f,
                EtherloomTheme.shadowRgb(), a / 5);
        SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, th * 0.5f, EtherloomTheme.toastFill(a));
        SmoothTextRenderer.drawCenteredString(graphics, msg, tx + tw * 0.5f, ty + 4.6f,
                FONT_SMALL, false, EtherloomTheme.toastText(a));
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
        boolean inHeader = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= panelY && mouseY <= panelY + HEADER_H;
        boolean inBody = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= bodyY && mouseY <= bodyY + BODY_H;
        if (!inHeader && !inBody) {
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
