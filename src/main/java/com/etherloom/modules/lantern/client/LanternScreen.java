package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.network.LanternControlPayload;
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
 * Pure standalone modern glassmorphic Lantern Control Screen (extends {@link Screen}, NOT
 * {@code AbstractContainerScreen}, so JEI/REI overlays never clutter the sides).
 * <p>
 * Features smooth open/close scale+fade transitions, sliding tab indicators, lerped fuel gauges,
 * full unclipped scrollable domain effect cards, direct inventory fuel picker, and Omni-exclusive
 * Amethyst / Blaze / Soul upgrade &amp; dynamic tuning panels.
 */
public class LanternScreen extends Screen {

    private static final int PANEL_W = 344;
    private static final int PANEL_H = 248;

    private static final int BG_MAIN = 0xF00E1320;
    private static final int BG_CARD = 0xD8161D2F;
    private static final int BG_ELEVATED = 0xEE1C253B;
    private static final int BG_INSET = 0xCC0A0E18;
    private static final int BORDER_BASE = 0xFF28344E;

    private static final int TEXT_PRIMARY = 0xFFF3F6FC;
    private static final int TEXT_SECONDARY = 0xFFA5B4D1;
    private static final int TEXT_MUTED = 0xFF6B7B9A;

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_AMETHYST = 1;
    private static final int TAB_BLAZE = 2;
    private static final int TAB_SOUL = 3;

    private static final int[] COLOR_PRESETS = {
            0xB366FF, // Amethyst
            0x4AEEDD, // Diamond
            0x17DD62, // Emerald
            0xFCEE4B, // Gold
            0xFF7B29, // Blaze
            0xFF2A4B, // Redstone
            0x3B82F6, // Lapis
            0xF5F7FA  // Pure White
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
    private int draggingColorChannel = -1; // 0=R, 1=G, 2=B

    private List<OreTrackingHelper.OreOption> oreOptions = List.of();
    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    // Hitboxes rebuilt every render pass for crisp click/hover handling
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

        // Smooth open / close transition
        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 7.5f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 5.2f);
        }
        tabAnim = Math.min(1.0f, tabAnim + dt * 6.5f);

        // Periodic lightweight poll to keep burning fuel countdown live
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

        int accentRgb = resolveTabAccent(fuelOpt);
        int accentOpaque = 0xFF000000 | accentRgb;

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);

        // Smooth dark glass backdrop scrim
        int scrimAlpha = (int) (eased * 155.0f);
        graphics.fill(0, 0, this.width, this.height, (scrimAlpha << 24) | 0x060911);

        regions.clear();
        deferredTooltips.clear();

        // Scale + subtle lift animation around panel center
        float scale = Mth.lerp(eased, 0.93f, 1.0f);
        float liftY = (1.0f - eased) * 10.0f;
        float cx = panelX + PANEL_W / 2.0f;
        float cy = panelY + PANEL_H / 2.0f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        // Soft multi-layer elevation shadow & outer neon rim
        graphics.fill(panelX - 5, panelY - 5, panelX + PANEL_W + 5, panelY + PANEL_H + 6, 0x33000000);
        graphics.fill(panelX - 2, panelY - 2, panelX + PANEL_W + 2, panelY + PANEL_H + 3, 0x55000000);
        graphics.fill(panelX - 1, panelY - 1, panelX + PANEL_W + 1, panelY + PANEL_H + 1,
                blendColor(BORDER_BASE, accentOpaque, fuelData.isActive() ? 0.5f : 0.22f));

        // Primary panel background
        graphics.fill(panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, BG_MAIN);

        // Luminous top accent bar expanding smoothly from center
        int barHalf = Math.round((PANEL_W / 2.0f) * eased);
        graphics.fill((int) cx - barHalf, panelY, (int) cx + barHalf, panelY + 2, accentOpaque);

        // Render Header, Tab Bar, Active Tab Body, and Toast
        renderHeader(graphics, mouseX, mouseY, lantern, fuelData, accentRgb, accentOpaque);
        renderTabBar(graphics, mouseX, mouseY, dt, upgrades, accentOpaque);

        float tabEased = 1.0f - (float) Math.pow(1.0f - tabAnim, 3.0);
        int tabSlide = Math.round((1.0f - tabEased) * 6.0f);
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

        // Render deferred tooltips on top (outside scaled pose so coordinates stay exact)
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

    private int resolveTabAccent(Optional<LanternFuelType> fuelOpt) {
        return switch (activeTab) {
            case TAB_AMETHYST -> 0xB366FF;
            case TAB_BLAZE -> 0xFF7B29;
            case TAB_SOUL -> 0x38D9D9;
            default -> fuelOpt.map(LanternFuelType::colorRgb).orElse(0x6E8EFF);
        };
    }

    private void renderHeader(
            GuiGraphics graphics, int mouseX, int mouseY,
            ItemStack lantern, LanternFuelComponent fuelData,
            int accentRgb, int accentOpaque
    ) {
        int x = panelX;
        int y = panelY;

        // Breathing glow behind icon badge when lit
        int iconX = x + 14;
        int iconY = y + 10;
        if (fuelData.isActive()) {
            float pulse = 0.5f + 0.5f * Mth.sin((System.currentTimeMillis() % 2400L) / 2400.0f * Mth.TWO_PI);
            int glowA = (int) (42 + pulse * 48);
            graphics.fill(iconX - 2, iconY - 2, iconX + 24, iconY + 24, (glowA << 24) | accentRgb);
        }
        drawCard(graphics, iconX, iconY, 22, 22, BG_INSET, blendColor(BORDER_BASE, accentOpaque, 0.45f));
        if (!lantern.isEmpty()) {
            graphics.renderItem(lantern, iconX + 3, iconY + 3);
        }

        // Title & Auto-refuel status
        Component nameComp = lantern.isEmpty() ? this.title : lantern.getHoverName();
        graphics.drawString(this.font, nameComp, x + 42, y + 11, TEXT_PRIMARY, false);

        Component autoComp = fuelData.autoRefuel()
                ? Component.translatable("gui.etherloom.lantern.auto_on")
                : Component.translatable("gui.etherloom.lantern.auto_off");
        graphics.drawString(this.font, autoComp, x + 42, y + 23, fuelData.autoRefuel() ? 0xFFF5C663 : TEXT_MUTED, false);

        // Multi-lantern clickable icon switcher (if 2+ lanterns equipped)
        if (equippedLanterns.size() > 1) {
            int maxShow = Math.min(4, equippedLanterns.size());
            int startX = x + 248 - maxShow * 24;
            for (int i = 0; i < maxShow; i++) {
                int bx = startX + i * 24;
                int by = y + 11;
                ItemStack eq = equippedLanterns.get(i);
                boolean isCur = (i == selectedIndex);
                boolean hovered = isInside(mouseX, mouseY, bx, by, 20, 20);
                int border = isCur ? accentOpaque : (hovered ? 0xFF6B85B8 : BORDER_BASE);
                drawCard(graphics, bx, by, 20, 20, isCur ? BG_ELEVATED : BG_INSET, border);
                graphics.renderItem(eq, bx + 2, by + 2);
                if (DomainLanternItem.isActiveLantern(eq)) {
                    graphics.fill(bx + 15, by + 2, bx + 18, by + 5, 0xFF34D399);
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

        // Power Toggle Pill
        int pwrX = x + 254;
        int pwrY = y + 11;
        int pwrW = 54;
        int pwrH = 20;
        boolean pwrHover = isInside(mouseX, mouseY, pwrX, pwrY, pwrW, pwrH);
        int pwrFill = fuelData.isActive()
                ? (pwrHover ? 0xFF217A5E : 0xFF175743)
                : (pwrHover ? 0xFF32415E : 0xFF222D42);
        int pwrBorder = fuelData.isActive() ? 0xFF34D399 : (pwrHover ? 0xFF6F87B5 : BORDER_BASE);
        drawPillButton(graphics, pwrX, pwrY, pwrW, pwrH,
                Component.translatable(fuelData.isActive() ? "gui.etherloom.lantern.btn.on" : "gui.etherloom.lantern.btn.off"),
                pwrFill, pwrBorder, TEXT_PRIMARY);
        addRegion(pwrX, pwrY, pwrW, pwrH,
                () -> sendControl(LanternGuiController.Action.TOGGLE_POWER),
                null, List.of(Component.translatable("gui.etherloom.lantern.tip.toggle")));

        // Close Button (X)
        int clsX = x + PANEL_W - 30;
        int clsY = y + 11;
        boolean clsHover = isInside(mouseX, mouseY, clsX, clsY, 18, 20);
        drawPillButton(graphics, clsX, clsY, 18, 20,
                Component.literal("✕"),
                clsHover ? 0xFF6E2536 : 0xFF1F2638,
                clsHover ? 0xFFF43F5E : BORDER_BASE,
                clsHover ? 0xFFFFFFFF : TEXT_SECONDARY);
        addRegion(clsX, clsY, 18, 20, this::onClose, null, null);
    }

    private void renderTabBar(GuiGraphics graphics, int mouseX, int mouseY, float dt, LanternUpgradeComponent upgrades, int accentOpaque) {
        int x = panelX + 14;
        int y = panelY + 39;
        int fullW = PANEL_W - 28;

        // Bottom hairline divider
        graphics.fill(x, y + 19, x + fullW, y + 20, 0x8828344E);

        if (!isSelectedLanternOmni()) {
            Component label = Component.translatable("gui.etherloom.lantern.tab.overview");
            graphics.drawString(this.font, label, x + 2, y + 5, TEXT_PRIMARY, false);
            graphics.fill(x, y + 18, x + this.font.width(label) + 4, y + 20, accentOpaque);
            return;
        }

        record TabSpec(int id, Component label, int rgb) {}
        List<TabSpec> tabs = List.of(
                new TabSpec(TAB_OVERVIEW, Component.translatable("gui.etherloom.lantern.tab.overview"), 0xF7D969),
                new TabSpec(TAB_AMETHYST, Component.translatable("gui.etherloom.lantern.tab.amethyst", upgrades.amethystLevel()), 0xB366FF),
                new TabSpec(TAB_BLAZE, Component.translatable("gui.etherloom.lantern.tab.blaze", upgrades.blazeLevel()), 0xFF7B29),
                new TabSpec(TAB_SOUL, Component.translatable("gui.etherloom.lantern.tab.soul", upgrades.soulLevel()), 0x38D9D9)
        );

        int cursorX = x;
        float targetUnderlineX = x;
        float targetUnderlineW = 72;

        for (TabSpec tab : tabs) {
            int tw = this.font.width(tab.label) + 16;
            boolean active = (activeTab == tab.id);
            boolean hover = isInside(mouseX, mouseY, cursorX, y, tw, 19);

            if (active || hover) {
                graphics.fill(cursorX, y, cursorX + tw, y + 19, active ? 0x55222E47 : 0x331E2940);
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

        // Silky sliding underline indicator
        float speed = 1.0f - (float) Math.exp(-18.0 * dt);
        tabUnderlineX = Mth.lerp(speed, tabUnderlineX, targetUnderlineX);
        tabUnderlineW = Mth.lerp(speed, tabUnderlineW, targetUnderlineW);
        graphics.fill(Math.round(tabUnderlineX), y + 18, Math.round(tabUnderlineX + tabUnderlineW), y + 20, accentOpaque);
    }

    private void renderOverviewTab(
            GuiGraphics graphics, int mouseX, int mouseY,
            ItemStack lantern, LanternFuelComponent data, LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt, int accentRgb, int accentOpaque
    ) {
        int x = panelX + 14;
        int w = PANEL_W - 28;

        // 1. Fuel Gauge Card (y = 65..95)
        int gaugeY = panelY + 65;
        drawCard(graphics, x, gaugeY, w, 30, BG_CARD, BORDER_BASE);

        Component fuelTitle = fuelOpt
                .map(f -> Component.translatable("gui.etherloom.lantern.fuel_label", f.displayName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        graphics.drawString(this.font, fuelTitle, x + 8, gaugeY + 5, TEXT_SECONDARY, false);

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(data.maxFuelTicks());
        String timeText = DomainLanternItem.formatTicks(data.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        graphics.drawString(this.font, timeText, x + w - 8 - this.font.width(timeText), gaugeY + 5, TEXT_PRIMARY, false);

        int barX = x + 8;
        int barY = gaugeY + 17;
        int barW = w - 16;
        int barH = 8;
        drawCard(graphics, barX, barY, barW, barH, BG_INSET, BORDER_BASE);
        int fillW = Math.round((barW - 2) * Mth.clamp(displayedFuelRatio, 0.0f, 1.0f));
        if (fillW > 0) {
            graphics.fillGradient(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1,
                    brightenRgb(accentRgb, 0.25f), darkenRgb(accentRgb, 0.65f));
            if (data.isActive() && fillW > 14) {
                float sweep = (System.currentTimeMillis() % 2200L) / 2200.0f;
                int sx = barX + 1 + Math.round(sweep * (fillW - 12));
                graphics.fill(sx, barY + 1, Math.min(barX + 1 + fillW, sx + 12), barY + barH - 1, 0x44FFFFFF);
            }
        }

        // 2. Full Unclipped Scrollable Domain Effects Card (y = 100..168, height = 68px)
        int effY = panelY + 100;
        int effH = 68;
        drawCard(graphics, x, effY, w, effH, BG_CARD, BORDER_BASE);
        renderFullEffectsList(graphics, x, effY, w, effH, lantern, data, upgrades, fuelOpt);

        // 3. Compatible Inventory Fuel Picker Strip (y = 173..203)
        int pickY = panelY + 173;
        drawCard(graphics, x, pickY, w, 30, BG_CARD, BORDER_BASE);
        renderInventoryFuelPicker(graphics, mouseX, mouseY, x, pickY, w, lantern, fuelOpt, accentOpaque);

        // 4. Modern Fuel Action Buttons Row (y = 208..228)
        int btnY = panelY + 208;
        int btnH = 20;
        int gap = 5;
        int bw = (w - gap * 4) / 5; // 59px each

        renderActionPill(graphics, mouseX, mouseY, x, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.add"),
                Component.translatable("gui.etherloom.lantern.tip.add"),
                0xFF1D3B56, 0xFF2B5F8C,
                () -> sendControl(LanternGuiController.Action.ADD_ONE, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap), btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.fill"),
                Component.translatable("gui.etherloom.lantern.tip.fill"),
                0xFF1D3B56, 0xFF2B5F8C,
                () -> sendControl(LanternGuiController.Action.FILL_MAX, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 2, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.extract"),
                Component.translatable("gui.etherloom.lantern.tip.extract"),
                0xFF26334D, 0xFF3E5580,
                () -> sendControl(LanternGuiController.Action.EXTRACT_ONE));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 3, btnY, bw, btnH,
                Component.translatable("gui.etherloom.lantern.btn.replace"),
                Component.translatable("gui.etherloom.lantern.tip.replace"),
                0xFF312754, 0xFF544296,
                () -> sendControl(LanternGuiController.Action.REPLACE_FUEL, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, x + (bw + gap) * 4, btnY, w - (bw + gap) * 4, btnH,
                Component.translatable("gui.etherloom.lantern.btn.clear"),
                Component.translatable("gui.etherloom.lantern.tip.clear"),
                0xFF471E2C, 0xFF822D46,
                () -> sendControl(LanternGuiController.Action.CLEAR_FUEL));
    }

    private void renderFullEffectsList(
            GuiGraphics graphics, int cardX, int cardY, int cardW, int cardH,
            ItemStack lantern, LanternFuelComponent data, LanternUpgradeComponent upgrades,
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
                    Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint"), cardW - 18);
            int ly = cardY + 20;
            for (FormattedCharSequence line : hintLines) {
                graphics.drawString(this.font, line, cardX + 9, ly, TEXT_MUTED, false);
                ly += 11;
            }
            return;
        }

        // Precompute full unwrapped height so scroll bounds are exact (ZERO text clipping!)
        int contentW = cardW - 22;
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

        graphics.enableScissor(cardX + 2, cardY + 4, cardX + cardW - 2, cardY + cardH - 4);
        int cursorY = cardY + 5 - (int) Math.round(effectsScroll);

        for (EffectBlock block : blocks) {
            int accent = 0xFF000000 | block.fuel().colorRgb();
            // Vertical colored left stripe
            graphics.fill(cardX + 7, cursorY + 1, cardX + 9, cursorY + block.height() - 4, accent);
            // Effect header + live tuned stats
            graphics.drawString(this.font, block.fuel().displayName(), cardX + 13, cursorY, accent, false);
            if (!block.statsTag().isEmpty()) {
                int sw = this.font.width(block.statsTag());
                graphics.drawString(this.font, block.statsTag(), cardX + cardW - 11 - sw, cursorY, TEXT_SECONDARY, false);
            }
            int ly = cursorY + 11;
            for (FormattedCharSequence line : block.descLines()) {
                graphics.drawString(this.font, line, cardX + 13, ly, TEXT_PRIMARY, false);
                ly += 10;
            }
            cursorY += block.height();
        }
        graphics.disableScissor();

        // Sleek scrollbar indicator if scrollable
        if (maxScroll > 0) {
            int trackH = cardH - 10;
            int thumbH = Math.max(14, Math.round(trackH * ((float) viewportH / totalHeight)));
            int thumbY = cardY + 5 + Math.round((trackH - thumbH) * (float) (effectsScroll / maxScroll));
            graphics.fill(cardX + cardW - 5, cardY + 5, cardX + cardW - 3, cardY + cardH - 5, 0x4428344E);
            graphics.fill(cardX + cardW - 5, thumbY, cardX + cardW - 3, thumbY + thumbH, 0xCC7B93C4);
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
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.inv_fuels"), cardX + 8, cardY + 11, TEXT_SECONDARY, false);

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

        int listStartX = cardX + 76;
        if (compatible.isEmpty()) {
            selectedFuelInvSlot = -1;
            graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.no_inv_fuel"),
                    listStartX, cardY + 11, TEXT_MUTED, false);
            return;
        }

        // Auto-select first compatible slot if current selection is invalid
        boolean stillValid = compatible.stream().anyMatch(e -> e.invSlot() == selectedFuelInvSlot);
        if (!stillValid) {
            selectedFuelInvSlot = compatible.getFirst().invSlot();
        }

        int maxVisible = Math.min(compatible.size(), (cardW - 84) / 24);
        for (int i = 0; i < maxVisible; i++) {
            SlotEntry entry = compatible.get(i);
            int sx = listStartX + i * 24;
            int sy = cardY + 4;
            boolean selected = (entry.invSlot() == selectedFuelInvSlot);
            boolean hover = isInside(mouseX, mouseY, sx, sy, 22, 22);
            int border = selected ? accentOpaque : (hover ? 0xFF7B93C4 : BORDER_BASE);
            drawCard(graphics, sx, sy, 22, 22, selected ? BG_ELEVATED : BG_INSET, border);
            graphics.renderItem(entry.stack(), sx + 3, sy + 3);
            graphics.renderItemDecorations(this.font, entry.stack(), sx + 3, sy + 3);

            final int slotIdx = entry.invSlot();
            addRegion(sx, sy, 22, 22, () -> this.selectedFuelInvSlot = slotIdx, entry.stack(), null);
        }
    }

    private void renderAmethystTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFFB366FF;

        // 1. Upgrade Header Card (y = 65..95)
        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_AMETHYST, u.amethystLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap",
                        LanternUpgradeComponent.maxAmethystRadius(u.amethystLevel())));

        // 2. Radius (Left) & Custom Particle Color (Right) (y = 100..152)
        int midY = panelY + 100;
        int leftW = 148;
        int rightX = x + leftW + 6;
        int rightW = w - leftW - 6;

        // Left: Amethyst Radius Stepper
        drawCard(graphics, x, midY, leftW, 52, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxAmethystRadius(u.amethystLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 8, midY + 6, leftW - 16,
                Component.translatable("gui.etherloom.lantern.ctrl.amethyst_radius"),
                u.amethystRadius() + " / " + maxR,
                u.amethystRadius(), 4, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_AMETHYST_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.beam_note"),
                x + 8, midY + 38, TEXT_MUTED, false);

        // Right: Custom Particle Color Picker (Auto + 8 Swatches + RGB Bars)
        drawCard(graphics, rightX, midY, rightW, 52, BG_CARD, BORDER_BASE);
        boolean isAuto = u.customParticleColor() < 0;
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.particle_color"),
                rightX + 8, midY + 6, TEXT_SECONDARY, false);

        // Auto / Custom toggle chip
        int autoW = 46;
        int autoX = rightX + rightW - 8 - autoW;
        renderActionPill(graphics, mouseX, mouseY, autoX, midY + 4, autoW, 13,
                Component.translatable(isAuto ? "gui.etherloom.lantern.color.auto" : "gui.etherloom.lantern.color.custom"),
                Component.translatable("gui.etherloom.lantern.tip.color_mode"),
                isAuto ? 0xFF28466E : 0xFF3E2963,
                isAuto ? 0xFF3B6CA8 : 0xFF6440A3,
                () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR,
                        isAuto ? 0xB366FF : LanternUpgradeComponent.AUTO_PARTICLE_COLOR, ""));

        // 8 Preset Swatches (y = midY + 20)
        int swX = rightX + 8;
        int swY = midY + 20;
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int rgb = COLOR_PRESETS[i];
            int bx = swX + i * 16;
            boolean sel = !isAuto && (u.customParticleColor() == rgb);
            boolean hov = isInside(mouseX, mouseY, bx, swY, 13, 10);
            drawCard(graphics, bx, swY, 13, 10, 0xFF000000 | rgb, sel ? 0xFFFFFFFF : (hov ? 0xFFAEC7FF : BORDER_BASE));
            addRegion(bx, swY, 13, 10,
                    () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, rgb, ""),
                    null, null);
        }

        // Interactive R / G / B micro sliders (y = midY + 34..48)
        int curRgb = isAuto ? 0xB366FF : u.customParticleColor();
        int r = (curRgb >> 16) & 0xFF;
        int g = (curRgb >> 8) & 0xFF;
        int b = curRgb & 0xFF;
        int sliderW = (rightW - 42) / 3;
        renderColorMiniBar(graphics, rightX + 8, midY + 36, sliderW, "R", r, 0xFFFF4D4D, 0, curRgb);
        renderColorMiniBar(graphics, rightX + 12 + sliderW, midY + 36, sliderW, "G", g, 0xFF4ADE80, 1, curRgb);
        renderColorMiniBar(graphics, rightX + 16 + sliderW * 2, midY + 36, sliderW, "B", b, 0xFF60A5FA, 2, curRgb);

        // Live color preview square
        drawCard(graphics, rightX + rightW - 22, midY + 34, 14, 13, 0xFF000000 | curRgb, 0xFFFFFFFF);

        // 3. Scrollable Vanilla + Modded Ore Tracker Grid (#c:ores) (y = 157..228)
        int oreY = panelY + 157;
        int oreH = 71;
        drawCard(graphics, x, oreY, w, oreH, BG_CARD, BORDER_BASE);
        renderOreTrackerGrid(graphics, mouseX, mouseY, x, oreY, w, oreH, u, accent);
    }

    private void renderColorMiniBar(GuiGraphics graphics, int x, int y, int w, String label, int val, int color, int channel, int curRgb) {
        graphics.drawString(this.font, label, x, y + 1, TEXT_MUTED, false);
        int bx = x + 9;
        int bw = Math.max(16, w - 10);
        drawCard(graphics, bx, y + 2, bw, 7, BG_INSET, BORDER_BASE);
        int fw = Math.round((bw - 2) * (val / 255.0f));
        if (fw > 0) {
            graphics.fill(bx + 1, y + 3, bx + 1 + fw, y + 8, color);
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
        int nextRgb = (r << 16) | (g << 8) | b;
        sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, nextRgb, "");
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
        graphics.drawString(this.font, header, x + 8, y + 5, TEXT_SECONDARY, false);

        renderActionPill(graphics, mouseX, mouseY, x + w - 58, y + 3, 50, 13,
                Component.translatable("gui.etherloom.lantern.ores.all_btn"),
                Component.translatable("gui.etherloom.lantern.tip.ores_all"),
                trackingAll ? 0xFF3E2963 : 0xFF232C42,
                0xFF6440A3,
                () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, "ALL"));

        int cols = 3;
        int chipW = (w - 22 - (cols - 1) * 4) / cols;
        int chipH = 18;
        int rowStep = 21;
        int rows = (oreOptions.size() + cols - 1) / cols;
        int totalH = rows * rowStep;
        int viewY = y + 19;
        int viewH = h - 23;
        int maxScroll = Math.max(0, totalH - viewH);
        oreScroll = Mth.clamp(oreScroll, 0.0, maxScroll);

        graphics.enableScissor(x + 4, viewY, x + w - 4, viewY + viewH);
        for (int i = 0; i < oreOptions.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            int cx = x + 7 + col * (chipW + 4);
            int cy = viewY + row * rowStep - (int) Math.round(oreScroll);
            if (cy + chipH < viewY || cy > viewY + viewH) {
                continue;
            }
            OreTrackingHelper.OreOption opt = oreOptions.get(i);
            boolean selected = u.trackedOres().contains(opt.key());
            boolean hover = isInside(mouseX, mouseY, cx, cy, chipW, chipH) && mouseY >= viewY && mouseY <= viewY + viewH;
            int fill = selected ? 0xDD352357 : (hover ? 0xDD222C45 : BG_INSET);
            int border = selected ? accent : (hover ? 0xFF7B93C4 : BORDER_BASE);
            drawCard(graphics, cx, cy, chipW, chipH, fill, border);

            graphics.renderItem(opt.icon(), cx + 2, cy + 1);
            String label = this.font.plainSubstrByWidth(opt.displayName().getString(), chipW - 23);
            graphics.drawString(this.font, label, cx + 20, cy + 5, selected ? 0xFFF2E6FF : TEXT_PRIMARY, false);

            if (mouseY >= viewY && mouseY <= viewY + viewH) {
                final String key = opt.key();
                addRegion(cx, cy, chipW, chipH,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, key),
                        null, List.of(opt.displayName(), Component.literal(opt.key()).withStyle(net.minecraft.ChatFormatting.DARK_GRAY)));
            }
        }
        graphics.disableScissor();

        if (maxScroll > 0) {
            int trackH = viewH - 2;
            int thumbH = Math.max(12, Math.round(trackH * ((float) viewH / totalH)));
            int thumbY = viewY + 1 + Math.round((trackH - thumbH) * (float) (oreScroll / maxScroll));
            graphics.fill(x + w - 5, viewY + 1, x + w - 3, viewY + viewH - 1, 0x4428344E);
            graphics.fill(x + w - 5, thumbY, x + w - 3, thumbY + thumbH, 0xCCB366FF);
        }
    }

    private void renderBlazeTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFFFF7B29;

        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_BLAZE, u.blazeLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap",
                        LanternUpgradeComponent.maxBlazeRadius(u.blazeLevel())));

        // Blaze Clearing Radius Control
        int radY = panelY + 102;
        drawCard(graphics, x, radY, w, 54, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxBlazeRadius(u.blazeLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 10, radY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_radius"),
                u.blazeRadius() + " / " + maxR,
                u.blazeRadius(), 2, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_BLAZE_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.blaze_desc"),
                x + 10, radY + 39, TEXT_MUTED, false);

        // Cobweb Drop String Switch Card
        int dropY = panelY + 162;
        drawCard(graphics, x, dropY, w, 56, BG_CARD, BORDER_BASE);
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_title"),
                x + 10, dropY + 10, TEXT_PRIMARY, false);
        List<FormattedCharSequence> desc = this.font.split(
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_desc"), w - 92);
        for (int i = 0; i < Math.min(2, desc.size()); i++) {
            graphics.drawString(this.font, desc.get(i), x + 10, dropY + 25 + i * 11, TEXT_MUTED, false);
        }

        boolean dropOn = u.blazeDropString();
        renderActionPill(graphics, mouseX, mouseY, x + w - 76, dropY + 17, 66, 22,
                Component.translatable(dropOn ? "gui.etherloom.lantern.toggle.on" : "gui.etherloom.lantern.toggle.off"),
                Component.translatable("gui.etherloom.lantern.tip.blaze_drop"),
                dropOn ? 0xFF1D5C46 : 0xFF2B354A,
                dropOn ? 0xFF2A8A68 : 0xFF425275,
                () -> sendControl(LanternGuiController.Action.TOGGLE_BLAZE_DROP_STRING));
    }

    private void renderSoulTab(GuiGraphics graphics, int mouseX, int mouseY, LanternUpgradeComponent u) {
        int x = panelX + 14;
        int w = PANEL_W - 28;
        int accent = 0xFF38D9D9;

        renderUpgradeHeaderCard(graphics, mouseX, mouseY, x, panelY + 65, w,
                LanternGuiController.DOMAIN_SOUL, u.soulLevel(), accent,
                Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_cap",
                        LanternUpgradeComponent.maxSoulRadius(u.soulLevel()),
                        ROMAN[LanternUpgradeComponent.maxSoulStrength(u.soulLevel())]));

        // Soul Enemy Ward Radius
        int radY = panelY + 102;
        drawCard(graphics, x, radY, w, 54, BG_CARD, BORDER_BASE);
        int maxR = LanternUpgradeComponent.maxSoulRadius(u.soulLevel());
        renderStepperControl(graphics, mouseX, mouseY, x + 10, radY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius"),
                u.soulRadius() + " / " + maxR,
                u.soulRadius(), 4, maxR, accent,
                val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.soul_radius_desc"),
                x + 10, radY + 39, TEXT_MUTED, false);

        // Soul Enemy Slowness Strength
        int strY = panelY + 162;
        drawCard(graphics, x, strY, w, 56, BG_CARD, BORDER_BASE);
        int maxStr = LanternUpgradeComponent.maxSoulStrength(u.soulLevel());
        String strengthText = Component.translatable("gui.etherloom.lantern.stat.slow_tier",
                ROMAN[Mth.clamp(u.soulStrength(), 1, 5)]).getString();
        renderStepperControl(graphics, mouseX, mouseY, x + 10, strY + 8, w - 20,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength"),
                strengthText + " (" + u.soulStrength() + "/" + maxStr + ")",
                u.soulStrength(), 1, maxStr, accent,
                val -> sendControl(LanternGuiController.Action.SET_SOUL_STRENGTH, val, ""));
        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.soul_strength_desc"),
                x + 10, strY + 39, TEXT_MUTED, false);
    }

    private void renderUpgradeHeaderCard(
            GuiGraphics graphics, int mouseX, int mouseY,
            int x, int y, int w,
            int domainId, int level, int accentOpaque,
            Component title, Component capInfo
    ) {
        drawCard(graphics, x, y, w, 30, BG_CARD, blendColor(BORDER_BASE, accentOpaque, 0.35f));
        graphics.drawString(this.font, title, x + 8, y + 5, accentOpaque, false);
        graphics.drawString(this.font, capInfo, x + 8, y + 17, TEXT_SECONDARY, false);

        // 3 level pips
        int pipX = x + 150;
        for (int i = 0; i < LanternUpgradeComponent.MAX_LEVEL; i++) {
            boolean filled = i < level;
            drawCard(graphics, pipX + i * 14, y + 10, 10, 10, filled ? accentOpaque : BG_INSET, filled ? 0xFFFFFFFF : BORDER_BASE);
        }

        // Upgrade material icon + inventory count + Upgrade button
        Item mat = LanternGuiController.getUpgradeItem(domainId);
        int owned = countItemInInventory(mat);
        int matX = x + w - 108;
        ItemStack matStack = new ItemStack(mat);
        graphics.renderItem(matStack, matX, y + 7);
        String countStr = "×" + owned;
        graphics.drawString(this.font, countStr, matX + 18, y + 11, owned > 0 ? TEXT_PRIMARY : 0xFFE57373, false);

        boolean max = level >= LanternUpgradeComponent.MAX_LEVEL;
        renderActionPill(graphics, mouseX, mouseY, x + w - 62, y + 5, 54, 20,
                Component.translatable(max ? "gui.etherloom.lantern.btn.maxed" : "gui.etherloom.lantern.btn.upgrade"),
                Component.translatable("gui.etherloom.lantern.tip.upgrade", matStack.getHoverName()),
                max ? 0xFF1F2636 : 0xFF283A5E,
                max ? 0xFF252E42 : 0xFF3E61A3,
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

        int barY = y + 13;
        int btnW = 20;
        int btnH = 14;

        renderActionPill(graphics, mouseX, mouseY, x, barY, btnW, btnH,
                Component.literal("-"), null, 0xFF222C42, 0xFF3A4E78,
                () -> {
                    if (current > min) onChange.accept(current - 1);
                });

        renderActionPill(graphics, mouseX, mouseY, x + w - btnW, barY, btnW, btnH,
                Component.literal("+"), null, 0xFF222C42, 0xFF3A4E78,
                () -> {
                    if (current < max) onChange.accept(current + 1);
                });

        int trackX = x + btnW + 5;
        int trackW = w - btnW * 2 - 10;
        drawCard(graphics, trackX, barY + 3, trackW, 8, BG_INSET, BORDER_BASE);
        float ratio = max <= min ? 1.0f : (float) (current - min) / (float) (max - min);
        int fw = Math.round((trackW - 2) * Mth.clamp(ratio, 0.0f, 1.0f));
        if (fw > 0) {
            graphics.fill(trackX + 1, barY + 4, trackX + 1 + fw, barY + 10, accentOpaque);
        }

        // Click anywhere on the track to jump directly to that value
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
            int baseFill, int hoverFill,
            Runnable onClick
    ) {
        boolean hovered = isInside(mouseX, mouseY, x, y, w, h);
        int fill = hovered ? hoverFill : baseFill;
        int border = hovered ? 0xFFA5C2FF : BORDER_BASE;
        drawPillButton(graphics, x, y, w, h, label, fill, border, TEXT_PRIMARY);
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
        graphics.drawString(this.font, text, panelX + (PANEL_W - tw) / 2, panelY + PANEL_H - 13, (a << 24) | 0xF5D06B, false);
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
            int curRgb = u.customParticleColor() < 0 ? 0xB366FF : u.customParticleColor();
            int rightX = panelX + 14 + 148 + 6;
            int rightW = (PANEL_W - 28) - 148 - 6;
            int sliderW = (rightW - 42) / 3;
            int bx = (draggingColorChannel == 0 ? rightX + 8 : (draggingColorChannel == 1 ? rightX + 12 + sliderW : rightX + 16 + sliderW * 2)) + 9;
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
        if (activeTab == TAB_OVERVIEW && isInside(mouseX, mouseY, panelX + 14, panelY + 100, PANEL_W - 28, 68)) {
            effectsScroll -= scrollY * 14.0;
            return true;
        }
        if (activeTab == TAB_AMETHYST && isInside(mouseX, mouseY, panelX + 14, panelY + 157, PANEL_W - 28, 71)) {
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

    private void drawPillButton(GuiGraphics graphics, int x, int y, int w, int h, Component label, int fill, int border, int textColor) {
        drawCard(graphics, x, y, w, h, fill, border);
        int tw = this.font.width(label);
        graphics.drawString(this.font, label, x + (w - tw) / 2, y + (h - this.font.lineHeight) / 2 + 1, textColor, false);
    }

    private static void drawCard(GuiGraphics graphics, int x, int y, int w, int h, int fill, int border) {
        graphics.fill(x, y, x + w, y + h, fill);
        graphics.fill(x, y, x + w, y + 1, border);
        graphics.fill(x, y + h - 1, x + w, y + h, border);
        graphics.fill(x, y, x + 1, y + h, border);
        graphics.fill(x + w - 1, y, x + w, y + h, border);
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

    private static int darkenRgb(int rgb, float factor) {
        int r = (int) (((rgb >> 16) & 0xFF) * factor);
        int g = (int) (((rgb >> 8) & 0xFF) * factor);
        int b = (int) ((rgb & 0xFF) * factor);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int brightenRgb(int rgb, float amount) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) + 255 * amount));
        int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) + 255 * amount));
        int b = Math.min(255, (int) ((rgb & 0xFF) + 255 * amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private record InteractiveRegion(int x, int y, int w, int h, Runnable onClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record TooltipRequest(ItemStack itemStack, List<Component> lines) {
    }
}
