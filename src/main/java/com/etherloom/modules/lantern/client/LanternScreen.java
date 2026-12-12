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
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Pure standalone clean daylight Lantern Control Screen (extends {@link Screen},
 * never triggers JEI/REI overlays).
 * <p>
 * Visual architecture: soft cool-gray canvas with rounded outer frame, crisp pure-white left
 * sidebar with ice-blue active pill &amp; vertical royal-blue indicator, floating pure-white
 * rounded row cards, smooth animated iOS-style blue toggle switches, circular {@code (i)} info
 * tooltips, slim blue scrollbar, and live rounded search bar for ore filtering.
 */
public class LanternScreen extends Screen {

    private static final int PANEL_W = 388;
    private static final int PANEL_H = 256;
    private static final int TOP_BAR_H = 32;
    private static final int SIDEBAR_W = 94;

    // Clean Daylight Settings Palette
    private static final int COL_TOP_BAR = 0xFFF0F3F8;
    private static final int COL_CANVAS = 0xFFF4F6FA;
    private static final int COL_WHITE = 0xFFFFFFFF;
    private static final int COL_DIVIDER = 0xFFE6EBF3;
    private static final int COL_CARD_BORDER = 0xFFE3E8F2;
    private static final int COL_CARD_SHADOW = 0x181E293B;
    private static final int COL_SOFT_BTN = 0xFFF2F5FA;
    private static final int COL_SOFT_BTN_HOVER = 0xFFE8EEF7;

    private static final int COL_BLUE = 0xFF3478F6;
    private static final int COL_BLUE_HOVER = 0xFF2563EB;
    private static final int COL_BLUE_SOFT = 0xFFEBF3FF;
    private static final int COL_BLUE_TEXT = 0xFF2563EB;
    private static final int COL_SCROLL_THUMB = 0xFF8AB4F8;

    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_TEXT_MUTED = 0xFF8A97AB;

    private static final int COL_SWITCH_OFF = 0xFFCFD6E2;
    private static final int COL_INFO_BADGE = 0xFFC5CDD9;
    private static final int COL_DANGER_TEXT = 0xFFC83737;
    private static final int COL_DANGER_BG_HOVER = 0xFFFEECEC;
    private static final int COL_DANGER_BORDER_HOVER = 0xFFF5B8B8;

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_EFFECTS = 1;
    private static final int TAB_AMETHYST = 2;
    private static final int TAB_BLAZE = 3;
    private static final int TAB_SOUL = 4;

    private static final int[] COLOR_PRESETS = {
            0x8B5CF6, // Amethyst
            0x06B6D4, // Cyan
            0x10B981, // Emerald
            0xEAB308, // Gold
            0xF97316, // Blaze
            0xEF4444, // Redstone
            0x3B82F6, // Lapis
            0x475569  // Slate
    };

    private static final String[] ROMAN = {"I", "I", "II", "III", "IV", "V"};

    private List<ItemStack> equippedLanterns;
    private int selectedIndex;
    private int activeTab = TAB_OVERVIEW;
    private int selectedFuelInvSlot = -1;

    // Smooth animation state
    private float openAnim = 0.0f;
    private boolean closing = false;
    private float tabFade = 1.0f;
    private float displayedFuelRatio = 0.0f;
    private final Map<String, Float> switchAnims = new HashMap<>();
    private long lastFrameNanos = 0L;
    private long lastPollMs = 0L;

    // Scroll & interactive state
    private double contentScroll = 0.0;
    private int contentMaxScroll = 0;
    private boolean draggingScrollbar = false;
    private int scrollbarTrackY = 0;
    private int scrollbarTrackH = 1;
    private int draggingColorChannel = -1;
    private int activeSliderId = -1; // 1=amethystR, 2=blazeR, 3=soulR, 4=soulS

    // Live ore search bar (styled after reference top-right search pill)
    private String oreSearchQuery = "";
    private boolean searchFocused = false;

    private List<OreTrackingHelper.OreOption> oreOptions = List.of();
    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<SliderTrack> sliderTracks = new ArrayList<>();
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
    }

    public void applyServerSync(int newIndex, List<ItemStack> updatedLanterns, String newFeedbackKey) {
        this.equippedLanterns = new ArrayList<>(updatedLanterns);
        if (this.equippedLanterns.isEmpty()) {
            this.onClose();
            return;
        }
        this.selectedIndex = Mth.clamp(newIndex, 0, this.equippedLanterns.size() - 1);
        if (!isSelectedLanternOmni() && activeTab >= TAB_AMETHYST) {
            this.activeTab = TAB_OVERVIEW;
            this.contentScroll = 0.0;
            this.searchFocused = false;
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
        if (targetTab >= TAB_AMETHYST && !isSelectedLanternOmni()) {
            return;
        }
        if (this.activeTab != targetTab) {
            this.activeTab = targetTab;
            this.tabFade = 0.0f;
            this.contentScroll = 0.0;
            this.searchFocused = false;
            this.draggingColorChannel = -1;
            this.activeSliderId = -1;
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
            searchFocused = false;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
        lastFrameNanos = now;

        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 8.0f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 6.0f);
        }
        tabFade = Math.min(1.0f, tabFade + dt * 7.5f);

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
        float lerpFactor = 1.0f - (float) Math.exp(-13.0 * dt);
        displayedFuelRatio = Mth.lerp(lerpFactor, displayedFuelRatio, targetRatio);
        if (Math.abs(displayedFuelRatio - targetRatio) < 0.001f) {
            displayedFuelRatio = targetRatio;
        }

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);

        // Airy light backdrop scrim
        int scrimAlpha = (int) (eased * 86.0f);
        graphics.fill(0, 0, this.width, this.height, (scrimAlpha << 24) | 0x0F172A);

        regions.clear();
        sliderTracks.clear();
        deferredTooltips.clear();

        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W / 2.0f;
        float cy = panelY + PANEL_H / 2.0f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        // Soft multi-layer ambient drop shadow
        fillRoundedRect(graphics, panelX - 5, panelY - 2, PANEL_W + 10, PANEL_H + 10, 12, 0x160F172A);
        fillRoundedRect(graphics, panelX - 2, panelY, PANEL_W + 4, PANEL_H + 5, 11, 0x200F172A);

        // Unified rounded window canvas (cool light gray)
        fillRoundedRect(graphics, panelX, panelY, PANEL_W, PANEL_H, 10, COL_CANVAS);

        // Subtle top chrome strip (rounded top corners)
        fillTopRoundedRect(graphics, panelX, panelY, PANEL_W, TOP_BAR_H, 10, COL_TOP_BAR);

        // Pure white left sidebar (rounded bottom-left corner)
        int sideY = panelY + TOP_BAR_H;
        int sideH = PANEL_H - TOP_BAR_H;
        fillBottomLeftRoundedRect(graphics, panelX, sideY, SIDEBAR_W, sideH, 10, COL_WHITE);

        // Subtle outer border hairline and crisp inner dividers
        graphics.fill(panelX + SIDEBAR_W, sideY, panelX + SIDEBAR_W + 1, panelY + PANEL_H, COL_DIVIDER);
        graphics.fill(panelX, sideY, panelX + PANEL_W, sideY + 1, COL_DIVIDER);

        // Top bar: equipped lantern pill tabs + close button
        renderTopBar(graphics, mouseX, mouseY, fuelData);

        // Left sidebar: vertical nav items + bottom red "清空返还" pill
        renderLeftSidebar(graphics, mouseX, mouseY, lantern, fuelData, upgrades);

        // Right content pane: header + optional search bar + scrollable pure-white floating cards
        renderRightContent(graphics, mouseX, mouseY, dt, lantern, fuelData, upgrades, fuelOpt);

        // Floating toast feedback banner
        renderFeedbackToast(graphics, nowMs);

        graphics.pose().popPose();

        // Render crisp deferred tooltips on top of everything
        if (!deferredTooltips.isEmpty() && !closing) {
            TooltipRequest tip = deferredTooltips.getLast();
            graphics.renderTooltip(this.font, tip.lines(), Optional.empty(), mouseX, mouseY);
        }
    }

    private void renderTopBar(GuiGraphics graphics, int mouseX, int mouseY, LanternFuelComponent fuelData) {
        int tx = panelX + 8;
        int ty = panelY + 5;
        int pillH = 22;

        // Equipped lantern switcher tabs in top-left (like "永爱之刃 | 模组配置" in reference)
        int maxTabAreaRight = panelX + PANEL_W - (fuelData.autoRefuel() ? 86 : 34);
        for (int i = 0; i < equippedLanterns.size(); i++) {
            ItemStack stack = equippedLanterns.get(i);
            boolean active = (i == selectedIndex);
            String label = shortLanternTabName(stack);
            int labelW = this.font.width(label);
            int pillW = Math.min(118, 26 + labelW);
            if (tx + pillW > maxTabAreaRight && i > 0) {
                break;
            }
            boolean hover = isHover(mouseX, mouseY, tx, ty, pillW, pillH);

            if (active) {
                fillRoundedRect(graphics, tx, ty + 1, pillW, pillH, 6, 0x140F172A);
                drawRoundedCard(graphics, tx, ty, pillW, pillH, 6, COL_WHITE, COL_CARD_BORDER);
            } else if (hover) {
                fillRoundedRect(graphics, tx, ty, pillW, pillH, 6, 0xFFE5EAF3);
            }

            // Render crisp 12x12 lantern icon inside tab
            graphics.pose().pushPose();
            graphics.pose().translate(tx + 5, ty + 5, 0);
            graphics.pose().scale(0.75f, 0.75f, 1.0f);
            graphics.renderItem(stack, 0, 0);
            graphics.pose().popPose();

            int textColor = active ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY;
            String trimmed = this.font.plainSubstrByWidth(label, pillW - 24);
            graphics.drawString(this.font, trimmed, tx + 20, ty + 7, textColor, false);

            final int targetIdx = i;
            regions.add(new InteractiveRegion(tx, ty, pillW, pillH, () -> {
                if (this.selectedIndex != targetIdx) {
                    this.selectedIndex = targetIdx;
                    this.selectedFuelInvSlot = -1;
                    this.contentScroll = 0.0;
                    if (!isSelectedLanternOmni() && this.activeTab >= TAB_AMETHYST) {
                        this.activeTab = TAB_OVERVIEW;
                    }
                    this.tabFade = 0.0f;
                    sendControl(LanternGuiController.Action.SYNC_POLL);
                }
            }));

            tx += pillW + 4;
        }

        // Subtle auto-refuel pill badge on top-right when installed
        if (fuelData.autoRefuel()) {
            Component autoComp = Component.translatable("tooltip.etherloom.lantern.compact_auto");
            int badgeW = this.font.width(autoComp) + 12;
            int bx = panelX + PANEL_W - 28 - badgeW;
            int by = panelY + 8;
            drawRoundedCard(graphics, bx, by, badgeW, 16, 8, COL_BLUE_SOFT, 0xFFC5DCFD);
            graphics.drawString(this.font, autoComp, bx + 6, by + 4, COL_BLUE_TEXT, false);
        }

        // Clean circular close button on far top-right
        int closeX = panelX + PANEL_W - 23;
        int closeY = panelY + 8;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, 16, 16);
        fillRoundedRect(graphics, closeX, closeY, 16, 16, 8, closeHover ? COL_DANGER_BG_HOVER : 0xFFE5EAF3);
        graphics.drawCenteredString(this.font, "×", closeX + 8, closeY + 4, closeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);
        regions.add(new InteractiveRegion(closeX, closeY, 16, 16, this::onClose));
    }

    private void renderLeftSidebar(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        int sx = panelX + 6;
        int sy = panelY + TOP_BAR_H + 10;
        int itemW = SIDEBAR_W - 12;
        int itemH = 24;

        boolean isOmni = isSelectedLanternOmni();

        List<NavEntry> navEntries = new ArrayList<>();
        navEntries.add(new NavEntry(TAB_OVERVIEW, Component.translatable("gui.etherloom.lantern.nav.overview"), null));
        navEntries.add(new NavEntry(TAB_EFFECTS, Component.translatable("gui.etherloom.lantern.nav.effects"), null));
        if (isOmni) {
            navEntries.add(new NavEntry(TAB_AMETHYST, Component.translatable("gui.etherloom.lantern.nav.amethyst"), "Lv." + upgrades.amethystLevel()));
            navEntries.add(new NavEntry(TAB_BLAZE, Component.translatable("gui.etherloom.lantern.nav.blaze"), "Lv." + upgrades.blazeLevel()));
            navEntries.add(new NavEntry(TAB_SOUL, Component.translatable("gui.etherloom.lantern.nav.soul"), "Lv." + upgrades.soulLevel()));
        }

        for (NavEntry entry : navEntries) {
            boolean active = (activeTab == entry.tabId);
            boolean hover = isHover(mouseX, mouseY, sx, sy, itemW, itemH);

            if (active) {
                fillRoundedRect(graphics, sx, sy, itemW, itemH, 6, COL_BLUE_SOFT);
                // Signature royal-blue vertical rounded indicator bar on left edge (exact reference style)
                fillRoundedRect(graphics, sx + 2, sy + 5, 2, itemH - 10, 1, COL_BLUE);
            } else if (hover) {
                fillRoundedRect(graphics, sx, sy, itemW, itemH, 6, COL_SOFT_BTN);
            }

            int labelColor = active ? COL_BLUE_TEXT : COL_TEXT_SECONDARY;
            graphics.drawString(this.font, entry.label, sx + 10, sy + 8, labelColor, false);

            if (entry.badge != null) {
                int bw = this.font.width(entry.badge);
                int badgeColor = active ? COL_BLUE_TEXT : COL_TEXT_MUTED;
                graphics.drawString(this.font, entry.badge, sx + itemW - bw - 5, sy + 8, badgeColor, false);
            }

            final int tid = entry.tabId;
            regions.add(new InteractiveRegion(sx, sy, itemW, itemH, () -> switchTab(tid)));
            sy += itemH + 3;
        }

        // Bottom left destructive action button ("清空返还" matching "重置设置" in reference image)
        int btnW = SIDEBAR_W - 14;
        int btnH = 22;
        int btnX = panelX + 7;
        int btnY = panelY + PANEL_H - btnH - 8;
        boolean canClear = fuelData.hasFuel();
        boolean clearHover = isHover(mouseX, mouseY, btnX, btnY, btnW, btnH);

        int bg = !canClear
                ? 0xFFF5F7FA
                : (clearHover ? COL_DANGER_BG_HOVER : COL_SOFT_BTN);
        int border = !canClear
                ? 0xFFECEFF5
                : (clearHover ? COL_DANGER_BORDER_HOVER : COL_DIVIDER);
        int txtCol = !canClear ? COL_TEXT_MUTED : COL_DANGER_TEXT;

        drawRoundedCard(graphics, btnX, btnY, btnW, btnH, 6, bg, border);
        Component clearLabel = Component.translatable("gui.etherloom.lantern.btn.clear");
        graphics.drawCenteredString(this.font, clearLabel, btnX + btnW / 2, btnY + 7, txtCol);

        if (clearHover) {
            queueTooltip(List.of(Component.translatable("gui.etherloom.lantern.tip.clear")));
        }
        regions.add(new InteractiveRegion(btnX, btnY, btnW, btnH, () -> sendControl(LanternGuiController.Action.CLEAR_FUEL)));
    }

    private void renderRightContent(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        int areaX = panelX + SIDEBAR_W + 1;
        int areaY = panelY + TOP_BAR_H + 1;
        int areaW = PANEL_W - SIDEBAR_W - 1;
        int areaH = PANEL_H - TOP_BAR_H - 1;

        int padX = 12;
        int headerY = areaY + 10;

        // Section Heading (bold dark title at top-left of right pane, exact reference style)
        Component sectionTitle = switch (activeTab) {
            case TAB_EFFECTS -> Component.translatable("gui.etherloom.lantern.nav.effects");
            case TAB_AMETHYST -> Component.translatable("gui.etherloom.lantern.nav.amethyst");
            case TAB_BLAZE -> Component.translatable("gui.etherloom.lantern.nav.blaze");
            case TAB_SOUL -> Component.translatable("gui.etherloom.lantern.nav.soul");
            default -> Component.translatable("gui.etherloom.lantern.nav.overview");
        };
        graphics.drawString(this.font, sectionTitle, areaX + padX, headerY + 4, COL_TEXT_PRIMARY, false);

        // Top-right contextual control: search bar on Amethyst tab (matching "Q 搜索配置..."), status pill elsewhere
        if (activeTab == TAB_AMETHYST) {
            renderOreSearchPill(graphics, mouseX, mouseY, areaX + areaW - padX - 118, headerY, 118, 17);
        } else {
            renderLanternStatusPill(graphics, areaX + areaW - padX, headerY + 1, fuelData);
        }

        // Scrollable card viewport
        int viewX = areaX + padX;
        int viewY = headerY + 23;
        int viewW = areaW - padX * 2 - 6; // reserve 6px on right for slim blue scrollbar
        int viewH = (areaY + areaH) - viewY - 8;

        // Scissor transformed to match panel animation cleanly
        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);
        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W / 2.0f;
        float cy = panelY + PANEL_H / 2.0f;

        int sx1 = Math.round(cx + (viewX - 2 - cx) * scale);
        int sy1 = Math.round(cy + liftY + (viewY - 1 - cy) * scale);
        int sx2 = Math.round(cx + (viewX + viewW + 2 - cx) * scale);
        int sy2 = Math.round(cy + liftY + (viewY + viewH + 1 - cy) * scale);

        graphics.enableScissor(sx1, sy1, Math.max(sx1 + 1, sx2), Math.max(sy1 + 1, sy2));

        int startY = viewY - (int) Math.round(contentScroll);
        int endY = switch (activeTab) {
            case TAB_EFFECTS -> renderEffectsTab(graphics, mouseX, mouseY, viewX, startY, viewW, viewY, viewY + viewH, lantern, fuelData, upgrades, fuelOpt);
            case TAB_AMETHYST -> renderAmethystTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            case TAB_BLAZE -> renderBlazeTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            case TAB_SOUL -> renderSoulTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            default -> renderOverviewTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, lantern, fuelData, fuelOpt);
        };

        graphics.disableScissor();

        int totalContentH = Math.max(0, endY - startY);
        this.contentMaxScroll = Math.max(0, totalContentH - viewH);
        this.contentScroll = Mth.clamp(this.contentScroll, 0.0, this.contentMaxScroll);

        // Signature ultra-thin rounded periwinkle-blue scrollbar on far right (exact reference style)
        int sbX = areaX + areaW - 7;
        this.scrollbarTrackY = viewY;
        this.scrollbarTrackH = viewH;
        if (contentMaxScroll > 0) {
            fillRoundedRect(graphics, sbX, viewY, 3, viewH, 1, 0xFFE3EAF4);
            int thumbH = Math.max(22, (int) ((viewH / (float) totalContentH) * viewH));
            int thumbY = viewY + (int) ((contentScroll / contentMaxScroll) * (viewH - thumbH));
            fillRoundedRect(graphics, sbX, thumbY, 3, thumbH, 1, draggingScrollbar ? COL_BLUE : COL_SCROLL_THUMB);
        } else {
            // Subtle decorative hairline accent bar even when short
            fillRoundedRect(graphics, sbX, viewY, 2, Math.min(viewH, 60), 1, 0xFFD8E4F8);
        }
    }

    private void renderOreSearchPill(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, int h) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int border = searchFocused ? COL_BLUE : (hover ? 0xFFB8C7DC : 0xFFD5DDE9);
        drawRoundedCard(graphics, x, y, w, h, 8, COL_WHITE, border);

        // Minimalist magnifying glass glyph (circle + handle)
        int gx = x + 7;
        int gy = y + 5;
        drawCircleOutline(graphics, gx + 2, gy + 2, 2, COL_TEXT_MUTED);
        graphics.fill(gx + 4, gy + 4, gx + 6, gy + 6, COL_TEXT_MUTED);

        int textX = x + 17;
        int textMaxW = w - (oreSearchQuery.isEmpty() ? 22 : 32);
        if (oreSearchQuery.isEmpty() && !searchFocused) {
            Component ph = Component.translatable("gui.etherloom.lantern.search_placeholder");
            graphics.drawString(this.font, ph, textX, y + 5, COL_TEXT_MUTED, false);
        } else {
            String visible = this.font.plainSubstrByWidth(oreSearchQuery, textMaxW);
            graphics.drawString(this.font, visible, textX, y + 5, COL_TEXT_PRIMARY, false);
            if (searchFocused && (System.currentTimeMillis() / 500L) % 2 == 0) {
                int cursorX = textX + this.font.width(visible);
                graphics.fill(cursorX, y + 4, cursorX + 1, y + h - 4, COL_BLUE);
            }
        }

        if (!oreSearchQuery.isEmpty()) {
            int cx = x + w - 13;
            int cy = y + 3;
            boolean cHover = isHover(mouseX, mouseY, cx, cy, 11, 11);
            graphics.drawCenteredString(this.font, "×", cx + 5, cy + 2, cHover ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
            regions.add(new InteractiveRegion(cx, cy, 11, 11, () -> {
                oreSearchQuery = "";
                contentScroll = 0.0;
            }));
        }

        regions.add(new InteractiveRegion(x, y, oreSearchQuery.isEmpty() ? w : w - 14, h, () -> searchFocused = true));
    }

    private void renderLanternStatusPill(GuiGraphics graphics, int rightX, int y, LanternFuelComponent fuelData) {
        Component label;
        int bg;
        int fg;
        if (!fuelData.hasFuel()) {
            label = Component.translatable("tooltip.etherloom.lantern.compact_empty");
            bg = 0xFFE9EEF5;
            fg = COL_TEXT_MUTED;
        } else if (fuelData.enabled()) {
            label = Component.translatable("gui.etherloom.lantern.btn.on");
            bg = COL_BLUE_SOFT;
            fg = COL_BLUE_TEXT;
        } else {
            label = Component.translatable("gui.etherloom.lantern.btn.off");
            bg = 0xFFE9EEF5;
            fg = COL_TEXT_SECONDARY;
        }
        int w = this.font.width(label) + 14;
        fillRoundedRect(graphics, rightX - w, y, w, 15, 7, bg);
        graphics.drawString(this.font, label, rightX - w + 7, y + 4, fg, false);
    }

    // ==================== TAB 0: OVERVIEW & FUEL ====================

    private int renderOverviewTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            Optional<LanternFuelType> fuelOpt
    ) {
        // Card 1: Lantern Power Toggle (exact iOS setting-row card)
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt,
                x, y, w, clipTop, clipBottom,
                "power",
                Component.translatable("gui.etherloom.lantern.row.power"),
                Component.translatable("gui.etherloom.lantern.tip.toggle"),
                fuelData.hasFuel() && fuelData.enabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_POWER)
        );
        y += 6;

        // Card 2: Ambient Idle Particles Toggle (exact iOS setting-row card)
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt,
                x, y, w, clipTop, clipBottom,
                "ambient",
                Component.translatable("gui.etherloom.lantern.row.ambient"),
                Component.translatable("gui.etherloom.lantern.tip.ambient"),
                fuelData.ambientParticles(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES)
        );
        y += 6;

        // Card 3: Fuel Gauge & Controls Card
        int tankH = 66;
        drawFloatingCard(graphics, x, y, w, tankH, 8);

        Component fuelTitle = fuelOpt
                .map(ft -> Component.translatable("gui.etherloom.lantern.fuel_label", ft.displayName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        graphics.drawString(this.font, fuelTitle, x + 11, y + 9, COL_TEXT_PRIMARY, false);

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(Math.max(1, fuelData.maxFuelTicks()));
        String timeStr = DomainLanternItem.formatTicks(fuelData.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        int timeW = this.font.width(timeStr);
        graphics.drawString(this.font, timeStr, x + w - timeW - 11, y + 9, COL_TEXT_SECONDARY, false);

        // Smooth animated pill fuel bar
        int barX = x + 11;
        int barY = y + 24;
        int barW = w - 22;
        int barH = 7;
        fillRoundedRect(graphics, barX, barY, barW, barH, 3, 0xFFEAEEF6);
        int fillW = Math.round(barW * displayedFuelRatio);
        if (fillW >= 4) {
            fillRoundedRect(graphics, barX, barY, fillW, barH, 3, COL_BLUE);
        } else if (fillW > 0) {
            graphics.fill(barX, barY + 1, barX + fillW, barY + barH - 1, COL_BLUE);
        }

        // 4 sleek rounded fuel action buttons inside card
        int btnY = y + 39;
        int btnH = 19;
        int gap = 5;
        int btnW = (barW - gap * 3) / 4;

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.add"),
                Component.translatable("gui.etherloom.lantern.tip.add"),
                PillStyle.SOFT_BLUE,
                () -> sendControl(LanternGuiController.Action.ADD_ONE, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap), btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.fill"),
                Component.translatable("gui.etherloom.lantern.tip.fill"),
                PillStyle.PRIMARY_BLUE,
                () -> sendControl(LanternGuiController.Action.FILL_MAX, selectedFuelInvSlot, ""));

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap) * 2, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.extract"),
                Component.translatable("gui.etherloom.lantern.tip.extract"),
                PillStyle.NEUTRAL,
                () -> sendControl(LanternGuiController.Action.EXTRACT_ONE));

        boolean isOmni = isSelectedLanternOmni();
        Component replaceTip = Component.translatable(
                isOmni ? "gui.etherloom.lantern.tip.replace" : "gui.etherloom.lantern.tip.replace_normal"
        );
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap) * 3, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.replace"),
                replaceTip,
                PillStyle.NEUTRAL_BLUE,
                () -> sendControl(LanternGuiController.Action.REPLACE_FUEL, selectedFuelInvSlot, ""));

        y += tankH + 6;

        // Card 4: Inventory Fuel Picker Card
        List<InvFuelEntry> invFuels = collectInventoryFuels(lantern, fuelOpt);
        if (selectedFuelInvSlot >= 0) {
            boolean stillValid = invFuels.stream().anyMatch(e -> e.invSlot == selectedFuelInvSlot);
            if (!stillValid) {
                selectedFuelInvSlot = invFuels.isEmpty() ? -1 : invFuels.getFirst().invSlot;
            }
        } else if (!invFuels.isEmpty()) {
            selectedFuelInvSlot = invFuels.getFirst().invSlot;
        }

        int slotSize = 24;
        int slotGap = 5;
        int perRow = Math.max(1, (w - 22 + slotGap) / (slotSize + slotGap));
        int rows = invFuels.isEmpty() ? 1 : (int) Math.ceil(invFuels.size() / (double) perRow);
        int invCardH = 28 + rows * (slotSize + slotGap) + 6;
        drawFloatingCard(graphics, x, y, w, invCardH, 8);

        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.inv_fuels"), x + 11, y + 9, COL_TEXT_PRIMARY, false);
        Component invHint = Component.translatable(
                isOmni ? "gui.etherloom.lantern.inv_hint_omni" : "gui.etherloom.lantern.inv_hint_normal"
        );
        int hintW = this.font.width(invHint);
        graphics.drawString(this.font, invHint, x + w - hintW - 11, y + 9, COL_TEXT_MUTED, false);

        if (invFuels.isEmpty()) {
            graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.no_inv_fuel"), x + 11, y + 29, COL_TEXT_MUTED, false);
        } else {
            String currentBoundId = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getBoundFuelId() : "";
            for (int i = 0; i < invFuels.size(); i++) {
                InvFuelEntry entry = invFuels.get(i);
                int col = i % perRow;
                int row = i / perRow;
                int sx = x + 11 + col * (slotSize + slotGap);
                int sy = y + 25 + row * (slotSize + slotGap);

                boolean selected = (entry.invSlot == selectedFuelInvSlot);
                boolean inView = sy + slotSize > clipTop && sy < clipBottom;
                boolean hover = inView && isHover(mouseX, mouseY, sx, sy, slotSize, slotSize);

                int sBg = selected ? COL_BLUE_SOFT : (hover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN);
                int sBorder = selected ? COL_BLUE : (hover ? 0xFFB8C7DC : COL_DIVIDER);
                drawRoundedCard(graphics, sx, sy, slotSize, slotSize, 6, sBg, sBorder);

                graphics.renderItem(entry.stack, sx + 4, sy + 4);
                graphics.renderItemDecorations(this.font, entry.stack, sx + 4, sy + 4);

                // Subtle color indicator dot when a normal fuel would convert the lantern to another type
                Optional<LanternFuelType> entryNormalFuel = isOmni ? Optional.empty() : LanternGuiController.findMatchingNormalFuel(entry.stack);
                boolean switchesType = entryNormalFuel.isPresent() && !entryNormalFuel.get().id().equals(currentBoundId);
                if (switchesType) {
                    fillCircle(graphics, sx + slotSize - 4, sy + 4, 2, 0xFF000000 | entryNormalFuel.get().colorRgb());
                }

                if (hover) {
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack));
                    if (switchesType) {
                        lines.add(Component.translatable(
                                "gui.etherloom.lantern.tip.switch_to_type",
                                entryNormalFuel.get().shortName()
                        ).withStyle(ChatFormatting.AQUA));
                    }
                    queueTooltip(lines);
                }

                if (inView) {
                    final int invSlot = entry.invSlot;
                    regions.add(new InteractiveRegion(sx, sy, slotSize, slotSize, () -> this.selectedFuelInvSlot = invSlot));
                }
            }
        }

        return y + invCardH + 4;
    }

    // ==================== TAB 1: DOMAIN EFFECTS ====================

    private int renderEffectsTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        boolean isOmni = isSelectedLanternOmni();
        List<LanternFuelType> activeDomains = new ArrayList<>();

        if (isOmni) {
            if (fuelData.hasFuel() && !fuelData.activeEffects().isEmpty()) {
                for (String effectId : fuelData.activeEffects()) {
                    LanternFuelRegistry.findById(effectId).ifPresent(activeDomains::add);
                }
            }
        } else {
            fuelOpt.ifPresent(activeDomains::add);
        }

        if (activeDomains.isEmpty()) {
            int cardH = 54;
            drawFloatingCard(graphics, x, y, w, cardH, 8);
            Component emptyHint = Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint");
            List<FormattedCharSequence> lines = this.font.split(emptyHint, w - 24);
            int ly = y + 12;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(this.font, line, x + 12, ly, COL_TEXT_SECONDARY, false);
                ly += 11;
            }
            return y + cardH + 6;
        }

        for (LanternFuelType domain : activeDomains) {
            String statBadge = buildDomainStatSummary(domain, isOmni, upgrades);
            List<FormattedCharSequence> descLines = this.font.split(domain.effectSummary(), w - 24);
            int cardH = 26 + descLines.size() * 11 + 8;

            drawFloatingCard(graphics, x, y, w, cardH, 8);

            // Soft color dot + domain name
            fillCircle(graphics, x + 14, y + 13, 3, 0xFF000000 | domain.colorRgb());
            graphics.drawString(this.font, domain.shortName(), x + 23, y + 9, COL_TEXT_PRIMARY, false);

            // Right-aligned subtle summary pill
            int statW = this.font.width(statBadge) + 12;
            fillRoundedRect(graphics, x + w - statW - 10, y + 7, statW, 13, 6, COL_BLUE_SOFT);
            graphics.drawString(this.font, statBadge, x + w - statW - 4, y + 10, COL_BLUE_TEXT, false);

            int ly = y + 26;
            for (FormattedCharSequence line : descLines) {
                graphics.drawString(this.font, line, x + 12, ly, COL_TEXT_SECONDARY, false);
                ly += 11;
            }
            y += cardH + 6;
        }

        return y;
    }

    // ==================== TAB 2: AMETHYST TUNING (OMNI) ====================

    private int renderAmethystTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        int maxAmethystR = LanternUpgradeComponent.maxAmethystRadius(upgrades.amethystLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_AMETHYST,
                upgrades.amethystLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap", maxAmethystR)
        );
        y += 6;

        // Radius slider + stepper card
        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                1,
                Component.translatable("gui.etherloom.lantern.ctrl.amethyst_radius"),
                Component.translatable("gui.etherloom.lantern.radius", upgrades.amethystRadius()).getString(),
                Component.translatable("gui.etherloom.lantern.ctrl.beam_note"),
                4,
                maxAmethystR,
                upgrades.amethystRadius(),
                val -> sendControl(LanternGuiController.Action.SET_AMETHYST_RADIUS, val, "")
        );
        y += 6;

        // Particle Color Card (iOS toggle for Auto Color + presets & RGB sliders when custom)
        boolean autoColor = upgrades.customParticleColor() < 0;
        int curColor = autoColor ? 0x8B5CF6 : upgrades.customParticleColor();
        int colorCardH = autoColor ? 34 : 104;
        drawFloatingCard(graphics, x, y, w, colorCardH, 8);

        graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ctrl.particle_color"), x + 11, y + 13, COL_TEXT_PRIMARY, false);

        int toggleX = x + w - 41;
        int toggleY = y + 9;
        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, toggleX - 18, y + 11,
                Component.translatable("gui.etherloom.lantern.tip.color_mode"));
        renderIosSwitch(graphics, mouseX, mouseY, dt, clipTop, clipBottom, "auto_color", toggleX, toggleY, !autoColor,
                () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR,
                        autoColor ? 0x8B5CF6 : LanternUpgradeComponent.AUTO_PARTICLE_COLOR, ""));

        if (!autoColor) {
            // Color swatch + 8 circular preset dots
            int py = y + 36;
            fillRoundedRect(graphics, x + 11, py, 24, 14, 7, 0xFF000000 | curColor);
            drawRoundedOutline(graphics, x + 11, py, 24, 14, 7, COL_CARD_BORDER);

            int dotX = x + 44;
            for (int preset : COLOR_PRESETS) {
                boolean selected = (preset == curColor);
                boolean inView = py + 14 > clipTop && py < clipBottom;
                boolean hover = inView && isHover(mouseX, mouseY, dotX, py, 14, 14);
                if (selected || hover) {
                    fillCircle(graphics, dotX + 7, py + 7, 7, selected ? COL_BLUE : 0xFFC5D5EE);
                }
                fillCircle(graphics, dotX + 7, py + 7, 5, 0xFF000000 | preset);
                if (inView) {
                    final int col = preset;
                    regions.add(new InteractiveRegion(dotX, py, 14, 14,
                            () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, col, "")));
                }
                dotX += 18;
            }

            // R / G / B smooth interactive pill sliders
            int r = (curColor >> 16) & 0xFF;
            int g = (curColor >> 8) & 0xFF;
            int b = curColor & 0xFF;
            int slX = x + 28;
            int slW = w - 66;
            renderRgbSlider(graphics, mouseX, mouseY, clipTop, clipBottom, 0, "R", r, x + 11, y + 57, slX, slW, 0xFFEF4444, curColor);
            renderRgbSlider(graphics, mouseX, mouseY, clipTop, clipBottom, 1, "G", g, x + 11, y + 71, slX, slW, 0xFF10B981, curColor);
            renderRgbSlider(graphics, mouseX, mouseY, clipTop, clipBottom, 2, "B", b, x + 11, y + 85, slX, slW, 0xFF3B82F6, curColor);
        }
        y += colorCardH + 6;

        // Ore Tracking Card (filtered live by top-right search bar!)
        List<String> tracked = upgrades.trackedOres();
        List<OreTrackingHelper.OreOption> filteredOres = filterOreOptions();

        int cols = 2;
        int chipGap = 5;
        int chipW = (w - 22 - chipGap) / cols;
        int chipH = 20;
        int oreRows = filteredOres.isEmpty() ? 1 : (int) Math.ceil(filteredOres.size() / (double) cols);
        int oreCardH = 30 + oreRows * (chipH + 4) + 6;
        drawFloatingCard(graphics, x, y, w, oreCardH, 8);

        Component oreHeader = tracked.isEmpty()
                ? Component.translatable("gui.etherloom.lantern.ores.header_all", oreOptions.size())
                : Component.translatable("gui.etherloom.lantern.ores.header_selected", tracked.size());
        graphics.drawString(this.font, oreHeader, x + 11, y + 10, COL_TEXT_PRIMARY, false);

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - 66, y + 6, 56, 16,
                Component.translatable("gui.etherloom.lantern.ores.all_btn"),
                Component.translatable("gui.etherloom.lantern.tip.ores_all"),
                tracked.isEmpty() ? PillStyle.PRIMARY_BLUE : PillStyle.SOFT_BLUE,
                () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, ""));

        if (filteredOres.isEmpty()) {
            graphics.drawString(this.font, Component.translatable("gui.etherloom.lantern.ores.no_match"), x + 11, y + 32, COL_TEXT_MUTED, false);
        } else {
            for (int i = 0; i < filteredOres.size(); i++) {
                OreTrackingHelper.OreOption opt = filteredOres.get(i);
                int col = i % cols;
                int row = i / cols;
                int ox = x + 11 + col * (chipW + chipGap);
                int oy = y + 28 + row * (chipH + 4);
                boolean inView = oy + chipH > clipTop && oy < clipBottom;
                if (!inView) {
                    continue;
                }

                boolean selected = tracked.contains(opt.key());
                boolean hover = isHover(mouseX, mouseY, ox, oy, chipW, chipH);

                int cBg = selected ? COL_BLUE_SOFT : (hover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN);
                int cBorder = selected ? COL_BLUE : (hover ? 0xFFB8C7DC : COL_DIVIDER);
                drawRoundedCard(graphics, ox, oy, chipW, chipH, 6, cBg, cBorder);

                graphics.pose().pushPose();
                graphics.pose().translate(ox + 4, oy + 3, 0);
                graphics.pose().scale(0.82f, 0.82f, 1.0f);
                graphics.renderItem(opt.icon(), 0, 0);
                graphics.pose().popPose();

                String trimmed = this.font.plainSubstrByWidth(opt.displayName().getString(), chipW - 34);
                graphics.drawString(this.font, trimmed, ox + 20, oy + 6, selected ? COL_BLUE_TEXT : COL_TEXT_PRIMARY, false);

                if (selected) {
                    fillCircle(graphics, ox + chipW - 8, oy + chipH / 2, 3, COL_BLUE);
                }

                if (hover) {
                    queueTooltip(List.of(opt.displayName(), Component.literal(opt.key()).withStyle(ChatFormatting.GRAY)));
                }
                final String key = opt.key();
                regions.add(new InteractiveRegion(ox, oy, chipW, chipH,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, key)));
            }
        }

        return y + oreCardH + 4;
    }

    // ==================== TAB 3: BLAZE TUNING (OMNI) ====================

    private int renderBlazeTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        int maxBlazeR = LanternUpgradeComponent.maxBlazeRadius(upgrades.blazeLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_BLAZE,
                upgrades.blazeLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap", maxBlazeR)
        );
        y += 6;

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                2,
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_radius"),
                Component.translatable("gui.etherloom.lantern.radius", upgrades.blazeRadius()).getString(),
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_desc"),
                2,
                maxBlazeR,
                upgrades.blazeRadius(),
                val -> sendControl(LanternGuiController.Action.SET_BLAZE_RADIUS, val, "")
        );
        y += 6;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt,
                x, y, w, clipTop, clipBottom,
                "blaze_drop",
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_title"),
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_desc"),
                upgrades.blazeDropString(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_BLAZE_DROP_STRING)
        );

        return y + 6;
    }

    // ==================== TAB 4: SOUL TUNING (OMNI) ====================

    private int renderSoulTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        int maxSoulR = LanternUpgradeComponent.maxSoulRadius(upgrades.soulLevel());
        int maxSoulS = LanternUpgradeComponent.maxSoulStrength(upgrades.soulLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_SOUL,
                upgrades.soulLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_cap",
                        maxSoulR, ROMAN[Mth.clamp(maxSoulS, 1, 5)])
        );
        y += 6;

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                3,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius"),
                Component.translatable("gui.etherloom.lantern.radius", upgrades.soulRadius()).getString(),
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius_desc"),
                4,
                maxSoulR,
                upgrades.soulRadius(),
                val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, "")
        );
        y += 6;

        String tierLabel = Component.translatable(
                "gui.etherloom.lantern.stat.slow_tier",
                ROMAN[Mth.clamp(upgrades.soulStrength(), 1, 5)]
        ).getString();
        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                4,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength"),
                tierLabel,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength_desc"),
                1,
                maxSoulS,
                upgrades.soulStrength(),
                val -> sendControl(LanternGuiController.Action.SET_SOUL_STRENGTH, val, "")
        );

        return y + 6;
    }

    // ==================== REUSABLE REFERENCE-STYLE WIDGETS ====================

    /**
     * Floating white rounded row card with crisp title on the left, circular {@code (i)} info
     * tooltip badge and animated iOS blue toggle switch on the right (1:1 reference style).
     */
    private int renderToggleSettingRow(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int x,
            int y,
            int w,
            int clipTop,
            int clipBottom,
            String switchKey,
            Component title,
            Component infoTooltip,
            boolean state,
            Runnable onToggle
    ) {
        int h = 34;
        drawFloatingCard(graphics, x, y, w, h, 8);
        graphics.drawString(this.font, title, x + 12, y + 13, COL_TEXT_PRIMARY, false);

        int toggleX = x + w - 42;
        int toggleY = y + 9;
        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, toggleX - 18, y + 11, infoTooltip);
        renderIosSwitch(graphics, mouseX, mouseY, dt, clipTop, clipBottom, switchKey, toggleX, toggleY, state, onToggle);

        return y + h;
    }

    /**
     * Floating white rounded row card with interactive pill slider and +/- micro steppers.
     */
    private int renderSliderSettingRow(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int clipTop,
            int clipBottom,
            int x,
            int y,
            int w,
            int sliderId,
            Component title,
            String valueText,
            Component infoTooltip,
            int minVal,
            int maxVal,
            int currentVal,
            java.util.function.IntConsumer onValueChange
    ) {
        int h = 50;
        drawFloatingCard(graphics, x, y, w, h, 8);

        graphics.drawString(this.font, title, x + 12, y + 9, COL_TEXT_PRIMARY, false);

        int valW = this.font.width(valueText) + 12;
        int valX = x + w - valW - 11;
        fillRoundedRect(graphics, valX, y + 6, valW, 14, 7, COL_BLUE_SOFT);
        graphics.drawString(this.font, valueText, valX + 6, y + 9, COL_BLUE_TEXT, false);

        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, valX - 16, y + 7, infoTooltip);

        // Stepper buttons & interactive pill slider
        int rowY = y + 27;
        int minusX = x + 11;
        int plusX = x + w - 27;
        int trackX = minusX + 22;
        int trackW = plusX - trackX - 6;

        boolean canDec = currentVal > minVal;
        boolean canInc = currentVal < maxVal;
        boolean inView = rowY + 16 > clipTop && rowY < clipBottom;

        drawMiniStepBtn(graphics, mouseX, mouseY, inView, minusX, rowY, "-", canDec,
                () -> onValueChange.accept(Math.max(minVal, currentVal - 1)));
        drawMiniStepBtn(graphics, mouseX, mouseY, inView, plusX, rowY, "+", canInc,
                () -> onValueChange.accept(Math.min(maxVal, currentVal + 1)));

        int trackY = rowY + 5;
        fillRoundedRect(graphics, trackX, trackY, trackW, 6, 3, 0xFFE5EAF3);
        float ratio = maxVal > minVal ? (currentVal - minVal) / (float) (maxVal - minVal) : 1.0f;
        int fillW = Math.round(trackW * ratio);
        if (fillW >= 4) {
            fillRoundedRect(graphics, trackX, trackY, fillW, 6, 3, COL_BLUE);
        }
        int knobCx = trackX + Mth.clamp(fillW, 4, trackW - 4);
        fillCircle(graphics, knobCx, trackY + 3, 6, COL_BLUE);
        fillCircle(graphics, knobCx, trackY + 3, 4, COL_WHITE);

        if (inView && maxVal > minVal) {
            sliderTracks.add(new SliderTrack(sliderId, trackX, rowY, trackW, 16, minVal, maxVal, onValueChange));
        }

        return y + h;
    }

    private int renderUpgradeCard(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int clipTop,
            int clipBottom,
            int x,
            int y,
            int w,
            int domainId,
            int level,
            Component title,
            Component capText
    ) {
        int h = 44;
        drawFloatingCard(graphics, x, y, w, h, 8);

        Item matItem = LanternGuiController.getUpgradeItem(domainId);
        ItemStack matStack = new ItemStack(matItem);
        int owned = countClientInventory(matItem);
        int cost = LanternGuiController.getUpgradeCost(level);
        boolean maxed = level >= LanternUpgradeComponent.MAX_LEVEL;
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.getAbilities().instabuild;
        boolean canUpgrade = !maxed && (creative || owned >= cost);

        // Soft rounded icon tile
        drawRoundedCard(graphics, x + 10, y + 10, 24, 24, 6, COL_BLUE_SOFT, 0xFFD2E3FD);
        graphics.renderItem(matStack, x + 14, y + 14);

        String header = title.getString() + "  Lv." + level + "/" + LanternUpgradeComponent.MAX_LEVEL;
        graphics.drawString(this.font, header, x + 40, y + 10, COL_TEXT_PRIMARY, false);
        graphics.drawString(this.font, capText, x + 40, y + 24, COL_TEXT_SECONDARY, false);

        int btnW = 54;
        int btnH = 20;
        int btnX = x + w - btnW - 10;
        int btnY = y + 12;

        if (!maxed) {
            String countStr = owned + "/" + cost;
            int cw = this.font.width(countStr);
            int cCol = canUpgrade ? COL_BLUE_TEXT : COL_DANGER_TEXT;
            graphics.drawString(this.font, countStr, btnX - cw - 7, y + 18, cCol, false);
        }

        Component btnLabel = maxed
                ? Component.translatable("gui.etherloom.lantern.btn.maxed")
                : Component.translatable("gui.etherloom.lantern.btn.upgrade");
        Component btnTip = maxed
                ? Component.translatable("gui.etherloom.lantern.feedback.max_level")
                : Component.translatable("gui.etherloom.lantern.tip.upgrade_cost", cost, matStack.getHoverName(), level + 1);

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, btnX, btnY, btnW, btnH,
                btnLabel, btnTip,
                maxed ? PillStyle.DISABLED : (canUpgrade ? PillStyle.PRIMARY_BLUE : PillStyle.NEUTRAL),
                () -> sendControl(LanternGuiController.Action.UPGRADE_DOMAIN, domainId, ""));

        return y + h;
    }

    /**
     * Exact iOS-style animated toggle switch matching the reference screenshot:
     * 30x16 rounded pill track (#CFD6E2 OFF -> #3478F6 ON) + sliding white circular knob.
     */
    private void renderIosSwitch(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            int clipTop,
            int clipBottom,
            String key,
            int x,
            int y,
            boolean isOn,
            Runnable onClick
    ) {
        int sw = 30;
        int sh = 16;
        float target = isOn ? 1.0f : 0.0f;
        float current = switchAnims.getOrDefault(key, target);
        float speed = 1.0f - (float) Math.exp(-16.0 * dt);
        current = Mth.lerp(speed, current, target);
        if (Math.abs(current - target) < 0.005f) {
            current = target;
        }
        switchAnims.put(key, current);

        int trackColor = blendColor(COL_SWITCH_OFF, COL_BLUE, current);
        fillRoundedRect(graphics, x, y, sw, sh, 8, trackColor);

        // Sliding white circular knob with delicate drop shadow
        int knobCx = Math.round(Mth.lerp(current, x + 8.0f, x + sw - 8.0f));
        int knobCy = y + sh / 2;
        fillCircle(graphics, knobCx, knobCy + 1, 6, 0x260F172A);
        fillCircle(graphics, knobCx, knobCy, 6, COL_WHITE);

        boolean inView = y + sh > clipTop && y < clipBottom;
        if (inView) {
            regions.add(new InteractiveRegion(x, y, sw, sh, onClick));
        }
    }

    /**
     * Circular {@code (i)} info icon matching the reference screenshot's subtle gray info dot.
     */
    private void renderInfoBadge(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int clipTop,
            int clipBottom,
            int x,
            int y,
            Component tooltip
    ) {
        boolean inView = y + 12 > clipTop && y < clipBottom;
        boolean hover = inView && isHover(mouseX, mouseY, x, y, 12, 12);
        fillCircle(graphics, x + 6, y + 6, 6, hover ? COL_BLUE : COL_INFO_BADGE);
        graphics.drawCenteredString(this.font, "i", x + 6, y + 2, COL_WHITE);
        if (hover && tooltip != null) {
            queueTooltip(List.of(tooltip));
        }
    }

    private void drawMiniStepBtn(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            boolean inView,
            int x,
            int y,
            String symbol,
            boolean enabled,
            Runnable onClick
    ) {
        boolean hover = inView && enabled && isHover(mouseX, mouseY, x, y, 16, 16);
        int bg = !enabled ? 0xFFF5F7FA : (hover ? COL_BLUE_SOFT : COL_SOFT_BTN);
        int border = !enabled ? 0xFFECEFF5 : (hover ? COL_BLUE : COL_DIVIDER);
        int fg = !enabled ? COL_TEXT_MUTED : (hover ? COL_BLUE_TEXT : COL_TEXT_PRIMARY);
        drawRoundedCard(graphics, x, y, 16, 16, 5, bg, border);
        graphics.drawCenteredString(this.font, symbol, x + 8, y + 4, fg);
        if (inView && enabled) {
            regions.add(new InteractiveRegion(x, y, 16, 16, onClick));
        }
    }

    private void renderRgbSlider(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int clipTop,
            int clipBottom,
            int channel,
            String label,
            int value,
            int labelX,
            int y,
            int sliderX,
            int sliderW,
            int barColor,
            int curColor
    ) {
        graphics.drawString(this.font, label, labelX, y + 2, COL_TEXT_SECONDARY, false);
        fillRoundedRect(graphics, sliderX, y + 3, sliderW, 5, 2, 0xFFE5EAF3);
        int fillW = Math.round((value / 255.0f) * sliderW);
        if (fillW >= 4) {
            fillRoundedRect(graphics, sliderX, y + 3, fillW, 5, 2, barColor);
        }
        int knobX = sliderX + Mth.clamp(fillW, 3, sliderW - 3);
        fillCircle(graphics, knobX, y + 5, 4, barColor);
        fillCircle(graphics, knobX, y + 5, 2, COL_WHITE);
        graphics.drawString(this.font, String.valueOf(value), sliderX + sliderW + 6, y + 2, COL_TEXT_MUTED, false);

        boolean inView = y + 11 > clipTop && y < clipBottom;
        if (inView) {
            regions.add(new InteractiveRegion(sliderX - 3, y, sliderW + 6, 11, () -> {
                draggingColorChannel = channel;
                applyColorDrag(channel, mouseX, sliderX, sliderW, curColor);
            }));
        }
    }

    private void applyColorDrag(int channel, double mouseX, int sliderX, int sliderW, int curColor) {
        int val = Mth.clamp((int) Math.round(((mouseX - sliderX) / (double) sliderW) * 255.0), 0, 255);
        int r = (curColor >> 16) & 0xFF;
        int g = (curColor >> 8) & 0xFF;
        int b = curColor & 0xFF;
        if (channel == 0) r = val;
        else if (channel == 1) g = val;
        else if (channel == 2) b = val;
        sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, (r << 16) | (g << 8) | b, "");
    }

    private enum PillStyle {
        PRIMARY_BLUE, SOFT_BLUE, NEUTRAL, NEUTRAL_BLUE, DISABLED
    }

    private void renderActionPill(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            int clipTop,
            int clipBottom,
            int x,
            int y,
            int w,
            int h,
            Component label,
            Component tooltip,
            PillStyle style,
            Runnable onClick
    ) {
        boolean inView = y + h > clipTop && y < clipBottom;
        boolean hover = inView && isHover(mouseX, mouseY, x, y, w, h);

        int bg;
        int border;
        int fg;
        switch (style) {
            case PRIMARY_BLUE -> {
                bg = hover ? COL_BLUE_HOVER : COL_BLUE;
                border = bg;
                fg = COL_WHITE;
            }
            case SOFT_BLUE -> {
                bg = hover ? 0xFFDCEBFF : COL_BLUE_SOFT;
                border = hover ? 0xFFAECDFC : 0xFFD3E4FE;
                fg = COL_BLUE_TEXT;
            }
            case NEUTRAL_BLUE -> {
                bg = hover ? COL_BLUE_SOFT : COL_SOFT_BTN;
                border = hover ? 0xFFB5D1FC : COL_DIVIDER;
                fg = COL_BLUE_TEXT;
            }
            case DISABLED -> {
                bg = 0xFFF4F6FA;
                border = 0xFFEAEEF5;
                fg = COL_TEXT_MUTED;
            }
            default -> {
                bg = hover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN;
                border = hover ? 0xFFC5D2E3 : COL_DIVIDER;
                fg = COL_TEXT_PRIMARY;
            }
        }

        drawRoundedCard(graphics, x, y, w, h, 6, bg, border);
        graphics.drawCenteredString(this.font, label, x + w / 2, y + (h - 8) / 2, fg);

        if (hover && tooltip != null) {
            queueTooltip(List.of(tooltip));
        }
        if (inView && style != PillStyle.DISABLED) {
            regions.add(new InteractiveRegion(x, y, w, h, onClick));
        }
    }

    private void renderFeedbackToast(GuiGraphics graphics, long nowMs) {
        if (feedbackKey.isEmpty()) {
            return;
        }
        long age = nowMs - feedbackTimeMs;
        if (age > 2800L) {
            feedbackKey = "";
            return;
        }
        float alpha = age > 2200L ? 1.0f - (age - 2200L) / 600.0f : 1.0f;
        int a = Mth.clamp((int) (alpha * 245.0f), 0, 245);
        if (a <= 10) {
            return;
        }

        Component msg = Component.translatable(feedbackKey);
        int tw = this.font.width(msg) + 20;
        int th = 18;
        int tx = panelX + SIDEBAR_W + ((PANEL_W - SIDEBAR_W) - tw) / 2;
        int ty = panelY + PANEL_H - th - 10;

        int shadowCol = ((a / 6) << 24) | 0x0F172A;
        int bgCol = (a << 24) | 0x1E293B;
        int txtCol = (a << 24) | 0xFFFFFF;
        fillRoundedRect(graphics, tx, ty + 1, tw, th, 9, shadowCol);
        fillRoundedRect(graphics, tx, ty, tw, th, 9, bgCol);
        graphics.drawCenteredString(this.font, msg, tx + tw / 2, ty + 5, txtCol);
    }

    // ==================== INPUT HANDLING ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || closing) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // Unfocus search box if clicking outside search region (search click handler re-focuses it)
        boolean wasSearchFocused = this.searchFocused;
        this.searchFocused = false;

        // Check slim scrollbar drag
        int sbX = panelX + PANEL_W - 10;
        if (contentMaxScroll > 0 && mouseX >= sbX && mouseX <= panelX + PANEL_W
                && mouseY >= scrollbarTrackY && mouseY <= scrollbarTrackY + scrollbarTrackH) {
            draggingScrollbar = true;
            updateScrollbarFromMouse(mouseY);
            return true;
        }

        // Check slider tracks first
        for (SliderTrack track : sliderTracks) {
            if (mouseX >= track.x - 4 && mouseX <= track.x + track.w + 4
                    && mouseY >= track.y && mouseY <= track.y + track.h) {
                activeSliderId = track.id;
                applySliderTrack(track, mouseX);
                return true;
            }
        }

        // Check interactive regions in reverse order (topmost first)
        for (int i = regions.size() - 1; i >= 0; i--) {
            InteractiveRegion r = regions.get(i);
            if (mouseX >= r.x && mouseX < r.x + r.w && mouseY >= r.y && mouseY < r.y + r.h) {
                r.action.run();
                return true;
            }
        }

        // Clicking outside panel closes smoothly (unless user was just dismissing search focus)
        if (mouseX < panelX || mouseX > panelX + PANEL_W || mouseY < panelY || mouseY > panelY + PANEL_H) {
            if (!wasSearchFocused) {
                this.onClose();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0) {
            if (draggingScrollbar && contentMaxScroll > 0) {
                updateScrollbarFromMouse(mouseY);
                return true;
            }
            if (activeSliderId >= 0) {
                for (SliderTrack track : sliderTracks) {
                    if (track.id == activeSliderId) {
                        applySliderTrack(track, mouseX);
                        return true;
                    }
                }
            }
            if (draggingColorChannel >= 0 && activeTab == TAB_AMETHYST) {
                LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(currentLantern());
                int curColor = u.customParticleColor() < 0 ? 0x8B5CF6 : u.customParticleColor();
                int viewX = panelX + SIDEBAR_W + 13;
                int viewW = PANEL_W - SIDEBAR_W - 31;
                applyColorDrag(draggingColorChannel, mouseX, viewX + 28, viewW - 66, curColor);
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        activeSliderId = -1;
        draggingColorChannel = -1;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (contentMaxScroll > 0
                && mouseX >= panelX + SIDEBAR_W && mouseX <= panelX + PANEL_W
                && mouseY >= panelY + TOP_BAR_H && mouseY <= panelY + PANEL_H) {
            contentScroll = Mth.clamp(contentScroll - scrollY * 18.0, 0.0, contentMaxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchFocused && activeTab == TAB_AMETHYST && codePoint >= 32 && oreSearchQuery.length() < 28) {
            oreSearchQuery += codePoint;
            contentScroll = 0.0;
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchFocused && activeTab == TAB_AMETHYST) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                searchFocused = false;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                if (!oreSearchQuery.isEmpty()) {
                    oreSearchQuery = oreSearchQuery.substring(0, oreSearchQuery.length() - 1);
                    contentScroll = 0.0;
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
                return true;
            }
            // Swallow normal keys so movement / inventory keybinds don't close screen while typing
            return true;
        }

        if (LanternClientSetup.OPEN_LANTERN_GUI_KEY.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void updateScrollbarFromMouse(double mouseY) {
        float ratio = Mth.clamp((float) ((mouseY - scrollbarTrackY) / (double) Math.max(1, scrollbarTrackH)), 0.0f, 1.0f);
        contentScroll = ratio * contentMaxScroll;
    }

    private void applySliderTrack(SliderTrack track, double mouseX) {
        float ratio = Mth.clamp((float) ((mouseX - track.x) / (double) Math.max(1, track.w)), 0.0f, 1.0f);
        int value = track.min + Math.round(ratio * (track.max - track.min));
        track.onValueChange.accept(Mth.clamp(value, track.min, track.max));
    }

    // ==================== HELPERS ====================

    private List<OreTrackingHelper.OreOption> filterOreOptions() {
        if (oreSearchQuery.isBlank()) {
            return oreOptions;
        }
        String needle = oreSearchQuery.trim().toLowerCase(Locale.ROOT);
        List<OreTrackingHelper.OreOption> result = new ArrayList<>();
        for (OreTrackingHelper.OreOption opt : oreOptions) {
            if (opt.displayName().getString().toLowerCase(Locale.ROOT).contains(needle)
                    || opt.key().toLowerCase(Locale.ROOT).contains(needle)) {
                result.add(opt);
            }
        }
        return result;
    }

    private String shortLanternTabName(ItemStack stack) {
        if (stack.getItem() instanceof DomainLanternItem dl) {
            return dl.getBoundFuelType()
                    .map(ft -> Component.translatable("gui.etherloom.lantern.tab_prefix", ft.shortName()).getString())
                    .orElse(stack.getHoverName().getString());
        }
        return stack.getHoverName().getString();
    }

    private String buildDomainStatSummary(LanternFuelType domain, boolean isOmni, LanternUpgradeComponent upgrades) {
        return switch (domain.id()) {
            case "amethyst" -> {
                int r = isOmni ? upgrades.amethystRadius() : (int) Math.round(domain.domainRadius());
                String oreMode = (isOmni && !upgrades.trackedOres().isEmpty())
                        ? Component.translatable("gui.etherloom.lantern.stat.ores_filtered", upgrades.trackedOres().size()).getString()
                        : Component.translatable("gui.etherloom.lantern.stat.ores_all").getString();
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + oreMode;
            }
            case "blaze" -> {
                int r = isOmni ? upgrades.blazeRadius() : (int) Math.round(domain.domainRadius());
                String drop = Component.translatable(
                        (isOmni && upgrades.blazeDropString())
                                ? "gui.etherloom.lantern.stat.drop_on"
                                : "gui.etherloom.lantern.stat.drop_off"
                ).getString();
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + drop;
            }
            case "soul" -> {
                int r = isOmni ? upgrades.soulRadius() : (int) Math.round(domain.domainRadius());
                int str = isOmni ? upgrades.soulStrength() : 2;
                String tier = Component.translatable("gui.etherloom.lantern.stat.slow_tier", ROMAN[Mth.clamp(str, 1, 5)]).getString();
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + tier;
            }
            default -> Component.translatable("gui.etherloom.lantern.radius", (int) Math.round(domain.domainRadius())).getString();
        };
    }

    private List<InvFuelEntry> collectInventoryFuels(ItemStack lantern, Optional<LanternFuelType> fuelOpt) {
        List<InvFuelEntry> list = new ArrayList<>();
        if (fuelOpt.isEmpty() || !(lantern.getItem() instanceof DomainLanternItem lanternItem)) {
            return list;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return list;
        }
        Inventory inv = mc.player.getInventory();
        LanternFuelType fuelType = fuelOpt.get();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && LanternGuiController.isStrictlyCompatibleFuel(stack, lanternItem, fuelType)) {
                list.add(new InvFuelEntry(i, stack));
            }
        }
        return list;
    }

    private int countClientInventory(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        Inventory inv = mc.player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(item) && !stack.isEmpty()) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private void queueTooltip(List<Component> lines) {
        deferredTooltips.add(new TooltipRequest(lines));
    }

    private static boolean isHover(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    // ==================== ANTI-ALIASED ROUNDED GEOMETRY PRIMITIVES ====================

    private static void drawFloatingCard(GuiGraphics g, int x, int y, int w, int h, int radius) {
        // Subtle floating drop shadow underneath each white card (exact reference feel)
        fillRoundedRect(g, x, y + 1, w, h, radius, COL_CARD_SHADOW);
        drawRoundedCard(g, x, y, w, h, radius, COL_WHITE, COL_CARD_BORDER);
    }

    private static void drawRoundedCard(GuiGraphics g, int x, int y, int w, int h, int radius, int fillColor, int borderColor) {
        if (w <= 2 || h <= 2) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        fillRoundedRect(g, x, y, w, h, r, borderColor);
        fillRoundedRect(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fillColor);
    }

    private static void drawRoundedOutline(GuiGraphics g, int x, int y, int w, int h, int radius, int borderColor) {
        if (w <= 2 || h <= 2) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        g.fill(x + r, y, x + w - r, y + 1, borderColor);
        g.fill(x + r, y + h - 1, x + w - r, y + h, borderColor);
        g.fill(x, y + r, x + 1, y + h - r, borderColor);
        g.fill(x + w - 1, y + r, x + w, y + h - r, borderColor);
    }

    /**
     * Sub-pixel anti-aliased rounded rectangle using fractional-alpha corner edge pixels
     * for silky-smooth macOS / iOS style curves without custom shaders.
     */
    private static void fillRoundedRect(GuiGraphics g, int x, int y, int w, int h, int radius, int argb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 0) {
            g.fill(x, y, x + w, y + h, argb);
            return;
        }
        int baseAlpha = (argb >>> 24) & 0xFF;
        int rgb = argb & 0x00FFFFFF;

        // Solid middle band
        if (h > r * 2) {
            g.fill(x, y + r, x + w, y + h - r, argb);
        }

        // Top & bottom rounded corner rows with 1px smooth anti-aliasing
        for (int dy = 0; dy < r; dy++) {
            double distY = r - dy - 0.5;
            double exactInset = r - Math.sqrt(Math.max(0.0, r * r - distY * distY));
            int solidInset = (int) Math.ceil(exactInset);
            double edgeCoverage = solidInset - exactInset;

            int topRowY = y + dy;
            int botRowY = y + h - 1 - dy;
            int leftSolid = x + solidInset;
            int rightSolid = x + w - solidInset;

            if (rightSolid > leftSolid) {
                g.fill(leftSolid, topRowY, rightSolid, topRowY + 1, argb);
                if (botRowY != topRowY) {
                    g.fill(leftSolid, botRowY, rightSolid, botRowY + 1, argb);
                }
            }

            if (edgeCoverage > 0.05 && solidInset > 0) {
                int edgeAlpha = Mth.clamp((int) Math.round(baseAlpha * edgeCoverage), 0, 255);
                int edgeCol = (edgeAlpha << 24) | rgb;
                g.fill(leftSolid - 1, topRowY, leftSolid, topRowY + 1, edgeCol);
                g.fill(rightSolid, topRowY, rightSolid + 1, topRowY + 1, edgeCol);
                if (botRowY != topRowY) {
                    g.fill(leftSolid - 1, botRowY, leftSolid, botRowY + 1, edgeCol);
                    g.fill(rightSolid, botRowY, rightSolid + 1, botRowY + 1, edgeCol);
                }
            }
        }
    }

    private static void fillTopRoundedRect(GuiGraphics g, int x, int y, int w, int h, int radius, int argb) {
        int r = Math.min(radius, Math.min(w / 2, h));
        if (h > r) {
            g.fill(x, y + r, x + w, y + h, argb);
        }
        int baseAlpha = (argb >>> 24) & 0xFF;
        int rgb = argb & 0x00FFFFFF;
        for (int dy = 0; dy < r; dy++) {
            double distY = r - dy - 0.5;
            double exactInset = r - Math.sqrt(Math.max(0.0, r * r - distY * distY));
            int solidInset = (int) Math.ceil(exactInset);
            double edgeCoverage = solidInset - exactInset;
            int rowY = y + dy;
            int leftSolid = x + solidInset;
            int rightSolid = x + w - solidInset;
            if (rightSolid > leftSolid) {
                g.fill(leftSolid, rowY, rightSolid, rowY + 1, argb);
            }
            if (edgeCoverage > 0.05 && solidInset > 0) {
                int edgeCol = (Mth.clamp((int) Math.round(baseAlpha * edgeCoverage), 0, 255) << 24) | rgb;
                g.fill(leftSolid - 1, rowY, leftSolid, rowY + 1, edgeCol);
                g.fill(rightSolid, rowY, rightSolid + 1, rowY + 1, edgeCol);
            }
        }
    }

    private static void fillBottomLeftRoundedRect(GuiGraphics g, int x, int y, int w, int h, int radius, int argb) {
        int r = Math.min(radius, Math.min(w, h));
        if (h > r) {
            g.fill(x, y, x + w, y + h - r, argb);
        }
        int baseAlpha = (argb >>> 24) & 0xFF;
        int rgb = argb & 0x00FFFFFF;
        for (int dy = 0; dy < r; dy++) {
            double distY = r - dy - 0.5;
            double exactInset = r - Math.sqrt(Math.max(0.0, r * r - distY * distY));
            int solidInset = (int) Math.ceil(exactInset);
            double edgeCoverage = solidInset - exactInset;
            int rowY = y + h - 1 - dy;
            int leftSolid = x + solidInset;
            g.fill(leftSolid, rowY, x + w, rowY + 1, argb);
            if (edgeCoverage > 0.05 && solidInset > 0) {
                int edgeCol = (Mth.clamp((int) Math.round(baseAlpha * edgeCoverage), 0, 255) << 24) | rgb;
                g.fill(leftSolid - 1, rowY, leftSolid, rowY + 1, edgeCol);
            }
        }
    }

    private static void fillCircle(GuiGraphics g, int cx, int cy, int radius, int argb) {
        fillRoundedRect(g, cx - radius, cy - radius, radius * 2, radius * 2, radius, argb);
    }

    private static void drawCircleOutline(GuiGraphics g, int cx, int cy, int r, int argb) {
        g.fill(cx - r + 1, cy - r, cx + r, cy - r + 1, argb);
        g.fill(cx - r + 1, cy + r, cx + r, cy + r + 1, argb);
        g.fill(cx - r, cy - r + 1, cx - r + 1, cy + r, argb);
        g.fill(cx + r, cy - r + 1, cx + r + 1, cy + r, argb);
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

    private record NavEntry(int tabId, Component label, String badge) {
    }

    private record InvFuelEntry(int invSlot, ItemStack stack) {
    }

    private record InteractiveRegion(int x, int y, int w, int h, Runnable action) {
    }

    private record SliderTrack(int id, int x, int y, int w, int h, int min, int max, java.util.function.IntConsumer onValueChange) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
