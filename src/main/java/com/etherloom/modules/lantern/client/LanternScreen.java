package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.network.LanternControlPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure standalone bright frosted-glass rounded Lantern Control Screen (extends {@link Screen},
 * never triggers JEI/REI overlays).
 * <p>
 * Features true pixel-crisp rounded panels/pills, smooth open/close scale+fade transitions,
 * sliding tab indicator, lerped fuel gauge, ambient particle toggle, full scrollable effect
 * descriptions, direct inventory fuel picker, and Omni-exclusive upgrade &amp; tuning panels.
 */
public class LanternScreen extends Screen {

    private static final int PANEL_W = 352;
    private static final int PANEL_H = 252;

    // Bright frosted daylight glass palette
    private static final int BG_MAIN = 0xF7F6F9FE;
    private static final int BG_CARD = 0xFFFFFFFF;
    private static final int BG_ELEVATED = 0xFFEAF2FF;
    private static final int BG_INSET = 0xFFEEF3FA;
    private static final int BORDER_BASE = 0xFFD4DFEE;
    private static final int BORDER_SOFT = 0xFFE2EAF5;

    private static final int TEXT_PRIMARY = 0xFF182235;
    private static final int TEXT_SECONDARY = 0xFF4F607D;
    private static final int TEXT_MUTED = 0xFF7D8DA8;

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_AMETHYST = 1;
    private static final int TAB_BLAZE = 2;
    private static final int TAB_SOUL = 3;

    private static final int[] COLOR_PRESETS = {
            0x8B5CF6, // Amethyst
            0x06B6D4, // Diamond Cyan
            0x10B981, // Emerald
            0xEAB308, // Gold
            0xF97316, // Blaze Orange
            0xEF4444, // Redstone Red
            0x3B82F6, // Lapis Blue
            0x475569  // Crisp Slate
    };

    private static final String[] ROMAN = {"I", "I", "II", "III", "IV", "V"};

    private List<ItemStack> equippedLanterns;
    private int selectedIndex;
    private int activeTab = TAB_OVERVIEW;
    private int selectedFuelInvSlot = -1;

    // Smooth animation state
    private float openAnim = 0.0f;
    private boolean closing = false;
    private float tabAnim = 1.0f;
    private float tabUnderlineX = 0.0f;
    private float tabUnderlineW = 76.0f;
    private float displayedFuelRatio = 0.0f;
    private long lastFrameNanos = 0L;
    private long lastPollMs = 0L;

    // Scroll & interactive state
    private double effectsScroll = 0.0;
    private double oreScroll = 0.0;
    private int draggingColorChannel = -1;

    private List<OreTrackingHelper.OreOption> oreOptions = List.of();
    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<TooltipRequest> deferredTooltips = new ArrayList<>();

    private int panelX;
    private int panelY;

    public LanternScreen(int selectedIndex, List<ItemStack> equippedLanterns) {
        super(Component.translatable("gui.etherloom.lantern.title"));
        this.equippedLanterns = new ArrayList<>(equippedLanterns);
        this.selectedIndex = this.equippedLanterns.isEmpty()
                ? 0
                : Mth.clamp(selectedIndex, 0, this.equippedLanterns.size() - 1);
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - PANEL_W) / 2;
        this.panelY = (this.height - PANEL_H) / 2;
        this.lastFrameNanos = System.nanoTime();
        this.oreOptions = OreTrackingHelper.collectAvailableOreOptions();
        this.tabUnderlineX = panelX + 14;
        this.tabUnderlineW = 76;
    }

    public void applyServerSync(int newIndex, List<ItemStack> updatedLanterns, String newFeedbackKey) {
        this.equippedLanterns = new ArrayList<>(updatedLanterns);
        if (this.equippedLanterns.isEmpty()) {
            this.onClose();
            return;
        }
        this.selectedIndex = Mth.clamp(newIndex, 0, this.equippedLanterns.size() - 1);
        if (!isSelectedLanternOmni()) {
            this.activeTab = TAB_OVERVIEW;
        }
        if (newFeedbackKey != null && !newFeedbackKey.isEmpty()) {
            this.feedbackKey = newFeedbackKey;
            this.feedbackTimeMs = System.currentTimeMillis();
        }
    }

    private ItemStack currentLantern() {
        if (equippedLanterns.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return equippedLanterns.get(Mth.clamp(selectedIndex, 0, equippedLanterns.size() - 1));
    }

    private boolean isSelectedLanternOmni() {
        return currentLantern().getItem() instanceof DomainLanternItem item && item.isOmniLantern();
    }

    private void sendControl(LanternGuiController.Action action, int arg1, String textArg) {
        PacketDistributor.sendToServer(new LanternControlPayload(this.selectedIndex, action.id(), arg1, textArg));
    }

    private void sendControl(LanternGuiController.Action action) {
        sendControl(action, 0, "");
    }

    private void switchTab(int targetTab) {
        if (targetTab != TAB_OVERVIEW && !isSelectedLanternOmni()) {
            return;
        }
        if (this.activeTab != targetTab) {
            this.activeTab = targetTab;
            this.tabAnim = 0.0f;
            this.effectsScroll = 0.0;
            this.oreScroll = 0.0;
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
        lastFrameNanos = now;

        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 7.5f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 5.4f);
        }
        tabAnim = Math.min(1.0f, tabAnim + dt * 6.8f);

        long nowMs = System.currentTimeMillis();
        if (!closing && nowMs - lastPollMs > 700L) {
            lastPollMs = nowMs;
            sendControl(LanternGuiController.Action.SYNC_POLL);
        }

        ItemStack lantern = currentLantern();
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lantern);
        LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lantern);
        Optional<LanternFuelType> fuelOpt = (lantern.getItem() instanceof DomainLanternItem item)
                ? item.getBoundFuelType()
                : Optional.empty();

        float targetRatio = fuelData.fuelRatio();
        float lerpSpeed = 1.0f - (float) Math.exp(-12.0 * dt);
        displayedFuelRatio = Mth.lerp(lerpSpeed, displayedFuelRatio, targetRatio);
        if (Math.abs(displayedFuelRatio - targetRatio) < 0.001f) {
            displayedFuelRatio = targetRatio;
        }

        int accentRgb = resolveDaylightAccent(fuelOpt);
        int accentOpaque = 0xFF000000 | accentRgb;

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);

        // Airy soft veil behind the bright rounded card
        int scrimAlpha = (int) (eased * 102.0f);
        graphics.fill(0, 0, this.width, this.height, (scrimAlpha << 24) | 0x0F172A);

        regions.clear();
        deferredTooltips.clear();

        // Smooth scale + vertical glide transition
        float scale = Mth.lerp(eased, 0.93f, 1.0f);
        float liftY = (1.0f - eased) * 10.0f;
        float cx = panelX + PANEL_W / 2.0f;
        float cy = panelY + PANEL_H / 2.0f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        // Soft multi-layer rounded drop shadow
        fillRoundedRect(graphics, panelX - 4, panelY - 2, PANEL_W + 8, PANEL_H + 8, 10, 0x1E0F172A);
        fillRoundedRect(graphics, panelX - 2, panelY - 1, PANEL_W + 4, PANEL_H + 5, 9, 0x260F172A);

        // Main rounded frosted ivory panel with subtle accent border tint
        int outerBorder = blendColor(BORDER_BASE, accentOpaque, fuelData.isActive() ? 0.38f : 0.14f);
        drawRoundedCard(graphics, panelX, panelY, PANEL_W, PANEL_H, 8, BG_MAIN, outerBorder);

        // Tucked top rounded accent highlight strip expanding from center
        int stripMaxW = PANEL_W - 24;
        int stripHalf = Math.round((stripMaxW / 2.0f) * eased);
        if (stripHalf > 2) {
            fillRoundedRect(graphics, (int) cx - stripHalf, panelY + 2, stripHalf * 2, 2, 1, accentOpaque);
        }

        renderHeader(graphics, mouseX, mouseY, lantern, fuelData, accentRgb, accentOpaque);
        renderTabBar(graphics, mouseX, mouseY, dt, upgrades, accentOpaque);

        float tabEased = 1.0f - (float) Math.pow(1.0f - tabAnim, 3.0);
        int tabSlide = Math.round((1.0f - tabEased) * 5.0f);
        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, tabSlide, 0.0f);
        switch (activeTab) {
            case TAB_AMETHYST -> renderAmethystTab(graphics, mouseX, mouseY, upgrades);
            case TAB_BLAZE -> renderBlazeTab(graphics, mouseX, mouseY, upgrades);
            case TAB_SOUL -> renderSoulTab(graphics, mouseX, mouseY, upgrades);
            default -> renderOverviewTab(graphics, mouseX, mouseY, lantern, fuelData, upgrades, fuelOpt, accentRgb, accentOpaque);
        }
        graphics.pose().popPose();

        renderFeedbackToast(graphics);

        graphics.pose().popPose();

        if (!closing && openAnim > 0.7f) {
            for (TooltipRequest req : deferredTooltips) {
                if (req.itemStack != null) {
                    graphics.renderTooltip(this.font, req.itemStack, mouseX, mouseY);
                } else if (req.lines != null && !req.lines.isEmpty()) {
                    graphics.renderComponentTooltip(this.font, req.lines, mouseX, mouseY);
                }
                break;
            }
        }
    }

    private int resolveDaylightAccent(Optional<LanternFuelType> fuelOpt) {
        return switch (activeTab) {
            case TAB_AMETHYST -> 0x7C3AED;
            case TAB_BLAZE -> 0xEA580C;
            case TAB_SOUL -> 0x0D9488;
            default -> fuelOpt.map(LanternScreen::daylightColorForFuel).orElse(0x3B82F6);
        };
    }

    private static int daylightColorForFuel(LanternFuelType fuel) {
        return switch (fuel.id()) {
            case "soul" -> 0x0D9488;
            case "amethyst" -> 0x7C3AED;
            case "blaze" -> 0xEA580C;
            case "night_vision" -> 0xBE123C;
            case "omni" -> 0xD97706;
            default -> fuel.colorRgb();
        };
    }

    private void renderHeader(
            GuiGraphics graphics, int mouseX, int mouseY,
            ItemStack lantern, LanternFuelComponent fuelData,
            int accentRgb, int accentOpaque
    ) {
        int x = panelX;
        int y = panelY;

        // Soft pastel halo behind icon badge when lit
        int iconX = x + 14;
        int iconY = y + 10;
        if (fuelData.isActive()) {
            float pulse = 0.5f + 0.5f * Mth.sin((System.currentTimeMillis() % 2400L) / 2400.0f * Mth.TWO_PI);
            int glowA = (int) (36 + pulse * 36);
            fillRoundedRect(graphics, iconX - 2, iconY - 2, 26, 26, 7, (glowA << 24) | accentRgb);
        }
        drawRoundedCard(graphics, iconX, iconY, 22, 22, 5, BG_CARD, blendColor(BORDER_BASE, accentOpaque, 0.45f));
        if (!lantern.isEmpty()) {
            graphics.renderItem(lantern, iconX + 3, iconY + 3);
        }

        // Title & Auto-Refuel subtitle
        Component nameComp = lantern.isEmpty() ? this.title : lantern.getHoverName();
        graphics.drawString(this.font, nameComp, x + 42, y + 11, TEXT_PRIMARY, false);

        Component autoComp = fuelData.autoRefuel()
                ? Component.translatable("gui.etherloom.lantern.auto_on")
                : Component.translatable("gui.etherloom.lantern.auto_off");
        graphics.drawString(this.font, autoComp, x + 42, y + 23, fuelData.autoRefuel() ? 0xFFB45309 : TEXT_MUTED, false);

        // Multi-lantern switcher chips (when >1 equipped)
        if (equippedLanterns.size() > 1) {
            int maxShow = Math.min(3, equippedLanterns.size());
            int startX = x + 216 - maxShow * 24;
            for (int i = 0; i < maxShow; i++) {
                int bx = startX + i * 24;
                int by = y + 11;
                ItemStack eq = equippedLanterns.get(i);
                boolean isCur = (i == selectedIndex);
                boolean hovered = isInside(mouseX, mouseY, bx, by, 20, 20);
                int fill = isCur ? BG_ELEVATED : (hovered ? 0xFFF0F5FC : BG_CARD);
                int border = isCur ? accentOpaque : (hovered ? 0xFF94A3B8 : BORDER_BASE);
                drawRoundedCard(graphics, bx, by, 20, 20, 5, fill, border);
                graphics.renderItem(eq, bx + 2, by + 2);
                if (DomainLanternItem.isActiveLantern(eq)) {
                    fillRoundedRect(graphics, bx + 14, by + 2, 4, 4, 2, 0xFF10B981);
                }
                final int targetIdx = i;
                addRegion(bx, by, 20, 20, () -> {
                    this.selectedIndex = targetIdx;
                    this.selectedFuelInvSlot = -1;
                    if (!isSelectedLanternOmni()) {
                        this.activeTab = TAB_OVERVIEW;
                    }
                    this.tabAnim = 0.0f;
                }, eq, null);
            }
        }

        // Ambient Particles Toggle Pill (available on ALL lanterns!)
        int ambX = x + 218;
        int ambY = y + 11;
        int ambW = 42;
        int ambH = 20;
        boolean ambOn = fuelData.ambientParticles();
        boolean ambHover = isInside(mouseX, mouseY, ambX, ambY, ambW, ambH);
        int ambFill = ambOn
                ? (ambHover ? 0xFFDBEAFE : 0xFFEFF6FF)
                : (ambHover ? 0xFFE2E8F0 : 0xFFF1F5F9);
        int ambBorder = ambOn ? 0xFF60A5FA : BORDER_BASE;
        int ambText = ambOn ? 0xFF1D4ED8 : TEXT_MUTED;
        drawRoundedPill(graphics, ambX, ambY, ambW, ambH, 5,
                Component.translatable(ambOn ? "gui.etherloom.lantern.btn.ambient_on" : "gui.etherloom.lantern.btn.ambient_off"),
                ambFill, ambBorder, ambText);
        addRegion(ambX, ambY, ambW, ambH,
                () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES),
                null, List.of(Component.translatable("gui.etherloom.lantern.tip.ambient")));

        // Power Toggle Pill
        int pwrX = x + 264;
        int pwrY = y + 11;
        int pwrW = 54;
        int pwrH = 20;
        boolean pwrHover = isInside(mouseX, mouseY, pwrX, pwrY, pwrW, pwrH);
        int pwrFill = fuelData.isActive()
                ? (pwrHover ? 0xFF059669 : 0xFF10B981)
                : (pwrHover ? 0xFFE2E8F0 : 0xFFF1F5F9);
        int pwrBorder = fuelData.isActive() ? 0xFF059669 : (pwrHover ? 0xFF94A3B8 : BORDER_BASE);
        int pwrText = fuelData.isActive() ? 0xFFFFFFFF : TEXT_SECONDARY;
        drawRoundedPill(graphics, pwrX, pwrY, pwrW, pwrH, 5,
                Component.translatable(fuelData.isActive() ? "gui.etherloom.lantern.btn.on" : "gui.etherloom.lantern.btn.off"),
                pwrFill, pwrBorder, pwrText);
        addRegion(pwrX, pwrY, pwrW, pwrH,
                () -> sendControl(LanternGuiController.Action.TOGGLE_POWER),
                null, List.of(Component.translatable("gui.etherloom.lantern.tip.toggle")));

        // Close Button (X)
        int clsX = x + PANEL_W - 30;
        int clsY = y + 11;
        boolean clsHover = isInside(mouseX, mouseY, clsX, clsY, 18, 20);
        drawRoundedPill(graphics, clsX, clsY, 18, 20, 5,
                Component.literal("✕"),
                clsHover ? 0xFFFEE2E2 : 0xFFF1F5F9,
                clsHover ? 0xFFEF4444 : BORDER_BASE,
                clsHover ? 0xFFDC2626 : TEXT_SECONDARY);
        addRegion(clsX, clsY, 18, 20, this::onClose, null, null);
    }

    private void renderTabBar(GuiGraphics graphics, int mouseX, int mouseY, float dt, LanternUpgradeComponent upgrades, int accentOpaque) {
        int x = panelX + 14;
        int y = panelY + 39;
        int fullW = PANEL_W - 28;

        graphics.fill(x, y + 19, x + fullW, y + 20, BORDER_SOFT);

        if (!isSelectedLanternOmni()) {
            Component label = Component.translatable("gui.etherloom.lantern.tab.overview");
            graphics.drawString(this.font, label, x + 2, y + 5, TEXT_PRIMARY, false);
            fillRoundedRect(graphics, x, y + 18, this.font.width(label) + 4, 2, 1, accentOpaque);
            return;
        }

        record TabSpec(int id, Component label, int rgb) {}
        List<TabSpec> tabs = List.of(
                new TabSpec(TAB_OVERVIEW, Component.translatable("gui.etherloom.lantern.tab.overview"), 0xD97706),
                new TabSpec(TAB_AMETHYST, Component.translatable("gui.etherloom.lantern.tab.amethyst", upgrades.amethystLevel()), 0x7C3AED),
                new TabSpec(TAB_BLAZE, Component.translatable("gui.etherloom.lantern.tab.blaze", upgrades.blazeLevel()), 0xEA580C),
                new TabSpec(TAB_SOUL, Component.translatable("gui.etherloom.lantern.tab.soul", upgrades.soulLevel()), 0x0D9488)
        );

        int cursorX = x;
        float targetUnderlineX = x;
        float targetUnderlineW = 72;

        for (TabSpec tab : tabs) {
            int tw = this.font.width(tab.label) + 16;
            boolean active = (activeTab == tab.id);
            boolean hover = isInside(mouseX, mouseY, cursorX, y, tw, 18);

            if (active || hover) {
                fillRoundedRect(graphics, cursorX, y, tw, 17, 4, active ? 0xFFEAF0FB : 0xFFF1F5FB);
            }
            int textColor = active ? (0xFF000000 | tab.rgb) : (hover ? TEXT_PRIMARY : TEXT_SECONDARY);
            graphics.drawString(this.font, tab.label, cursorX + 8, y + 5, textColor, false);

            if (active) {
                targetUnderlineX = cursorX;
                targetUnderlineW = tw;
            }
            final int id = tab.id;
            addRegion(cursorX, y, tw, 19, () -> switchTab(id), null, null);
            cursorX += tw + 4;
        }

        float speed = 1.0f - (float) Math.exp(-18.0 * dt);
        tabUnderlineX = Mth.lerp(speed, tabUnderlineX, targetUnderlineX);
        tabUnderlineW = Mth.lerp(speed, tabUnderlineW, targetUnderlineW);
        fillRoundedRect(graphics, Math.round(tabUnderlineX), y + 18, Math.round(tabUnderlineW), 2, 1, accentOpaque);
    }

    private void renderOverviewTab(
            GuiGraphics graphics, int mouseX, int mouseY,
            ItemStack lantern, LanternFuelComponent data, LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt, int accentRgb, int accentOpaque
    ) {
        int x = panelX + 14;
        int w = PANEL_W - 28;

        // 1. Fuel Gauge Card (y = 65..96)
        int gaugeY = panelY + 65;
        drawRoundedCard(graphics, x, gaugeY, w, 31, 6, BG_CARD, BORDER_BASE);

        Component fuelTitle = fuelOpt
                .map(f -> Component.translatable("gui.etherloom.lantern.fuel_label", f.displayName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        graphics.drawString(this.font, fuelTitle, x + 9, gaugeY + 5, TEXT_SECONDARY, false);

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(data.maxFuelTicks());
        String timeText = DomainLanternItem.formatTicks(data.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        graphics.drawString(this.font, timeText, x + w - 9 - this.font.width(timeText), gaugeY + 5, TEXT_PRIMARY, false);

        int barX = x + 9;
        int barY = gaugeY + 17;
        int barW = w - 18;
        int barH = 9;
        drawRoundedCard(graphics, barX, barY, barW, barH, 4, BG_INSET, BORDER_SOFT);
        int fillW = Math.round((barW - 2) * Mth.clamp(displayedFuelRatio, 0.0f, 1.0f));
        if (fillW > 2) {
            fillRoundedRect(graphics, barX + 1, barY + 1, fillW, barH - 2, 3, accentOpaque);
            // Soft top gloss sheen inside the rounded fuel bar
            fillRoundedRect(graphics, barX + 2, barY + 1, Math.max(1, fillW - 2), 2, 1, 0x44FFFFFF);
            if (data.isActive() && fillW > 16) {
                float sweep = (System.currentTimeMillis() % 2200L) / 2200.0f;
                int sx = barX + 1 + Math.round(sweep * (fillW - 14));
                fillRoundedRect(graphics, sx, barY + 1, 14, barH - 2, 2, 0x55FFFFFF);
            }
        }

        // 2. Full Unclipped Scrollable Effects Card (y = 101..171, height = 70px)
        int effY = panelY + 101;
        int effH = 70;
        drawRoundedCard(graphics, x, effY, w, effH, 6, BG_CARD, BORDER_BASE);
        renderFullEffectsList(graphics, x, effY, w, effH, data, upgrades, fuelOpt);

        // 3. Compatible Inventory Fuels Picker Strip (y = 176..207)
        int pickY = panelY + 176;
        drawRoundedCard(graphics, x, pickY, w, 31, 6, BG_CARD, BORDER_BASE);
        renderInventoryFuelPicker(graphics, mouseX, mouseY, x, pickY, w, lantern, fuelOpt, accentOpaque);

        // 4. Rounded Action Pills Row (y = 212..233)
        int btnY = panelY + 212;
        int btnH = 21;
        int gap = 5;
        int bw = (w - gap * 4) / 5;

        renderActionPill(graphics, mouseX, mouseY, x, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.add"),
                Component.translatable("gui.etherloom.lantern.tip.add"),
                0xFFEFF6FF, 0xFFDBEAFE, 0xFF93C5FD, 0xFF1D4ED8,
                () -> sendControl(LanternGuiController.Action.ADD_ONE, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap), btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.fill"),
                Component.translatable("gui.etherloom.lantern.tip.fill"),
                0xFFEFF6FF, 0xFFDBEAFE, 0xFF93C5FD, 0xFF1D4ED8,
                () -> sendControl(LanternGuiController.Action.FILL_MAX, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 2, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.extract"),
                Component.translatable("gui.etherloom.lantern.tip.extract"),
                0xFFF1F5F9, 0xFFE2E8F0, 0xFFCBD5E1, TEXT_PRIMARY,
                () -> sendControl(LanternGuiController.Action.EXTRACT_ONE));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 3, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.replace"),
                Component.translatable("gui.etherloom.lantern.tip.replace"),
                0xFFF5F3FF, 0xFFEDE9FE, 0xFFC4B5FD, 0xFF6D28D9,
                () -> sendControl(LanternGuiController.Action.REPLACE_FUEL, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 4, btnY, w - (bw + gap) * 4, btnH,
                Component.translatable("gui.etherloom.lantern.btn.clear"),
                Component.translatable("gui.etherloom.lantern.tip.clear"),
                0xFFFEF2F2, 0xFFFEE2E2, 0xFFFCA5A5, 0xFFDC2626,
                () -> sendControl(LanternGuiController.Action.CLEAR_FUEL));
    }

    private void renderFullEffectsList(
            GuiGraphics graphics, int cardX, int cardY, int cardW, int cardH,
            LanternFuelComponent data, LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        if (fuelOpt.isEmpty()) {
            return;
        }
        boolean isOmni = isSelectedLanternOmni();
        List<LanternFuelType> activeFuels = new ArrayList<>();
        if (isOmni) {
            for (String id : data.activeEffects()) {
                LanternFuelRegistry.findById(id).ifPresent(activeFuels::add);
            }
        } else {
            activeFuels.add(fuelOpt.get());
        }

        if (isOmni && (!data.hasFuel() || activeFuels.isEmpty())) {
            List<FormattedCharSequence> hintLines = this.font.split(
                    Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint"), cardW - 20);
            int ly = cardY + 18;
            for (FormattedCharSequence line : hintLines) {
                graphics.drawString(this.font, line, cardX + 10, ly, TEXT_MUTED, false);
                ly += 11;
            }
            return;
        }

        int contentW = cardW - 24;
        record EffectBlock(LanternFuelType fuel, String statsTag, List<FormattedCharSequence> descLines, int height) {}
        List<EffectBlock> blocks = new ArrayList<>();
        int totalHeight = 0;

        for (LanternFuelType f : activeFuels) {
            String stats = buildLiveStatsTag(f, isOmni, upgrades);
            List<FormattedCharSequence> wrapped = this.font.split(f.effectSummary(), contentW - 8);
            int bh = 12 + wrapped.size() * 10 + 5;
            blocks.add(new EffectBlock(f, stats, wrapped, bh));
            totalHeight += bh;
        }

        int viewportH = cardH - 8;
        int maxScroll = Math.max(0, totalHeight - viewportH);
        effectsScroll = Mth.clamp(effectsScroll, 0.0, maxScroll);

        graphics.enableScissor(cardX + 3, cardY + 4, cardX + cardW - 3, cardY + cardH - 4);
        int cursorY = cardY + 5 - (int) Math.round(effectsScroll);

        for (EffectBlock block : blocks) {
            int accent = 0xFF000000 | daylightColorForFuel(block.fuel());
            fillRoundedRect(graphics, cardX + 7, cursorY + 1, 3, block.height() - 6, 1, accent);
            graphics.drawString(this.font, block.fuel().displayName(), cardX + 14, cursorY, accent, false);
            if (!block.statsTag().isEmpty()) {
                int sw = this.font.width(block.statsTag());
                graphics.drawString(this.font, block.statsTag(), cardX + cardW - 12 - sw, cursorY, TEXT_SECONDARY, false);
            }
            int ly = cursorY + 11;
            for (FormattedCharSequence line : block.descLines()) {
                graphics.drawString(this.font, line, cardX + 14, ly, TEXT_PRIMARY, false);
                ly += 10;
            }
            cursorY += block.height();
        }
        graphics.disableScissor();

        if (maxScroll > 0) {
            int trackH = cardH - 12;
            int thumbH = Math.max(14, Math.round(trackH * ((float) viewportH / totalHeight)));
            int thumbY = cardY + 6 + Math.round((trackH - thumbH) * (float) (effectsScroll / maxScroll));
            fillRoundedRect(graphics, cardX + cardW - 6, cardY + 6, 3, trackH, 1, 0xFFE2E8F0);
            fillRoundedRect(graphics, cardX + cardW - 6, thumbY, 3, thumbH, 1, 0xFF94A3B8);
        }
    }

    private String buildLiveStatsTag(LanternFuelType fuel, boolean isOmni, LanternUpgradeComponent u) {
        return switch (fuel.id()) {
            case "amethyst" -> {
                int r = isOmni ? u.amethystRadius() : (int) Math.round(fuel.domainRadius());
                String oreStr = (isOmni && !u.trackedOres().isEmpty())
                        ? Component.translatable("gui.etherloom.lantern.stat.ores_filtered", u.trackedOres().size()).getString()
                        : Component.translatable("gui.etherloom.lantern.stat.ores_all").getString();
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + oreStr;
            }
            case "blaze" -> {
                int r = isOmni ? u.blazeRadius() : (int) Math.round(fuel.domainRadius());
                String dropStr = (isOmni && u.blazeDropString())
                        ? Component.translatable("gui.etherloom.lantern.stat.drop_on").getString()
                        : Component.translatable("gui.etherloom.lantern.stat.drop_off").getString();
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + dropStr;
            }
            case "soul" -> {
                int r = isOmni ? u.soulRadius() : (int) Math.round(fuel.domainRadius());
                int str = isOmni ? u.soulStrength() : 2;
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString()
                        + " · " + Component.translatable("gui.etherloom.lantern.stat.slow_tier", ROMAN[Mth.clamp(str, 1, 5)]).getString();
            }
            default -> "";
        };
    }

    private void renderInventoryFuelPicker(
            GuiGraphics graphics, int mouseX, int mouseY,
            int cardX, int cardY, int cardW,
            ItemStack lantern, Optional<LanternFuelType> fuelOpt, int accentOpaque
    ) {
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.inv_fuels"), cardX + 9, cardY + 11, TEXT_SECONDARY, false);

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || fuelOpt.isEmpty() || !(lantern.getItem() instanceof DomainLanternItem lanternItem)) {
            return;
        }

        LanternFuelType fuelType = fuelOpt.get();
        Inventory inv = mc.player.getInventory();
        record SlotEntry(int invSlot, ItemStack stack) {}
        List<SlotEntry> compatible = new ArrayList<>();

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (LanternGuiController.isStrictlyCompatibleFuel(st, lanternItem, fuelType)) {
                compatible.add(new SlotEntry(i, st));
            }
        }

        int listStartX = cardX + 78;
        if (compatible.isEmpty()) {
            selectedFuelInvSlot = -1;
            graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.no_inv_fuel"),
                    listStartX, cardY + 11, TEXT_MUTED, false);
            return;
        }

        boolean stillValid = compatible.stream().anyMatch(e -> e.invSlot() == selectedFuelInvSlot);
        if (!stillValid) {
            selectedFuelInvSlot = compatible.getFirst().invSlot();
        }

        int maxVisible = Math.min(compatible.size(), (cardW - 86) / 24);
        for (int i = 0; i < maxVisible; i++) {
            SlotEntry entry = compatible.get(i);
            int sx = listStartX + i * 24;
            int sy = cardY + 4;
            boolean selected = (entry.invSlot() == selectedFuelInvSlot);
            boolean hover = isInside(mouseX, mouseY, sx, sy, 22, 22);
            int fill = selected ? BG_ELEVATED : (hover ? 0xFFF1F5FB : BG_INSET);
            int border = selected ? accentOpaque : (hover ? 0xFF94A3B8 : BORDER_BASE);
            drawRoundedCard(graphics, sx, sy, 22, 22, 5, fill, border);
            graphics.renderItem(entry.stack(), sx + 3, sy + 3);
            graphics.renderItemDecorations(this.font, entry.stack(), sx + 3, sy + 3);

            final int slotIdx = entry.invSlot();
            addRegion(sx, sy, 22, 22, () -> this.selectedFuelInvSlot = slotIdx, entry.stack(), null);
        }
    }

    private void renderAmethystTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFF7C3AED;

        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_AMETHYST, u.amethystLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap",
                        LanternUpgradeComponent.maxAmethystRadius(u.amethystLevel())));

        int midY = panelY + 101;
        int leftW = 152;
        int rightX = x + leftW + 6;
        int rightW = w - leftW - 6;

        drawRoundedCard(graphics, x, midY, leftW, 53, 6, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxAmethystRadius(u.amethystLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 9, midY + 6, leftW - 18,
                Component.translatable("gui.etherloom.lantern.ctrl.amethyst_radius"),
                u.amethystRadius() + " / " + maxR,
                u.amethystRadius(), 4, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_AMETHYST_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.beam_note"),
                x + 9, midY + 39, TEXT_MUTED, false);

        drawRoundedCard(graphics, rightX, midY, rightW, 53, 6, BG_CARD, BORDER_BASE);
        boolean isAuto = u.customParticleColor() < 0;
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.particle_color"),
                rightX + 9, midY + 6, TEXT_SECONDARY, false);

        int autoW = 48;
        int autoX = rightX + rightW - 9 - autoW;
        renderActionPill(graphics, mouseX, mouseY, autoX, midY + 4, autoW, 13,
                Component.translatable(isAuto ? "gui.etherloom.lantern.color.auto" : "gui.etherloom.lantern.color.custom"),
                Component.translatable("gui.etherloom.lantern.tip.color_mode"),
                isAuto ? 0xFFEFF6FF : 0xFFF5F3FF,
                isAuto ? 0xFFDBEAFE : 0xFFEDE9FE,
                isAuto ? 0xFF93C5FD : 0xFFC4B5FD,
                isAuto ? 0xFF1D4ED8 : 0xFF6D28D9,
                () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR,
                        isAuto ? 0x8B5CF6 : LanternUpgradeComponent.AUTO_PARTICLE_COLOR, ""));

        int swX = rightX + 9;
        int swY = midY + 21;
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int rgb = COLOR_PRESETS[i];
            int bx = swX + i * 17;
            boolean sel = !isAuto && (u.customParticleColor() == rgb);
            boolean hov = isInside(mouseX, mouseY, bx, swY, 13, 10);
            drawRoundedCard(graphics, bx, swY, 13, 10, 3, 0xFF000000 | rgb, sel ? TEXT_PRIMARY : (hov ? 0xFF64748B : BORDER_BASE));
            addRegion(bx, swY, 13, 10,
                    () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, rgb, ""),
                    null, null);
        }

        int curRgb = isAuto ? 0x8B5CF6 : u.customParticleColor();
        int r = (curRgb >> 16) & 0xFF;
        int g = (curRgb >> 8) & 0xFF;
        int b = curRgb & 0xFF;
        int sliderW = (rightW - 44) / 3;
        renderColorMiniBar(graphics, rightX + 9, midY + 37, sliderW, "R", r, 0xFFEF4444, 0, curRgb);
        renderColorMiniBar(graphics, rightX + 13 + sliderW, midY + 37, sliderW, "G", g, 0xFF10B981, 1, curRgb);
        renderColorMiniBar(graphics, rightX + 17 + sliderW * 2, midY + 37, sliderW, "B", b, 0xFF3B82F6, 2, curRgb);

        drawRoundedCard(graphics, rightX + rightW - 23, midY + 35, 14, 13, 3, 0xFF000000 | curRgb, BORDER_BASE);

        int oreY = panelY + 159;
        int oreH = 74;
        drawRoundedCard(graphics, x, oreY, w, oreH, 6, BG_CARD, BORDER_BASE);
        renderOreTrackerGrid(graphics, mouseX, mouseY, x, oreY, w, oreH, u, accent);
    }

    private void renderColorMiniBar(GuiGraphics graphics, int x, int y, int w, String label, int val, int color, int channel, int curRgb) {
        graphics.drawString(this.font, label, x, y + 1, TEXT_MUTED, false);
        int bx = x + 9;
        int bw = Math.max(16, w - 10);
        drawRoundedCard(graphics, bx, y + 2, bw, 7, 3, BG_INSET, BORDER_SOFT);
        int fw = Math.round((bw - 2) * (val / 255.0f));
        if (fw > 1) {
            fillRoundedRect(graphics, bx + 1, y + 3, fw, 5, 2, color);
        }
        addRegion(bx, y, bw, 11, () -> {
            this.draggingColorChannel = channel;
            applyColorBarClick(bx, bw, channel, curRgb);
        }, null, null);
    }

    private void applyColorBarClick(int barX, int barW, int channel, int baseRgb) {
        Minecraft mc = Minecraft.getInstance();
        double mx = mc.mouseHandler.xpos() * this.width / mc.getWindow().getScreenWidth();
        float frac = Mth.clamp((float) (mx - barX) / Math.max(1, barW), 0.0f, 1.0f);
        int byteVal = Math.round(frac * 255.0f);
        int r = (baseRgb >> 16) & 0xFF;
        int g = (baseRgb >> 8) & 0xFF;
        int b = baseRgb & 0xFF;
        if (channel == 0) r = byteVal;
        else if (channel == 1) g = byteVal;
        else b = byteVal;
        sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, (r << 16) | (g << 8) | b, "");
    }

    private void renderOreTrackerGrid(
            GuiGraphics graphics, int mouseX, int mouseY,
            int x, int y, int w, int h,
            LanternUpgradeComponent u, int accent
    ) {
        boolean trackingAll = u.trackedOres().isEmpty();
        Component header = trackingAll
                ? Component.translatable("gui.etherloom.lantern.ores.header_all", oreOptions.size())
                : Component.translatable("gui.etherloom.lantern.ores.header_selected", u.trackedOres().size());
        graphics.drawString(this.font, header, x + 9, y + 5, TEXT_SECONDARY, false);

        renderActionPill(graphics, mouseX, mouseY, x + w - 59, y + 3, 50, 13,
                Component.translatable("gui.etherloom.lantern.ores.all_btn"),
                Component.translatable("gui.etherloom.lantern.tip.ores_all"),
                trackingAll ? 0xFFF5F3FF : 0xFFF1F5F9,
                0xFFEDE9FE,
                trackingAll ? 0xFFC4B5FD : BORDER_BASE,
                trackingAll ? 0xFF6D28D9 : TEXT_SECONDARY,
                () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, "ALL"));

        int cols = 3;
        int chipW = (w - 24 - (cols - 1) * 4) / cols;
        int chipH = 18;
        int rowStep = 21;
        int rows = (oreOptions.size() + cols - 1) / cols;
        int totalH = rows * rowStep;
        int viewY = y + 20;
        int viewH = h - 24;
        int maxScroll = Math.max(0, totalH - viewH);
        oreScroll = Mth.clamp(oreScroll, 0.0, maxScroll);

        graphics.enableScissor(x + 4, viewY, x + w - 4, viewY + viewH);
        for (int i = 0; i < oreOptions.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            int cx = x + 8 + col * (chipW + 4);
            int cy = viewY + row * rowStep - (int) Math.round(oreScroll);
            if (cy + chipH < viewY || cy > viewY + viewH) {
                continue;
            }
            OreTrackingHelper.OreOption opt = oreOptions.get(i);
            boolean selected = u.trackedOres().contains(opt.key());
            boolean hover = isInside(mouseX, mouseY, cx, cy, chipW, chipH) && mouseY >= viewY && mouseY <= viewY + viewH;
            int fill = selected ? 0xFFEDE9FE : (hover ? 0xFFF1F5FB : BG_INSET);
            int border = selected ? accent : (hover ? 0xFF94A3B8 : BORDER_SOFT);
            drawRoundedCard(graphics, cx, cy, chipW, chipH, 4, fill, border);

            graphics.renderItem(opt.icon(), cx + 2, cy + 1);
            String label = this.font.plainSubstrByWidth(opt.displayName().getString(), chipW - 23);
            graphics.drawString(this.font, label, cx + 20, cy + 5, selected ? 0xFF5B21B6 : TEXT_PRIMARY, false);

            if (mouseY >= viewY && mouseY <= viewY + viewH) {
                final String key = opt.key();
                addRegion(cx, cy, chipW, chipH,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, key),
                        null, List.of(opt.displayName(), Component.literal(opt.key()).withStyle(ChatFormatting.GRAY)));
            }
        }
        graphics.disableScissor();

        if (maxScroll > 0) {
            int trackH = viewH - 2;
            int thumbH = Math.max(12, Math.round(trackH * ((float) viewH / totalH)));
            int thumbY = viewY + 1 + Math.round((trackH - thumbH) * (float) (oreScroll / maxScroll));
            fillRoundedRect(graphics, x + w - 6, viewY + 1, 3, trackH, 1, 0xFFE2E8F0);
            fillRoundedRect(graphics, x + w - 6, thumbY, 3, thumbH, 1, 0xFF8B5CF6);
        }
    }

    private void renderBlazeTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFFEA580C;

        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_BLAZE, u.blazeLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap",
                        LanternUpgradeComponent.maxBlazeRadius(u.blazeLevel())));

        int radY = panelY + 102;
        drawRoundedCard(graphics, x, radY, w, 56, 6, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxBlazeRadius(u.blazeLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 10, radY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_radius"),
                u.blazeRadius() + " / " + maxR,
                u.blazeRadius(), 2, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_BLAZE_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.blaze_desc"),
                x + 10, radY + 41, TEXT_MUTED, false);

        int dropY = panelY + 164;
        drawRoundedCard(graphics, x, dropY, w, 58, 6, BG_CARD, BORDER_BASE);
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_title"),
                x + 10, dropY + 10, TEXT_PRIMARY, false);
        List<FormattedCharSequence> desc = this.font.split(
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_desc"), w - 94);
        for (int i = 0; i < Math.min(2, desc.size()); i++) {
            graphics.drawString(this.font, desc.get(i), x + 10, dropY + 25 + i * 11, TEXT_MUTED, false);
        }

        boolean dropOn = u.blazeDropString();
        renderActionPill(graphics, mouseX, mouseY, x + w - 76, dropY + 18, 66, 22,
                Component.translatable(dropOn ? "gui.etherloom.lantern.toggle.on" : "gui.etherloom.lantern.toggle.off"),
                Component.translatable("gui.etherloom.lantern.tip.blaze_drop"),
                dropOn ? 0xFF10B981 : 0xFFF1F5F9,
                dropOn ? 0xFF059669 : 0xFFE2E8F0,
                dropOn ? 0xFF059669 : BORDER_BASE,
                dropOn ? 0xFFFFFFFF : TEXT_SECONDARY,
                () -> sendControl(LanternGuiController.Action.TOGGLE_BLAZE_DROP_STRING));
    }

    private void renderSoulTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFF0D9488;

        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_SOUL, u.soulLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_cap",
                        LanternUpgradeComponent.maxSoulRadius(u.soulLevel()),
                        ROMAN[LanternUpgradeComponent.maxSoulStrength(u.soulLevel())]));

        int radY = panelY + 102;
        drawRoundedCard(graphics, x, radY, w, 56, 6, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxSoulRadius(u.soulLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 10, radY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius"),
                u.soulRadius() + " / " + maxR,
                u.soulRadius(), 4, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.soul_radius_desc"),
                x + 10, radY + 41, TEXT_MUTED, false);

        int strY = panelY + 164;
        drawRoundedCard(graphics, x, strY, w, 58, 6, BG_CARD, BORDER_BASE);
        int maxStr = LanternUpgradeComponent.maxSoulStrength(u.soulLevel());
        String strengthText = Component.translatable("gui.etherloom.lantern.stat.slow_tier",
                ROMAN[Mth.clamp(u.soulStrength(), 1, 5)]).getString();
        renderStepperControl(graphics, mouseX, mouseY, x + 10, strY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength"),
                strengthText + " (" + u.soulStrength() + "/" + maxStr + ")",
                u.soulStrength(), 1, maxStr, accent,
                val -> sendControl(LanternGuiController.Action.SET_SOUL_STRENGTH, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.soul_strength_desc"),
                x + 10, strY + 41, TEXT_MUTED, false);
    }

    private void renderUpgradeHeaderCard(
            GuiGraphics graphics, int mouseX, int mouseY,
            int x, int y, int w,
            int domainId, int level, int accentOpaque,
            Component title, Component capInfo
    ) {
        drawRoundedCard(graphics, x, y, w, 31, 6, BG_CARD, blendColor(BORDER_BASE, accentOpaque, 0.35f));
        graphics.drawString(this.font, title, x + 9, y + 5, accentOpaque, false);
        graphics.drawString(this.font, capInfo, x + 9, y + 17, TEXT_SECONDARY, false);

        // 3 rounded level pips
        int pipX = x + 148;
        for (int i = 0; i < LanternUpgradeComponent.MAX_LEVEL; i++) {
            boolean filled = i < level;
            drawRoundedCard(graphics, pipX + i * 13, y + 11, 9, 9, 3,
                    filled ? accentOpaque : BG_INSET,
                    filled ? accentOpaque : BORDER_BASE);
        }

        // Processed upgrade core icon + escalating cost counter (owned/cost) + Upgrade pill
        Item mat = LanternGuiController.getUpgradeItem(domainId);
        int owned = countItemInInventory(mat);
        boolean max = level >= LanternUpgradeComponent.MAX_LEVEL;
        int cost = LanternGuiController.getUpgradeCost(level);
        boolean enough = owned >= cost;

        ItemStack matStack = new ItemStack(mat);
        int matX = x + w - 122;
        graphics.renderItem(matStack, matX, y + 7);
        String costStr = max ? "MAX" : (owned + "/" + cost);
        int countColor = max ? TEXT_MUTED : (enough ? 0xFF059669 : 0xFFDC2626);
        graphics.drawString(this.font, costStr, matX + 18, y + 11, countColor, false);

        Component tip = max
                ? Component.translatable("gui.etherloom.lantern.feedback.max_level")
                : Component.translatable("gui.etherloom.lantern.tip.upgrade_cost", cost, matStack.getHoverName(), level + 1);

        renderActionPill(graphics, mouseX, mouseY, x + w - 62, y + 5, 54, 21,
                Component.translatable(max ? "gui.etherloom.lantern.btn.maxed" : "gui.etherloom.lantern.btn.upgrade"),
                tip,
                max ? 0xFFF1F5F9 : (enough ? 0xFFEFF6FF : 0xFFF8FAFC),
                max ? 0xFFF1F5F9 : (enough ? 0xFFDBEAFE : 0xFFF1F5F9),
                max ? BORDER_SOFT : (enough ? accentOpaque : BORDER_BASE),
                max ? TEXT_MUTED : (enough ? accentOpaque : TEXT_SECONDARY),
                () -> {
                    if (!max) {
                        sendControl(LanternGuiController.Action.UPGRADE_DOMAIN, domainId, "");
                    }
                });
    }

    private void renderStepperControl(
            GuiGraphics graphics, int mouseX, int mouseY,
            int x, int y, int w,
            Component label, String valueText,
            int current, int min, int max, int accentOpaque,
            java.util.function.IntConsumer onChange
    ) {
        graphics.drawString(this.font, label, x, y, TEXT_SECONDARY, false);
        graphics.drawString(this.font, valueText, x + w - this.font.width(valueText), y, TEXT_PRIMARY, false);

        int barY = y + 14;
        int btnW = 20;
        int btnH = 14;

        renderActionPill(graphics, mouseX, mouseY, x, barY, btnW, btnH,
                Component.literal("-"), null, 0xFFF1F5F9, 0xFFE2E8F0, BORDER_BASE, TEXT_PRIMARY,
                () -> {
                    if (current > min) onChange.accept(current - 1);
                });

        renderActionPill(graphics, mouseX, mouseY, x + w - btnW, barY, btnW, btnH,
                Component.literal("+"), null, 0xFFF1F5F9, 0xFFE2E8F0, BORDER_BASE, TEXT_PRIMARY,
                () -> {
                    if (current < max) onChange.accept(current + 1);
                });

        int trackX = x + btnW + 5;
        int trackW = w - btnW * 2 - 10;
        drawRoundedCard(graphics, trackX, barY + 3, trackW, 8, 4, BG_INSET, BORDER_SOFT);
        float ratio = max <= min ? 1.0f : (float) (current - min) / (float) (max - min);
        int fw = Math.round((trackW - 2) * Mth.clamp(ratio, 0.0f, 1.0f));
        if (fw > 2) {
            fillRoundedRect(graphics, trackX + 1, barY + 4, fw, 6, 3, accentOpaque);
        }

        addRegion(trackX, barY, trackW, btnH, () -> {
            Minecraft mc = Minecraft.getInstance();
            double mx = mc.mouseHandler.xpos() * this.width / mc.getWindow().getScreenWidth();
            float frac = Mth.clamp((float) (mx - trackX) / Math.max(1, trackW), 0.0f, 1.0f);
            int target = min + Math.round(frac * (max - min));
            if (target != current) {
                onChange.accept(target);
            }
        }, null, null);
    }

    private void renderActionPill(
            GuiGraphics graphics, int mouseX, int mouseY,
            int x, int y, int w, int h,
            Component label, Component tooltip,
            int baseFill, int hoverFill, int borderColor, int textColor,
            Runnable onClick
    ) {
        boolean hovered = isInside(mouseX, mouseY, x, y, w, h);
        int fill = hovered ? hoverFill : baseFill;
        int border = hovered ? darkenColor(borderColor, 0.85f) : borderColor;
        drawRoundedPill(graphics, x, y, w, h, 5, label, fill, border, textColor);
        addRegion(x, y, w, h, onClick, null, tooltip == null ? null : List.of(tooltip));
    }

    private void renderFeedbackToast(GuiGraphics graphics) {
        if (feedbackKey == null || feedbackKey.isEmpty()) {
            return;
        }
        long elapsed = System.currentTimeMillis() - feedbackTimeMs;
        if (elapsed > 2800L) {
            return;
        }
        float alpha = elapsed < 2100L ? 1.0f : Math.max(0.0f, 1.0f - (elapsed - 2100L) / 700.0f);
        int a = (int) (alpha * 255.0f);
        if (a < 18) {
            return;
        }
        Component text = Component.translatable(feedbackKey);
        int tw = this.font.width(text);
        graphics.drawString(this.font, text, panelX + (PANEL_W - tw) / 2, panelY + PANEL_H - 13, (a << 24) | 0xB45309, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closing || button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (int i = regions.size() - 1; i >= 0; i--) {
            InteractiveRegion region = regions.get(i);
            if (region.contains(mouseX, mouseY)) {
                region.onClick().run();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingColorChannel >= 0 && activeTab == TAB_AMETHYST && button == 0) {
            ItemStack lantern = currentLantern();
            LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(lantern);
            int curRgb = u.customParticleColor() < 0 ? 0x8B5CF6 : u.customParticleColor();
            int rightX = panelX + 14 + 152 + 6;
            int rightW = (PANEL_W - 28) - 152 - 6;
            int sliderW = (rightW - 44) / 3;
            int bx = (draggingColorChannel == 0 ? rightX + 9 : (draggingColorChannel == 1 ? rightX + 13 + sliderW : rightX + 17 + sliderW * 2)) + 9;
            int bw = Math.max(16, sliderW - 10);
            applyColorBarClick(bx, bw, draggingColorChannel, curRgb);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingColorChannel = -1;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activeTab == TAB_OVERVIEW && isInside(mouseX, mouseY, panelX + 14, panelY + 101, PANEL_W - 28, 70)) {
            effectsScroll -= scrollY * 14.0;
            return true;
        }
        if (activeTab == TAB_AMETHYST && isInside(mouseX, mouseY, panelX + 14, panelY + 159, PANEL_W - 28, 74)) {
            oreScroll -= scrollY * 18.0;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (LanternClientSetup.OPEN_LANTERN_GUI_KEY.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void addRegion(int x, int y, int w, int h, Runnable onClick, ItemStack tooltipItem, List<Component> tooltipLines) {
        regions.add(new InteractiveRegion(x, y, w, h, onClick));
        Minecraft mc = Minecraft.getInstance();
        double mx = mc.mouseHandler.xpos() * this.width / mc.getWindow().getScreenWidth();
        double my = mc.mouseHandler.ypos() * this.height / mc.getWindow().getScreenHeight();
        if (isInside(mx, my, x, y, w, h) && (tooltipItem != null || tooltipLines != null)) {
            deferredTooltips.add(new TooltipRequest(tooltipItem, tooltipLines));
        }
    }

    private int countItemInInventory(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        if (mc.player.getAbilities().instabuild) {
            return 99;
        }
        int total = 0;
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(item)) {
                total += st.getCount();
            }
        }
        return total;
    }

    private void drawRoundedPill(
            GuiGraphics graphics, int x, int y, int w, int h, int radius,
            Component label, int fill, int border, int textColor
    ) {
        drawRoundedCard(graphics, x, y, w, h, radius, fill, border);
        int tw = this.font.width(label);
        graphics.drawString(this.font, label, x + (w - tw) / 2, y + (h - this.font.lineHeight) / 2 + 1, textColor, false);
    }

    /**
     * Draws a crisp rounded card with a 1px smooth rounded border and inner fill.
     */
    private static void drawRoundedCard(GuiGraphics graphics, int x, int y, int w, int h, int radius, int fill, int border) {
        fillRoundedRect(graphics, x, y, w, h, radius, border);
        if (w > 2 && h > 2) {
            fillRoundedRect(graphics, x + 1, y + 1, w - 2, h - 2, Math.max(1, radius - 1), fill);
        }
    }

    /**
     * Pixel-accurate rounded rectangle renderer using symmetric circular row insets.
     */
    private static void fillRoundedRect(GuiGraphics graphics, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 0) {
            graphics.fill(x, y, x + w, y + h, color);
            return;
        }
        // Center solid band
        graphics.fill(x, y + r, x + w, y + h - r, color);
        // Symmetric top & bottom rounded corner rows
        for (int row = 0; row < r; row++) {
            double dy = (r - row) - 0.5;
            int inset = r - (int) Math.floor(Math.sqrt(Math.max(0.0, r * r - dy * dy)) + 0.5);
            int spanStart = x + inset;
            int spanEnd = x + w - inset;
            if (spanEnd > spanStart) {
                graphics.fill(spanStart, y + row, spanEnd, y + row + 1, color);
                graphics.fill(spanStart, y + h - 1 - row, spanEnd, y + h - row, color);
            }
        }
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int blendColor(int c1, int c2, float t) {
        t = Mth.clamp(t, 0.0f, 1.0f);
        int a = (int) Mth.lerp(t, (c1 >>> 24) & 0xFF, (c2 >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (c1 >>> 16) & 0xFF, (c2 >>> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (c1 >>> 8) & 0xFF, (c2 >>> 8) & 0xFF);
        int b = (int) Mth.lerp(t, c1 & 0xFF, c2 & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int darkenColor(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int g = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private record InteractiveRegion(int x, int y, int w, int h, Runnable onClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record TooltipRequest(ItemStack itemStack, List<Component> lines) {
    }
}
