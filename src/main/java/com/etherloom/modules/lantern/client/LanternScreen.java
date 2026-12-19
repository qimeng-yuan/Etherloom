package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.fuel.PotionDomainHelper;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.lantern.network.LanternControlPayload;
import com.etherloom.modules.lantern.network.LanternGuiSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Standalone, 60 FPS Frosted Acrylic Glass (Style 3) + Modular Bento Dashboard (Style 4)
 * Lantern Control Screen with smooth Day / Night / Auto-Rotating themes.
 */
public class LanternScreen extends ThrottledScreen {

    private static final float PANEL_W = 428.0f;
    private static final float HEADER_H = 30.0f;
    private static final float ISLAND_GAP = 6.0f;
    private static final float BODY_H = 222.0f;
    private static final float TOTAL_H = HEADER_H + ISLAND_GAP + BODY_H;

    private static final float FONT_HEADING = 9.4f;
    private static final float FONT_BODY = 8.1f;
    private static final float FONT_SMALL = 7.1f;
    private static final float FONT_TINY = 6.3f;

    private static final int TAB_BENTO = 0;
    private static final int TAB_FUEL = 1;
    private static final int TAB_TUNE = 2;
    private static final int TAB_UPGRADES = 3;

    private static final int[] COLOR_PRESETS = {
            0x8B5CF6, 0x06B6D4, 0x10B981, 0xEAB308,
            0xF97316, 0xEF4444, 0x3B82F6, 0x64748B
    };
    private static final String[] ROMAN = {"I", "I", "II", "III", "IV", "V", "VI"};

    private List<ItemStack> equippedLanterns;
    private LanternGuiSyncPayload.BackpackSyncData backpackSync;
    private final Optional<BlockPos> pedestalPos;
    private int selectedIndex;
    private int activeTab = TAB_BENTO;
    private String selectedBentoDomain = "";
    private String activeTuneDomain = "amethyst";
    private int selectedFuelInvSlot = -1;
    private int selectedPotionInvSlot = -1;

    // Smooth animation state
    private float openAnim = 0.0f;
    private boolean closing = false;
    private float displayedFuelRatio = 0.0f;
    private final Map<String, Float> switchAnims = new HashMap<>();
    private final Map<String, Float> hoverAnims = new HashMap<>();
    private final Map<String, Float> sliderAnims = new HashMap<>();
    private final UiMotion.SlidingPill topTabPill = new UiMotion.SlidingPill();
    private final UiMotion.SlidingPill tuneDomainPill = new UiMotion.SlidingPill();
    private float pageSlideAnim = 0.0f;
    private float pageSlideDir = 1.0f;
    private float tuneSubSlideAnim = 1.0f;
    private float tuneSubSlideDir = 1.0f;
    private float quickTuneAnim = 1.0f;
    private float frameDt = 0.016f;
    private long lastPollMs = 0L;

    // Scroll & interactive state
    private double contentScroll = 0.0;
    private double displayedScroll = 0.0;
    private float contentMaxScroll = 0.0f;
    private boolean draggingScrollbar = false;
    private float scrollbarTrackY = 0.0f;
    private float scrollbarTrackH = 1.0f;
    private int draggingColorChannel = -1;
    private int activeSliderId = -1;

    // Amethyst search & per-ore color editor target
    private String oreSearchQuery = "";
    private boolean searchFocused = false;
    private String editingOreColorKey = "";
    private float colorCardOffsetFromTop = 100.0f;

    private List<OreTrackingHelper.OreOption> oreOptions = List.of();
    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<SliderTrack> sliderTracks = new ArrayList<>();
    private final List<TooltipRequest> deferredTooltips = new ArrayList<>();
    private final Map<String, ItemStack> domainIcons = new HashMap<>();

    private float panelX;
    private float panelY;
    private float bodyY;

    public LanternScreen(
            int selectedIndex,
            List<ItemStack> equippedLanterns,
            LanternGuiSyncPayload.BackpackSyncData backpackSync,
            Optional<BlockPos> pedestalPos
    ) {
        super(Component.translatable("gui.etherloom.lantern.title"));
        this.equippedLanterns = new ArrayList<>(equippedLanterns);
        this.backpackSync = backpackSync != null ? backpackSync : LanternGuiSyncPayload.BackpackSyncData.EMPTY;
        this.pedestalPos = pedestalPos != null ? pedestalPos : Optional.empty();
        this.selectedIndex = this.equippedLanterns.isEmpty()
                ? 0
                : Mth.clamp(selectedIndex, 0, this.equippedLanterns.size() - 1);
    }

    public boolean matchesPedestalContext(Optional<BlockPos> other) {
        return this.pedestalPos.equals(other != null ? other : Optional.empty());
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - PANEL_W) * 0.5f;
        this.panelY = (this.height - TOTAL_H) * 0.5f;
        this.bodyY = this.panelY + HEADER_H + ISLAND_GAP;
        this.oreOptions = OreTrackingHelper.collectAvailableOreOptions();
        if (domainIcons.isEmpty()) {
            domainIcons.put("amethyst", new ItemStack(Items.AMETHYST_SHARD));
            domainIcons.put("soul", new ItemStack(Items.SOUL_LANTERN));
            domainIcons.put("blaze", new ItemStack(Items.BLAZE_POWDER));
            domainIcons.put("nightvision", new ItemStack(Items.SPIDER_EYE));
            domainIcons.put("sky", new ItemStack(Items.FEATHER));
            domainIcons.put("potion", new ItemStack(Items.POTION));
            domainIcons.put("verdant", new ItemStack(Items.BONE_MEAL));
            domainIcons.put("omni", new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get()));
        }
    }

    public void applyServerSync(
            int newIndex,
            List<ItemStack> updatedLanterns,
            String newFeedbackKey,
            LanternGuiSyncPayload.BackpackSyncData updatedBackpackSync
    ) {
        this.equippedLanterns = new ArrayList<>(updatedLanterns);
        this.backpackSync = updatedBackpackSync != null
                ? updatedBackpackSync
                : LanternGuiSyncPayload.BackpackSyncData.EMPTY;
        if (this.equippedLanterns.isEmpty()) {
            this.onClose();
            return;
        }
        this.selectedIndex = Mth.clamp(newIndex, 0, this.equippedLanterns.size() - 1);
        if (!isTabValidForCurrentLantern(this.activeTab)) {
            this.activeTab = TAB_BENTO;
            this.contentScroll = 0.0;
            this.displayedScroll = 0.0;
            this.topTabPill.reset();
            this.tuneDomainPill.reset();
            this.searchFocused = false;
            this.editingOreColorKey = "";
        }
        ensureValidTuneDomain();
        if (newFeedbackKey != null && !newFeedbackKey.isEmpty()) {
            this.feedbackKey = newFeedbackKey;
            this.feedbackTimeMs = System.currentTimeMillis();
        }
        invalidateGuiCache();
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

    private boolean isSelectedLanternSky() {
        return currentLantern().getItem() instanceof DomainLanternItem item && item.isSkyLantern();
    }

    private boolean isSelectedLanternPotion() {
        return currentLantern().getItem() instanceof DomainLanternItem item && item.isPotionLantern();
    }

    private boolean isSelectedLanternVerdant() {
        return currentLantern().getItem() instanceof DomainLanternItem item && item.isVerdantLantern();
    }

    private boolean hasSelectedSkyModule() {
        ItemStack stack = currentLantern();
        return stack.getItem() instanceof DomainLanternItem item && item.hasSkyFlightModule(stack);
    }

    private boolean hasSelectedPotionModule() {
        ItemStack stack = currentLantern();
        return stack.getItem() instanceof DomainLanternItem item && item.hasPotionModule(stack);
    }

    private boolean hasSelectedVerdantModule() {
        ItemStack stack = currentLantern();
        return stack.getItem() instanceof DomainLanternItem item && item.hasVerdantModule(stack);
    }

    public static boolean isPreviewingSkyHud(Screen screen) {
        return screen instanceof LanternScreen ls
                && !ls.closing
                && ls.activeTab == TAB_TUNE
                && "sky".equals(ls.activeTuneDomain)
                && ls.hasSelectedSkyModule();
    }

    private List<String> availableTuneDomains() {
        List<String> list = new ArrayList<>();
        if (isSelectedLanternOmni()) {
            list.add("amethyst");
            list.add("soul");
            list.add("blaze");
        }
        if (hasSelectedSkyModule()) {
            list.add("sky");
        }
        if (hasSelectedPotionModule()) {
            list.add("potion");
        }
        if (hasSelectedVerdantModule()) {
            list.add("verdant");
        }
        return list;
    }

    private void ensureValidTuneDomain() {
        List<String> avail = availableTuneDomains();
        if (avail.isEmpty()) {
            activeTuneDomain = "";
        } else if (!avail.contains(activeTuneDomain)) {
            activeTuneDomain = avail.getFirst();
        }
    }

    private boolean isTabValidForCurrentLantern(int tabId) {
        if (tabId == TAB_BENTO || tabId == TAB_FUEL) {
            return true;
        }
        return !availableTuneDomains().isEmpty();
    }

    private void sendControl(LanternGuiController.Action action, int arg1, String textArg) {
        PacketDistributor.sendToServer(new LanternControlPayload(this.selectedIndex, action.id(), arg1, textArg, this.pedestalPos));
    }

    private void sendControl(LanternGuiController.Action action) {
        sendControl(action, 0, "");
    }

    private void switchTab(int targetTab) {
        if (!isTabValidForCurrentLantern(targetTab)) {
            return;
        }
        if (this.activeTab != targetTab) {
            this.pageSlideDir = targetTab > this.activeTab ? 1.0f : -1.0f;
            this.pageSlideAnim = 0.0f;
            this.activeTab = targetTab;
            this.contentScroll = 0.0;
            this.displayedScroll = 0.0;
            this.searchFocused = false;
            this.draggingColorChannel = -1;
            this.activeSliderId = -1;
            if (targetTab == TAB_TUNE) {
                this.tuneDomainPill.reset();
                this.tuneSubSlideAnim = 1.0f;
            }
            ensureValidTuneDomain();
            playUiClick(1.06f);
        }
    }

    private void openTuneDomain(String domainId) {
        List<String> avail = availableTuneDomains();
        if (avail.contains(domainId)) {
            if (this.activeTab != TAB_TUNE) {
                this.pageSlideDir = TAB_TUNE > this.activeTab ? 1.0f : -1.0f;
                this.pageSlideAnim = 0.0f;
                this.tuneDomainPill.reset();
            } else if (!domainId.equals(this.activeTuneDomain)) {
                int oldIdx = avail.indexOf(this.activeTuneDomain);
                int newIdx = avail.indexOf(domainId);
                this.tuneSubSlideDir = newIdx >= oldIdx ? 1.0f : -1.0f;
                this.tuneSubSlideAnim = 0.0f;
            }
            this.activeTuneDomain = domainId;
            this.activeTab = TAB_TUNE;
            this.contentScroll = 0.0;
            this.displayedScroll = 0.0;
            this.searchFocused = false;
            this.draggingColorChannel = -1;
            this.activeSliderId = -1;
            playUiClick(1.10f);
        }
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
            searchFocused = false;
        }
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

        pageSlideAnim = Math.min(1.0f, pageSlideAnim + dt * 5.8f);
        tuneSubSlideAnim = Math.min(1.0f, tuneSubSlideAnim + dt * 6.8f);
        quickTuneAnim = Math.min(1.0f, quickTuneAnim + dt * 7.2f);
        displayedScroll = UiMotion.expLerp(displayedScroll, contentScroll, 18.0f, dt);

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

        float targetRatio = (isSelectedLanternSky() && upgrades.isSkyPermanent() && fuelData.autoRefuel())
                ? 1.0f
                : fuelData.fuelRatio();
        float lerpFactor = 1.0f - (float) Math.exp(-13.0 * dt);
        displayedFuelRatio = Mth.lerp(lerpFactor, displayedFuelRatio, targetRatio);
        if (Math.abs(displayedFuelRatio - targetRatio) < 0.001f) {
            displayedFuelRatio = targetRatio;
        }

        float eased = UiMotion.easeOutCubic(openAnim);
        float headerEase = closing ? eased : UiMotion.stagger(openAnim, 0, 0.0f, 0.82f);
        float bodyEase = closing ? eased : UiMotion.stagger(openAnim, 1, 0.12f, 0.88f);

        // Airy frosted backdrop veil (blurred live Minecraft world shows cleanly behind!)
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(eased));

        regions.clear();
        sliderTracks.clear();
        deferredTooltips.clear();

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
        renderFloatingHeader(graphics, mouseX, mouseY, dt, lantern, fuelData);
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

        float pageSlidePx = (1.0f - UiMotion.easeOutCubic(pageSlideAnim)) * 16.0f * pageSlideDir;
        if (activeTab == TAB_BENTO) {
            contentMaxScroll = 0.0f;
            contentScroll = 0.0;
            displayedScroll = 0.0;
            boolean sliding = Math.abs(pageSlidePx) > 0.2f;
            if (sliding) {
                graphics.enableScissor(
                        Math.round(panelX + 4.0f), Math.round(bodyY + 4.0f),
                        Math.round(panelX + PANEL_W - 4.0f), Math.round(bodyY + BODY_H - 4.0f)
                );
                graphics.pose().pushPose();
                graphics.pose().translate(pageSlidePx, 0.0f, 0.0f);
            }
            renderBentoDashboard(graphics, mouseX, mouseY, dt, lantern, fuelData, upgrades, fuelOpt);
            if (sliding) {
                graphics.pose().popPose();
                graphics.disableScissor();
            }
        } else {
            renderScrollableSubPage(graphics, mouseX, mouseY, dt, pageSlidePx, lantern, fuelData, upgrades, fuelOpt);
        }

        renderFeedbackToast(graphics, nowMs);
        graphics.pose().popPose();

        // Live full-screen Flight HUD preview while editing Sky HUD on Tune tab
        if (!closing && activeTab == TAB_TUNE && "sky".equals(activeTuneDomain) && hasSelectedSkyModule()) {
            renderLiveSkyHudPreview(graphics, lantern, fuelData, upgrades);
        }

        if (!deferredTooltips.isEmpty() && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY, this.width, this.height, dt);
        } else {
            SmoothVectorGui.decayTooltipAnim(dt);
        }
    }

    // ==================== STYLE-3 FLOATING TOP HEADER BAR ====================

    private void renderFloatingHeader(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            ItemStack lantern,
            LanternFuelComponent fuelData
    ) {
        // Left: Lantern Icon + Name (with quick multi-lantern cycler if carrying >1)
        drawScaledItem(graphics, lantern, panelX + 8.0f, panelY + 7.2f, 0.96f);

        String titleText = shortLanternTabName(lantern);
        float titleX = panelX + 27.0f;
        float titleMaxW = equippedLanterns.size() > 1 ? 82.0f : 112.0f;
        String trimmedTitle = SmoothTextRenderer.trimToWidth(titleText, titleMaxW, FONT_HEADING, true);
        SmoothTextRenderer.drawString(graphics, trimmedTitle, titleX, panelY + 9.2f, FONT_HEADING, true, EtherloomTheme.textPrimary());

        if (equippedLanterns.size() > 1) {
            float titleW = SmoothTextRenderer.measureWidth(trimmedTitle, FONT_HEADING, true);
            float swX = titleX + titleW + 5.0f;
            float swY = panelY + 7.5f;
            String idxLabel = (selectedIndex + 1) + "/" + equippedLanterns.size();
            float swW = SmoothTextRenderer.measureWidth(idxLabel, FONT_TINY, true) + 12.0f;
            boolean swHover = isHover(mouseX, mouseY, swX, swY, swW, 15.0f);
            SmoothVectorGui.drawRoundedCard(graphics, swX, swY, swW, 15.0f, 7.5f,
                    swHover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill(),
                    swHover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder());
            SmoothTextRenderer.drawCenteredString(graphics, idxLabel, swX + swW * 0.5f, swY + 3.5f, FONT_TINY, true,
                    swHover ? EtherloomTheme.accentText() : EtherloomTheme.textSecondary());
            if (swHover) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.translatable("gui.etherloom.lantern.switch_lantern_tip"));
                for (int i = 0; i < equippedLanterns.size(); i++) {
                    String prefix = (i == selectedIndex ? "● " : "○ ");
                    tip.add(Component.literal(prefix + equippedLanterns.get(i).getHoverName().getString()));
                }
                queueTooltip(tip);
            }
            regions.add(new InteractiveRegion(swX, swY, swW, 15.0f, () -> {
                int nextIdx = (selectedIndex + 1) % equippedLanterns.size();
                this.selectedIndex = nextIdx;
                this.selectedFuelInvSlot = -1;
                this.selectedPotionInvSlot = -1;
                this.editingOreColorKey = "";
                this.contentScroll = 0.0;
                this.displayedScroll = 0.0;
                this.pageSlideDir = 1.0f;
                this.pageSlideAnim = 0.0f;
                this.topTabPill.reset();
                this.tuneDomainPill.reset();
                if (!isTabValidForCurrentLantern(this.activeTab)) {
                    this.activeTab = TAB_BENTO;
                }
                ensureValidTuneDomain();
                playUiClick(1.08f);
                sendControl(LanternGuiController.Action.SYNC_POLL);
            }));
        }

        // Right controls: Close (×) + Day/Night/Auto Theme Button + Compact Status Pill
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

        // Pedestal / Active dot pill left of theme button
        boolean active = isPowerRunning(lantern, fuelData);
        String badgeKey = pedestalPos.isPresent()
                ? "gui.etherloom.lantern.pedestal_badge"
                : (active ? "gui.etherloom.lantern.bento.active" : "gui.etherloom.lantern.bento.standby");
        String badgeStr = Component.translatable(badgeKey).getString();
        float badgeW = SmoothTextRenderer.measureWidth(badgeStr, FONT_TINY, true) + 16.0f;
        float badgeX = themeX - 6.0f - badgeW;
        float badgeY = panelY + 7.5f;
        int pillBg = pedestalPos.isPresent()
                ? EtherloomTheme.accentSoftFill()
                : (active ? EtherloomTheme.emeraldSoftFill() : EtherloomTheme.softBtnFill());
        int pillBorder = pedestalPos.isPresent()
                ? EtherloomTheme.accentSoftBorder()
                : (active ? EtherloomTheme.emeraldSoftBorder() : EtherloomTheme.cardBorder());
        int dotCol = pedestalPos.isPresent()
                ? EtherloomTheme.accentPrimary()
                : (active ? EtherloomTheme.emeraldFill() : EtherloomTheme.textMuted());
        int txtCol = pedestalPos.isPresent()
                ? EtherloomTheme.accentText()
                : (active ? EtherloomTheme.emeraldText() : EtherloomTheme.textMuted());
        SmoothVectorGui.drawRoundedCard(graphics, badgeX, badgeY, badgeW, 15.0f, 7.5f, pillBg, pillBorder);
        SmoothVectorGui.fillCircle(graphics, badgeX + 6.0f, badgeY + 7.5f, 2.2f, dotCol);
        SmoothTextRenderer.drawString(graphics, badgeStr, badgeX + 10.5f, badgeY + 3.6f, FONT_TINY, true, txtCol);

        // Center: Style-4 Liquid Sliding Segmented Pill Tabs
        List<TabDef> tabs = new ArrayList<>();
        tabs.add(new TabDef(TAB_BENTO, Component.translatable("gui.etherloom.lantern.nav.overview")));
        tabs.add(new TabDef(TAB_FUEL, Component.translatable("gui.etherloom.lantern.bento.tab_fuel")));
        if (!availableTuneDomains().isEmpty()) {
            tabs.add(new TabDef(TAB_TUNE, Component.translatable("gui.etherloom.lantern.bento.tab_tune")));
            tabs.add(new TabDef(TAB_UPGRADES, Component.translatable("gui.etherloom.lantern.bento.tab_upgrades")));
        }

        float pillGap = 2.0f;
        float totalTabsW = 4.0f;
        float[] tabWidths = new float[tabs.size()];
        float[] tabXs = new float[tabs.size()];
        for (int i = 0; i < tabs.size(); i++) {
            float tw = Math.max(34.0f, SmoothTextRenderer.measureWidth(tabs.get(i).label.getString(), FONT_SMALL, true) + 14.0f);
            tabWidths[i] = tw;
            totalTabsW += tw + (i + 1 < tabs.size() ? pillGap : 0.0f);
        }
        float segX = panelX + (PANEL_W - totalTabsW) * 0.5f;
        float minSegX = panelX + 132.0f;
        float maxSegX = badgeX - 6.0f - totalTabsW;
        segX = Mth.clamp(segX, Math.min(minSegX, maxSegX), Math.max(minSegX, maxSegX));

        float segY = panelY + 5.5f;
        float segH = 19.0f;
        SmoothVectorGui.drawRoundedCard(graphics, segX, segY, totalTabsW, segH, 9.5f,
                EtherloomTheme.segmentTrack(), EtherloomTheme.cardBorder());

        float tx = segX + 2.0f;
        float activeTargetX = tx;
        float activeTargetW = tabWidths[0];
        for (int i = 0; i < tabs.size(); i++) {
            tabXs[i] = tx;
            if (this.activeTab == tabs.get(i).id) {
                activeTargetX = tx;
                activeTargetW = tabWidths[i];
            }
            tx += tabWidths[i] + pillGap;
        }
        topTabPill.update(activeTargetX, activeTargetW, dt);

        float ty = segY + 2.0f;
        float th = segH - 4.0f;

        // Subtle hover highlight pills underneath the active liquid slider
        for (int i = 0; i < tabs.size(); i++) {
            TabDef tab = tabs.get(i);
            boolean sel = (this.activeTab == tab.id);
            boolean hov = !sel && isHover(mouseX, mouseY, tabXs[i], ty, tabWidths[i], th);
            float hovAnim = UiMotion.animateKey(hoverAnims, "top_tab_" + tab.id, hov ? 1.0f : 0.0f, 18.0f, dt);
            if (!sel && hovAnim > 0.02f) {
                int baseHov = EtherloomTheme.softBtnHover();
                int a = Math.round(((baseHov >>> 24) & 0xFF) * hovAnim);
                SmoothVectorGui.fillRoundedRect(graphics, tabXs[i], ty, tabWidths[i], th, 7.5f,
                        EtherloomTheme.withAlpha(baseHov, a));
            }
        }

        // Gliding active tab capsule pill
        SmoothVectorGui.drawRoundedCard(graphics, topTabPill.x(), ty, topTabPill.w(), th, 7.5f,
                EtherloomTheme.segmentActiveFill(), EtherloomTheme.cardBorder());

        // Crisp tab labels drawn above the gliding pill
        for (int i = 0; i < tabs.size(); i++) {
            TabDef tab = tabs.get(i);
            boolean sel = (this.activeTab == tab.id);
            float selAnim = UiMotion.animateKey(hoverAnims, "top_tab_sel_" + tab.id, sel ? 1.0f : 0.0f, 18.0f, dt);
            float hovAnim = hoverAnims.getOrDefault("top_tab_" + tab.id, 0.0f);
            int tabTxtCol = EtherloomTheme.blendArgb(
                    EtherloomTheme.textSecondary(),
                    EtherloomTheme.textPrimary(),
                    Math.max(selAnim, hovAnim * 0.8f)
            );
            SmoothTextRenderer.drawCenteredString(graphics, tab.label, tabXs[i] + tabWidths[i] * 0.5f,
                    ty + (th - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f, FONT_SMALL, sel, tabTxtCol);
            final int tid = tab.id;
            regions.add(new InteractiveRegion(tabXs[i], ty, tabWidths[i], th, () -> switchTab(tid)));
        }
    }

    // ==================== TAB 0: STYLE-4 BENTO DASHBOARD (ONE SCREEN, ZERO SCROLL) ====================

    private void renderBentoDashboard(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        float pad = 10.0f;
        float innerX = panelX + pad;
        float innerY = bodyY + pad;
        float innerW = PANEL_W - pad * 2.0f; // 408
        float topRowH = 160.0f;
        float bottomBarH = 34.0f;
        float rowGap = 8.0f;

        float heroW = 132.0f;
        float gridX = innerX + heroW + 8.0f;
        float gridW = innerW - heroW - 8.0f; // 268

        // 1. Left Hero Bento Card (Radial Circular Arc Fuel Gauge + Master Switch + Quick Fuel)
        renderBentoHeroCard(graphics, mouseX, mouseY, dt, innerX, innerY, heroW, topRowH, lantern, fuelData, upgrades, fuelOpt);

        // 2. Right Color-Coded Bento Domain Tile Grid
        if (isSelectedLanternOmni()) {
            renderOmniBentoGrid(graphics, mouseX, mouseY, dt, gridX, innerY, gridW, topRowH, lantern, fuelData, upgrades);
        } else {
            renderSingleLanternBentoGrid(graphics, mouseX, mouseY, dt, gridX, innerY, gridW, topRowH, lantern, fuelData, upgrades, fuelOpt);
        }

        // 3. Bottom Wide Compact Inline Tuning Bar
        renderBottomQuickTuneBar(graphics, mouseX, mouseY, dt, innerX, innerY + topRowH + rowGap, innerW, bottomBarH, lantern, fuelData, upgrades, fuelOpt);
    }

    private void renderBentoHeroCard(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 11.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        boolean isSky = isSelectedLanternSky();
        String boundId = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getBoundFuelId() : "omni";
        int startRgb = EtherloomTheme.domainAccentRgb(boundId);
        int endRgb = EtherloomTheme.domainSecondaryRgb(boundId);

        // Radial Circular Arc Fuel Gauge
        float ringCx = x + w * 0.5f;
        float ringCy = y + 48.0f;
        float ringR = 32.0f;
        float ratio = isSky && !fuelData.autoRefuel() ? 0.0f : displayedFuelRatio;
        SmoothVectorGui.drawRadialArcGauge(
                graphics, ringCx, ringCy, ringR, 4.8f, ratio,
                EtherloomTheme.trackBg(), startRgb, endRgb
        );

        // Inner soft halo + Lantern ItemStack centerpiece
        SmoothVectorGui.fillCircle(graphics, ringCx, ringCy, ringR - 5.2f, EtherloomTheme.cardSubtleFill());
        drawScaledItem(graphics, lantern, ringCx - 11.2f, ringCy - 14.5f, 1.4f);

        // Remaining time readout cleanly inside lower arc
        String centerTime;
        int timeCol;
        if (isSky) {
            if (!fuelData.autoRefuel()) {
                centerTime = Component.translatable("gui.etherloom.sky.status.no_core").getString();
                timeCol = EtherloomTheme.dangerText();
            } else if (upgrades.isSkyPermanent()) {
                centerTime = Component.translatable("tooltip.etherloom.sky.permanent").getString();
                timeCol = EtherloomTheme.bentoAccentText(startRgb);
            } else {
                centerTime = SkyFlightHudOverlay.formatHudDuration(fuelData.fuelTicks(), false);
                timeCol = EtherloomTheme.textPrimary();
            }
        } else {
            centerTime = DomainLanternItem.formatTicks(fuelData.fuelTicks());
            timeCol = fuelData.hasFuel() ? EtherloomTheme.textPrimary() : EtherloomTheme.textMuted();
        }
        SmoothTextRenderer.drawCenteredString(graphics, SmoothTextRenderer.trimToWidth(centerTime, 48.0f, FONT_SMALL, true),
                ringCx, ringCy + 9.5f, FONT_SMALL, true, timeCol);

        // Prominent Master Power Pill Toggle (centered below ring)
        boolean powerOn = isPowerRunning(lantern, fuelData);
        float pAnim = animateSwitch("bento_master_power", powerOn, dt);
        float swW = 54.0f;
        float swH = 19.0f;
        float swX = ringCx - swW * 0.5f;
        float swY = y + 90.0f;
        int trackCol = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), EtherloomTheme.emeraldFill(), pAnim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, trackCol);
        float knobR = 7.2f;
        float knobCx = Mth.lerp(pAnim, swX + 2.4f + knobR, swX + swW - 2.4f - knobR);
        float knobCy = swY + swH * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy + 0.6f, knobR + 0.4f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy, knobR, 0xFFFFFFFF);
        String powerLbl = powerOn ? "ON" : "OFF";
        float lblX = powerOn ? (swX + 18.0f) : (swX + swW - 18.0f);
        SmoothTextRenderer.drawCenteredString(graphics, powerLbl, lblX, swY + 5.2f, FONT_SMALL, true, 0xFFFFFFFF);
        if (isHover(mouseX, mouseY, swX, swY, swW, swH)) {
            queueTooltip(List.of(Component.translatable("gui.etherloom.lantern.tip.toggle")));
        }
        regions.add(new InteractiveRegion(swX, swY, swW, swH, () -> {
            playUiClick(powerOn ? 0.92f : 1.12f);
            sendControl(LanternGuiController.Action.TOGGLE_POWER);
        }));

        // Bottom Quick Fuel Pills (exact Style-4 "+1 | Fill | Clear" row) OR Feather stock for Sky
        float actY = y + 118.0f;
        float actH = 18.5f;
        if (isSky) {
            int feathers = countClientInventory(Items.FEATHER) + (fuelData.backpackLink() ? backpackSync.feathers() : 0);
            int comp = countClientInventory(LanternItems.COMPRESSED_FEATHER.get())
                    + (fuelData.backpackLink() ? backpackSync.compressedFeathers() : 0);
            float halfW = (w - 20.0f - 4.0f) * 0.5f;
            SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, actY, halfW, actH, 7.0f,
                    EtherloomTheme.bentoBadgeFill(0x38BDF8, true), EtherloomTheme.cardBorder());
            SmoothTextRenderer.drawCenteredString(graphics, "×" + feathers, x + 10.0f + halfW * 0.5f, actY + 5.0f,
                    FONT_TINY, true, EtherloomTheme.bentoAccentText(0x38BDF8));
            SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f + halfW + 4.0f, actY, halfW, actH, 7.0f,
                    EtherloomTheme.bentoBadgeFill(0x6366F1, true), EtherloomTheme.cardBorder());
            SmoothTextRenderer.drawCenteredString(graphics, "★" + comp, x + 10.0f + halfW * 1.5f + 4.0f, actY + 5.0f,
                    FONT_TINY, true, EtherloomTheme.bentoAccentText(0x6366F1));
            if (isHover(mouseX, mouseY, x + 10.0f, actY, w - 20.0f, actH)) {
                queueTooltip(List.of(
                        Component.translatable("gui.etherloom.sky.inv_feathers", feathers),
                        Component.translatable("gui.etherloom.sky.inv_compressed", comp)
                ));
            }
        } else {
            // Ensure a valid fuel slot is pre-selected for 1-click "+1" / "装满"
            List<InvFuelEntry> invFuels = collectInventoryFuels(lantern, fuelData, fuelOpt);
            syncSelectedFuelSlot(invFuels);
            float gap = 3.5f;
            float btnW = (w - 16.0f - gap * 2.0f) / 3.0f;
            float bx = x + 8.0f;
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H, bx, actY, btnW, actH,
                    Component.translatable("gui.etherloom.lantern.bento.add_short"),
                    Component.translatable("gui.etherloom.lantern.tip.add"),
                    PillStyle.SOFT_BLUE,
                    () -> sendControl(LanternGuiController.Action.ADD_ONE, selectedFuelInvSlot, ""));
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H, bx + btnW + gap, actY, btnW, actH,
                    Component.translatable("gui.etherloom.lantern.bento.fill_short"),
                    Component.translatable("gui.etherloom.lantern.tip.fill"),
                    PillStyle.PRIMARY_BLUE,
                    () -> sendControl(LanternGuiController.Action.FILL_MAX, selectedFuelInvSlot, ""));
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H, bx + (btnW + gap) * 2.0f, actY, btnW, actH,
                    Component.translatable("gui.etherloom.lantern.bento.clear_short"),
                    Component.translatable("gui.etherloom.lantern.tip.clear"),
                    PillStyle.NEUTRAL,
                    () -> sendControl(LanternGuiController.Action.CLEAR_FUEL));
        }

        // Subtle Footer Info Line (Armor + Auto-refuel/Backpack chips)
        int armor = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getArmorBonus() : 0;
        StringBuilder meta = new StringBuilder();
        if (armor > 0) {
            meta.append(Component.translatable("gui.etherloom.lantern.armor_badge", armor).getString());
        }
        if (fuelData.backpackLink()) {
            if (!meta.isEmpty()) meta.append(" · ");
            meta.append(Component.translatable("gui.etherloom.weaving.backpack_badge").getString());
        } else if (fuelData.autoRefuel()) {
            if (!meta.isEmpty()) meta.append(" · ");
            meta.append(Component.translatable("gui.etherloom.lantern.bento.auto_badge").getString());
        }
        if (!meta.isEmpty()) {
            SmoothTextRenderer.drawCenteredString(graphics,
                    SmoothTextRenderer.trimToWidth(meta.toString(), w - 12.0f, FONT_TINY, false),
                    ringCx, y + h - 13.0f, FONT_TINY, false, EtherloomTheme.textMuted());
        }
    }

    private void renderOmniBentoGrid(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        List<LanternFuelType> domains = collectActiveOmniDomains(lantern, fuelData, upgrades);
        if (domains.isEmpty()) {
            SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 11.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
            List<String> lines = SmoothTextRenderer.wrapLines(
                    Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint").getString(),
                    w - 36.0f, FONT_BODY, false
            );
            float startY = y + h * 0.5f - lines.size() * 6.0f - 16.0f;
            for (String line : lines) {
                SmoothTextRenderer.drawCenteredString(graphics, line, x + w * 0.5f, startY, FONT_BODY, false, EtherloomTheme.textSecondary());
                startY += SmoothTextRenderer.lineHeight(FONT_BODY) + 1.0f;
            }
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H,
                    x + (w - 92.0f) * 0.5f, startY + 8.0f, 92.0f, 20.0f,
                    Component.translatable("gui.etherloom.lantern.bento.goto_fuel"),
                    null, PillStyle.PRIMARY_BLUE, () -> switchTab(TAB_FUEL));
            selectedBentoDomain = "";
            return;
        }

        // Keep selectedBentoDomain synced to a valid loaded domain
        boolean found = false;
        for (LanternFuelType d : domains) {
            if (d.id().equals(selectedBentoDomain)) {
                found = true;
                break;
            }
        }
        if (!found) {
            selectedBentoDomain = domains.getFirst().id();
        }

        float gap = 6.5f;
        int count = domains.size();
        // <= 6 domains -> classic Style-4 3x2 Bento Grid; 7 domains -> top 4 + bottom 3 (all visible, zero scroll!)
        int topRowCols = count > 6 ? 4 : 3;
        int bottomRowCols = 3;
        float tileH = (h - gap) * 0.5f;

        for (int i = 0; i < count; i++) {
            LanternFuelType dom = domains.get(i);
            boolean isTopRow = i < topRowCols;
            int rowCols = isTopRow ? topRowCols : bottomRowCols;
            int colIdx = isTopRow ? i : (i - topRowCols);
            float tileW = (w - gap * (rowCols - 1)) / rowCols;
            float tx = x + colIdx * (tileW + gap);
            float ty = isTopRow ? y : (y + tileH + gap);
            float staggerP = UiMotion.stagger(pageSlideAnim, i, 0.055f, 0.70f);
            float cascadeY = (1.0f - staggerP) * 7.5f;

            renderDomainBentoTile(graphics, mouseX, mouseY, dt, tx, ty + cascadeY, tileW, tileH, dom, lantern, upgrades);
        }
    }

    private void renderDomainBentoTile(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            LanternFuelType domain,
            ItemStack lantern,
            LanternUpgradeComponent upgrades
    ) {
        String id = domain.id();
        boolean isPotion = "potion".equals(id);
        LanternPotionComponent potComp = isPotion ? DomainLanternItem.getPotionData(lantern) : LanternPotionComponent.EMPTY;
        boolean enabled = isPotion
                ? (potComp.playerModuleEnabled() || (upgrades.isPotionEnemyUnlocked() && potComp.enemyModuleEnabled()))
                : upgrades.isEffectEnabled(id);
        boolean selected = id.equals(selectedBentoDomain);
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);

        int accentRgb = EtherloomTheme.domainAccentRgb(id);
        float hoverAmt = UiMotion.animateKey(hoverAnims, "tile_hov_" + id, hover ? 1.0f : 0.0f, 16.0f, dt);
        float selectAmt = UiMotion.animateKey(hoverAnims, "tile_sel_" + id, selected ? 1.0f : 0.0f, 16.0f, dt);
        float swAnim = animateSwitch("bento_tile_" + id, enabled, dt);

        float drawY = y - hoverAmt * 0.9f;
        int fill = EtherloomTheme.bentoTileFillSmooth(accentRgb, swAnim, selectAmt, hoverAmt);
        int border = EtherloomTheme.bentoTileBorderSmooth(accentRgb, swAnim, selectAmt, hoverAmt);
        SmoothVectorGui.drawBentoCard(graphics, x, drawY, w, h, 10.0f, fill, border);
        float ringFactor = selectAmt * swAnim;
        if (ringFactor > 0.02f) {
            SmoothVectorGui.drawRoundedStroke(graphics, x, drawY, w, h, 10.0f, 1.25f,
                    EtherloomTheme.withAlpha(0xFF000000 | accentRgb, Math.round(ringFactor * 255.0f)));
        }

        // Top-left tinted icon badge
        float iconBox = 18.0f;
        SmoothVectorGui.fillRoundedRect(graphics, x + 7.5f, drawY + 7.5f, iconBox, iconBox, 5.5f,
                EtherloomTheme.bentoBadgeFill(accentRgb, enabled));
        ItemStack iconStack = domainIcons.getOrDefault(id, ItemStack.EMPTY);
        if (!iconStack.isEmpty()) {
            drawScaledItem(graphics, iconStack, x + 9.8f, drawY + 9.8f, 0.84f);
        } else {
            SmoothVectorGui.fillCircle(graphics, x + 16.5f, drawY + 16.5f, 4.0f, 0xFF000000 | accentRgb);
        }

        // Top-right compact inline ON/OFF toggle pill
        float swW = w < 70.0f ? 22.0f : 26.0f;
        float swH = 12.5f;
        float swX = x + w - 6.5f - swW;
        float swY = drawY + 9.5f;
        int swTrack = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), 0xFF000000 | accentRgb, swAnim);
        SmoothVectorGui.fillRoundedRect(graphics, swX, swY, swW, swH, swH * 0.5f, swTrack);
        float kR = 4.6f;
        float kX = Mth.lerp(swAnim, swX + 1.6f + kR, swX + swW - 1.6f - kR);
        SmoothVectorGui.fillCircle(graphics, kX, swY + swH * 0.5f, kR, 0xFFFFFFFF);

        // Domain title
        String name = domain.shortName().getString();
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(name, w - 14.0f, FONT_BODY, true),
                x + 7.5f, drawY + 32.0f, FONT_BODY, true,
                EtherloomTheme.blendArgb(EtherloomTheme.textMuted(), EtherloomTheme.textPrimary(), swAnim));

        // Compact stat badge pill at bottom
        String statText = enabled
                ? buildCompactBentoStat(domain, true, upgrades)
                : Component.translatable("gui.etherloom.lantern.effect_disabled").getString();
        float badgeH = 14.5f;
        float badgeY = drawY + h - 7.5f - badgeH;
        float badgeW = w - 15.0f;
        SmoothVectorGui.fillRoundedRect(graphics, x + 7.5f, badgeY, badgeW, badgeH, 5.5f,
                EtherloomTheme.bentoBadgeFill(accentRgb, enabled));
        SmoothTextRenderer.drawCenteredString(graphics,
                SmoothTextRenderer.trimToWidth(statText, badgeW - 6.0f, FONT_TINY, true),
                x + w * 0.5f, badgeY + 3.4f, FONT_TINY, true,
                EtherloomTheme.blendArgb(EtherloomTheme.textMuted(), EtherloomTheme.bentoAccentText(accentRgb), swAnim));

        if (hover) {
            List<Component> tip = new ArrayList<>();
            tip.add(domain.shortName());
            tip.add(domain.effectSummary());
            if (availableTuneDomains().contains(id)) {
                tip.add(Component.translatable("gui.etherloom.lantern.bento.tile_tip"));
            }
            queueTooltip(tip);
        }

        // Click tile body -> select for bottom inline tuner; click switch -> toggle domain ON/OFF
        regions.add(new InteractiveRegion(x, y, w, h, () -> {
            if (!id.equals(this.selectedBentoDomain)) {
                this.selectedBentoDomain = id;
                this.quickTuneAnim = 0.0f;
                playUiClick(1.06f);
            } else if (availableTuneDomains().contains(id)) {
                openTuneDomain(id);
            }
        }));
        regions.add(new InteractiveRegion(swX - 2.0f, swY - 2.0f, swW + 4.0f, swH + 4.0f, () -> {
            playUiClick(enabled ? 0.92f : 1.14f);
            if (isPotion) {
                sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE);
            } else {
                sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, id);
            }
        }));
    }

    private void renderSingleLanternBentoGrid(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        float gap = 6.5f;
        float tileW = (w - gap) * 0.5f;
        float tileH = (h - gap) * 0.5f;

        String domId = fuelOpt.map(LanternFuelType::id).orElse("amethyst");
        int accentRgb = EtherloomTheme.domainAccentRgb(domId);

        // Tile 1 (Top-Left): Primary Domain Effect Card
        SmoothVectorGui.drawBentoCard(graphics, x, y, tileW, tileH, 10.0f,
                EtherloomTheme.bentoTileFill(accentRgb, true, false, false),
                EtherloomTheme.bentoTileBorder(accentRgb, true, false, false));
        SmoothVectorGui.fillRoundedRect(graphics, x + 8.0f, y + 8.0f, 18.0f, 18.0f, 5.5f,
                EtherloomTheme.bentoBadgeFill(accentRgb, true));
        ItemStack dIcon = domainIcons.getOrDefault(domId, lantern);
        drawScaledItem(graphics, dIcon, x + 10.2f, y + 10.2f, 0.84f);
        String domName = fuelOpt.map(ft -> ft.shortName().getString()).orElse(lantern.getHoverName().getString());
        SmoothTextRenderer.drawString(graphics, domName, x + 30.0f, y + 12.2f, FONT_BODY, true, EtherloomTheme.textPrimary());
        String summary = fuelOpt.map(ft -> ft.effectSummary().getString()).orElse("");
        List<String> sumLines = SmoothTextRenderer.wrapLines(summary, tileW - 16.0f, FONT_TINY, false);
        float ly = y + 31.0f;
        for (int i = 0; i < Math.min(2, sumLines.size()); i++) {
            SmoothTextRenderer.drawString(graphics, sumLines.get(i), x + 8.0f, ly, FONT_TINY, false, EtherloomTheme.textSecondary());
            ly += SmoothTextRenderer.lineHeight(FONT_TINY) + 1.0f;
        }
        String statStr = fuelOpt.map(ft -> buildCompactBentoStat(ft, false, upgrades)).orElse("");
        if (!statStr.isEmpty()) {
            SmoothVectorGui.fillRoundedRect(graphics, x + 8.0f, y + tileH - 21.0f, tileW - 16.0f, 14.0f, 5.5f,
                    EtherloomTheme.bentoBadgeFill(accentRgb, true));
            SmoothTextRenderer.drawCenteredString(graphics, SmoothTextRenderer.trimToWidth(statStr, tileW - 22.0f, FONT_TINY, true),
                    x + tileW * 0.5f, y + tileH - 17.8f, FONT_TINY, true, EtherloomTheme.bentoAccentText(accentRgb));
        }

        // Tile 2 (Top-Right): Armor & Passive Bonuses
        float t2x = x + tileW + gap;
        SmoothVectorGui.drawBentoCard(graphics, t2x, y, tileW, tileH, 10.0f,
                EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        int armor = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getArmorBonus() : 1;
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.armor_title"),
                t2x + 9.0f, y + 9.5f, FONT_BODY, true, EtherloomTheme.textPrimary());
        String armorBadge = Component.translatable("gui.etherloom.lantern.armor_badge", armor).getString();
        float abW = SmoothTextRenderer.measureWidth(armorBadge, FONT_TINY, true) + 10.0f;
        SmoothVectorGui.fillRoundedRect(graphics, t2x + tileW - 9.0f - abW, y + 8.5f, abW, 13.5f, 6.5f, EtherloomTheme.accentSoftFill());
        SmoothTextRenderer.drawCenteredString(graphics, armorBadge, t2x + tileW - 9.0f - abW * 0.5f, y + 11.4f,
                FONT_TINY, true, EtherloomTheme.accentText());
        List<String> armorDesc = SmoothTextRenderer.wrapLines(
                Component.translatable("gui.etherloom.lantern.armor_desc").getString(), tileW - 18.0f, FONT_TINY, false);
        float aly = y + 29.0f;
        for (int i = 0; i < Math.min(3, armorDesc.size()); i++) {
            SmoothTextRenderer.drawString(graphics, armorDesc.get(i), t2x + 9.0f, aly, FONT_TINY, false, EtherloomTheme.textSecondary());
            aly += SmoothTextRenderer.lineHeight(FONT_TINY) + 1.0f;
        }

        // Tile 3 (Bottom-Left): Ambient Particles Toggle Tile
        float bY = y + tileH + gap;
        boolean ambHover = isHover(mouseX, mouseY, x, bY, tileW, tileH);
        SmoothVectorGui.drawBentoCard(graphics, x, bY, tileW, tileH, 10.0f,
                ambHover ? EtherloomTheme.cardHoverFill() : EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.row.ambient"),
                x + 9.0f, bY + 11.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
        renderIosSwitch(graphics, dt, bodyY, bodyY + BODY_H, "bento_ambient",
                x + tileW - 36.0f, bY + 9.5f, fuelData.ambientParticles(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES));
        List<String> ambLines = SmoothTextRenderer.wrapLines(
                Component.translatable("gui.etherloom.lantern.tip.ambient").getString(), tileW - 18.0f, FONT_TINY, false);
        float ambY = bY + 34.0f;
        for (int i = 0; i < Math.min(2, ambLines.size()); i++) {
            SmoothTextRenderer.drawString(graphics, ambLines.get(i), x + 9.0f, ambY, FONT_TINY, false, EtherloomTheme.textSecondary());
            ambY += SmoothTextRenderer.lineHeight(FONT_TINY) + 1.0f;
        }

        // Tile 4 (Bottom-Right): Specialized Quick Action Tile
        SmoothVectorGui.drawBentoCard(graphics, t2x, bY, tileW, tileH, 10.0f,
                EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        if (isSelectedLanternSky()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_presets_title"),
                    t2x + 9.0f, bY + 10.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_synced_badge"),
                    t2x + 9.0f, bY + 25.0f, FONT_TINY, false, EtherloomTheme.accentText());
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H,
                    t2x + 9.0f, bY + tileH - 25.0f, tileW - 18.0f, 18.0f,
                    Component.translatable("gui.etherloom.sky.hud_drag_btn"),
                    Component.translatable("gui.etherloom.sky.hud_sync_tip"),
                    PillStyle.PRIMARY_BLUE,
                    () -> Minecraft.getInstance().setScreen(new SkyHudPositionScreen(this)));
        } else if (isSelectedLanternPotion()) {
            LanternPotionComponent pots = DomainLanternItem.getPotionData(lantern);
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.row.player_module"),
                    t2x + 9.0f, bY + 10.0f, FONT_SMALL, true, EtherloomTheme.textPrimary());
            renderIosSwitch(graphics, dt, bodyY, bodyY + BODY_H, "bento_pot_p",
                    t2x + tileW - 35.0f, bY + 8.0f, pots.playerModuleEnabled(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE));
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.row.enemy_module"),
                    t2x + 9.0f, bY + 32.0f, FONT_SMALL, true, EtherloomTheme.textPrimary());
            renderIosSwitch(graphics, dt, bodyY, bodyY + BODY_H, "bento_pot_e",
                    t2x + tileW - 35.0f, bY + 30.0f, upgrades.isPotionEnemyUnlocked() && pots.enemyModuleEnabled(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_ENEMY_MODULE));
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H,
                    t2x + 9.0f, bY + tileH - 22.0f, tileW - 18.0f, 16.0f,
                    Component.translatable("gui.etherloom.lantern.bento.open_tune"), null,
                    PillStyle.SOFT_BLUE, () -> openTuneDomain("potion"));
        } else if (isSelectedLanternVerdant()) {
            LanternVerdantComponent verd = DomainLanternItem.getVerdantData(lantern);
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.verdant.row.harvest"),
                    t2x + 9.0f, bY + 10.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
            renderIosSwitch(graphics, dt, bodyY, bodyY + BODY_H, "bento_verd_h",
                    t2x + tileW - 35.0f, bY + 9.0f, verd.isAutoHarvestActive(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_HARVEST));
            Component chestLbl = verd.hasBoundChest()
                    ? Component.translatable("gui.etherloom.verdant.chest_title")
                    : Component.translatable("gui.etherloom.verdant.chest_unbound");
            SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(chestLbl.getString(), tileW - 18.0f, FONT_TINY, false),
                    t2x + 9.0f, bY + 31.0f, FONT_TINY, false,
                    verd.hasBoundChest() ? EtherloomTheme.emeraldText() : EtherloomTheme.textMuted());
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H,
                    t2x + 9.0f, bY + tileH - 23.0f, tileW - 18.0f, 16.5f,
                    Component.translatable("gui.etherloom.lantern.bento.open_tune"), null,
                    PillStyle.SOFT_BLUE, () -> openTuneDomain("verdant"));
        } else {
            List<InvFuelEntry> invFuels = collectInventoryFuels(lantern, fuelData, fuelOpt);
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.inv_fuels"),
                    t2x + 9.0f, bY + 10.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.bento.fuel_types_count", invFuels.size()),
                    t2x + 9.0f, bY + 26.0f, FONT_TINY, false, EtherloomTheme.textSecondary());
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H,
                    t2x + 9.0f, bY + tileH - 25.0f, tileW - 18.0f, 18.0f,
                    Component.translatable("gui.etherloom.lantern.bento.goto_fuel"),
                    Component.translatable("gui.etherloom.lantern.tip.replace_normal"),
                    PillStyle.SOFT_BLUE, () -> switchTab(TAB_FUEL));
        }
    }

    private void renderBottomQuickTuneBar(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float h,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 10.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        float qtOffsetY = (1.0f - UiMotion.easeOutCubic(quickTuneAnim)) * 4.5f;
        float animY = y + qtOffsetY;

        boolean isOmni = isSelectedLanternOmni();
        String focus = isOmni ? selectedBentoDomain : fuelOpt.map(LanternFuelType::id).orElse("");
        int accentRgb = EtherloomTheme.domainAccentRgb(focus);

        // Right-aligned "详细调校" button + Upgrade Badge when tunable
        boolean canTune = availableTuneDomains().contains(focus);
        float rightCursor = x + w - 8.0f;

        if (canTune) {
            String tuneStr = Component.translatable("gui.etherloom.lantern.bento.open_tune").getString();
            float tuneW = Math.max(46.0f, SmoothTextRenderer.measureWidth(tuneStr, FONT_TINY, true) + 14.0f);
            float tuneX = rightCursor - tuneW;
            renderActionPill(graphics, mouseX, mouseY, bodyY, bodyY + BODY_H, tuneX, animY + 7.5f, tuneW, 19.0f,
                    Component.literal(tuneStr), null, PillStyle.SOFT_BLUE, () -> openTuneDomain(focus));
            rightCursor = tuneX - 5.0f;

            // Level badge pill (clicking jumps to Upgrades tab!)
            int lvl = getDomainUpgradeLevel(focus, lantern, upgrades);
            int maxLvl = "sky".equals(focus) ? LanternUpgradeComponent.SKY_MAX_LEVEL : LanternUpgradeComponent.MAX_LEVEL;
            boolean maxed = lvl >= maxLvl;
            String lvlStr = maxed
                    ? ("Lv." + lvl + " MAX")
                    : ("Lv." + lvl + "/" + maxLvl);
            float lvlW = SmoothTextRenderer.measureWidth(lvlStr, FONT_TINY, true) + 12.0f;
            float lvlX = rightCursor - lvlW;
            boolean lvlHover = isHover(mouseX, mouseY, lvlX, animY + 7.5f, lvlW, 19.0f);
            SmoothVectorGui.drawRoundedCard(graphics, lvlX, animY + 7.5f, lvlW, 19.0f, 7.0f,
                    maxed ? EtherloomTheme.amberSoftFill() : (lvlHover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill()),
                    maxed ? EtherloomTheme.amberSoftBorder() : (lvlHover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder()));
            SmoothTextRenderer.drawCenteredString(graphics, lvlStr, lvlX + lvlW * 0.5f, animY + 13.0f, FONT_TINY, true,
                    maxed ? EtherloomTheme.amberText() : EtherloomTheme.textPrimary());
            regions.add(new InteractiveRegion(lvlX, animY + 7.5f, lvlW, 19.0f, () -> switchTab(TAB_UPGRADES)));
            rightCursor = lvlX - 8.0f;
        }

        // Inline interactive slider for range-based domains (Amethyst, Blaze, Soul, Verdant)
        if (isOmni && ("amethyst".equals(focus) || "blaze".equals(focus) || "soul".equals(focus))) {
            int minV, maxV, curV, sliderId;
            String label;
            java.util.function.IntConsumer onChange;
            if ("amethyst".equals(focus)) {
                minV = 4;
                maxV = LanternUpgradeComponent.maxAmethystRadius(upgrades.amethystLevel());
                curV = upgrades.amethystRadius();
                sliderId = 101;
                label = Component.translatable("gui.etherloom.lantern.ctrl.amethyst_radius").getString()
                        + " · " + Component.translatable("gui.etherloom.lantern.radius", curV).getString();
                onChange = val -> sendControl(LanternGuiController.Action.SET_AMETHYST_RADIUS, val, "");
            } else if ("blaze".equals(focus)) {
                minV = 2;
                maxV = LanternUpgradeComponent.maxBlazeRadius(upgrades.blazeLevel());
                curV = upgrades.blazeRadius();
                sliderId = 102;
                label = Component.translatable("gui.etherloom.lantern.ctrl.blaze_radius").getString()
                        + " · " + Component.translatable("gui.etherloom.lantern.radius", curV).getString();
                onChange = val -> sendControl(LanternGuiController.Action.SET_BLAZE_RADIUS, val, "");
            } else {
                minV = 4;
                maxV = LanternUpgradeComponent.maxSoulRadius(upgrades.soulLevel());
                curV = upgrades.soulRadius();
                sliderId = 103;
                label = Component.translatable("gui.etherloom.lantern.ctrl.soul_radius").getString()
                        + " · " + Component.translatable("gui.etherloom.lantern.radius", curV).getString();
                onChange = val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, "");
            }
            renderInlineBarSlider(graphics, mouseX, mouseY, x + 10.0f, animY, rightCursor, h, accentRgb, label, sliderId, minV, maxV, curV, onChange);
            return;
        }

        if ("verdant".equals(focus) && hasSelectedVerdantModule()) {
            LanternVerdantComponent verd = DomainLanternItem.getVerdantData(lantern);
            int maxV = LanternVerdantComponent.maxRadius(verd.level());
            String label = Component.translatable("gui.etherloom.verdant.ctrl_radius").getString()
                    + " · " + Component.translatable("gui.etherloom.lantern.radius", verd.radius()).getString();
            renderInlineBarSlider(graphics, mouseX, mouseY, x + 10.0f, animY, rightCursor, h, accentRgb, label, 104, 4, maxV, verd.radius(),
                    val -> sendControl(LanternGuiController.Action.SET_VERDANT_RADIUS, val, ""));
            return;
        }

        // Fallback quick info bar (Sky, Potion, Nightvision, Basic)
        SmoothVectorGui.fillCircle(graphics, x + 14.0f, animY + h * 0.5f, 3.2f, 0xFF000000 | accentRgb);
        String msg;
        if ("sky".equals(focus) && hasSelectedSkyModule()) {
            msg = Component.translatable("gui.etherloom.sky.charge_title").getString() + " · "
                    + (upgrades.isSkyPermanent()
                            ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                            : SkyFlightHudOverlay.formatHudDuration(isOmni ? fuelData.skyTicks() : fuelData.fuelTicks(), false));
        } else if ("potion".equals(focus) && hasSelectedPotionModule()) {
            LanternPotionComponent p = DomainLanternItem.getPotionData(lantern);
            msg = Component.translatable("gui.etherloom.potion.stat_both",
                    p.playerPotions().size() + "/" + LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel()),
                    LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel())).getString();
        } else {
            msg = Component.translatable("gui.etherloom.lantern.row.ambient").getString() + " · "
                    + Component.translatable(fuelData.ambientParticles() ? "gui.etherloom.lantern.btn.on" : "gui.etherloom.lantern.btn.off").getString();
        }
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(msg, rightCursor - (x + 24.0f), FONT_BODY, true),
                x + 22.0f, animY + (h - SmoothTextRenderer.lineHeight(FONT_BODY)) * 0.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

        if (!canTune) {
            renderIosSwitch(graphics, dt, bodyY, bodyY + BODY_H, "bar_ambient",
                    x + w - 39.0f, animY + (h - 16.0f) * 0.5f, fuelData.ambientParticles(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES));
        }
    }

    private void renderInlineBarSlider(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float leftX,
            float barY,
            float rightLimit,
            float barH,
            int accentRgb,
            String label,
            int sliderId,
            int minVal,
            int maxVal,
            int curVal,
            java.util.function.IntConsumer onChange
    ) {
        SmoothVectorGui.fillCircle(graphics, leftX + 3.5f, barY + barH * 0.5f, 3.0f, 0xFF000000 | accentRgb);
        float labelX = leftX + 11.0f;
        float labelW = Math.min(116.0f, SmoothTextRenderer.measureWidth(label, FONT_SMALL, true));
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(label, 116.0f, FONT_SMALL, true),
                labelX, barY + (barH - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f, FONT_SMALL, true, EtherloomTheme.textPrimary());

        float trackX = labelX + labelW + 10.0f;
        float trackW = Math.max(40.0f, rightLimit - trackX);
        float trackY = barY + (barH - 5.0f) * 0.5f;
        SmoothVectorGui.fillRoundedRect(graphics, trackX, trackY, trackW, 5.0f, 2.5f, EtherloomTheme.trackBg());

        float targetRatio = maxVal > minVal ? Mth.clamp((curVal - minVal) / (float) (maxVal - minVal), 0.0f, 1.0f) : 1.0f;
        float animRatio = UiMotion.animateKey(sliderAnims, "sl_" + sliderId, targetRatio, 22.0f, frameDt);
        float fillW = trackW * animRatio;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillGradientRoundedRect(graphics, trackX, trackY, Math.max(5.0f, fillW), 5.0f, 2.5f,
                    0xFF000000 | accentRgb, 0xFF000000 | EtherloomTheme.blendRgb(accentRgb, 0xFFFFFF, 0.25f), true);
        }
        boolean active = (activeSliderId == sliderId) || isHover(mouseX, mouseY, trackX - 4.0f, barY + 4.0f, trackW + 8.0f, barH - 8.0f);
        float knobBoost = UiMotion.animateKey(hoverAnims, "sl_knob_" + sliderId, active ? 1.0f : 0.0f, 18.0f, frameDt);
        float outerR = Mth.lerp(knobBoost, 5.2f, 6.2f);
        float innerR = Mth.lerp(knobBoost, 3.2f, 3.8f);

        float knobCx = trackX + Mth.clamp(fillW, 5.0f, trackW - 5.0f);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 3.2f, outerR + 0.4f, 0x28000000);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, outerR, 0xFF000000 | accentRgb);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, innerR, 0xFFFFFFFF);
        if (maxVal > minVal) {
            sliderTracks.add(new SliderTrack(sliderId, trackX, barY + 6.0f, trackW, barH - 12.0f, minVal, maxVal, onChange));
        }
    }

    // ==================== SCROLLABLE SUB-PAGES (FUEL / TUNE / UPGRADES) ====================

    private void renderScrollableSubPage(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float pageSlidePx,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        float viewX = panelX + 12.0f;
        float viewW = PANEL_W - 28.0f;
        float topOffset = 10.0f;

        // If on TAB_TUNE, render clean horizontal domain sub-pill bar (plus Amethyst Search Pill)
        if (activeTab == TAB_TUNE) {
            ensureValidTuneDomain();
            renderTuneDomainBar(graphics, mouseX, mouseY, dt, viewX, bodyY + 9.0f, viewW);
            topOffset = 34.0f;
        }

        float viewTop = bodyY + topOffset;
        float viewH = BODY_H - topOffset - 9.0f;
        float viewBottom = viewTop + viewH;

        float subSlidePx = (activeTab == TAB_TUNE)
                ? (1.0f - UiMotion.easeOutCubic(tuneSubSlideAnim)) * 12.0f * tuneSubSlideDir
                : 0.0f;
        float totalSlideX = pageSlidePx + subSlidePx;

        graphics.enableScissor(
                Math.round(panelX + 4.0f),
                Math.round(viewTop),
                Math.round(panelX + PANEL_W - 4.0f),
                Math.round(viewBottom)
        );
        if (Math.abs(totalSlideX) > 0.15f) {
            graphics.pose().pushPose();
            graphics.pose().translate(totalSlideX, 0.0f, 0.0f);
        }

        float startY = viewTop - (float) displayedScroll;
        float endY = switch (activeTab) {
            case TAB_FUEL -> renderFuelStudioPage(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewTop, viewBottom, lantern, fuelData, upgrades, fuelOpt);
            case TAB_TUNE -> renderActiveTuneDomain(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewTop, viewBottom, lantern, fuelData, upgrades);
            case TAB_UPGRADES -> renderUpgradesBentoPage(graphics, mouseX, mouseY, viewX, startY, viewW, viewTop, viewBottom, lantern, upgrades);
            default -> startY;
        };

        if (Math.abs(totalSlideX) > 0.15f) {
            graphics.pose().popPose();
        }
        graphics.disableScissor();

        float totalH = Math.max(0.0f, endY - startY);
        contentMaxScroll = Math.max(0.0f, totalH - viewH);
        contentScroll = Mth.clamp(contentScroll, 0.0, contentMaxScroll);
        displayedScroll = Mth.clamp(displayedScroll, 0.0, contentMaxScroll);

        scrollbarTrackY = viewTop + 4.0f;
        scrollbarTrackH = Math.max(1.0f, viewH - 8.0f);
        if (contentMaxScroll > 0.5f) {
            float sbX = panelX + PANEL_W - 8.5f;
            float thumbRatio = Mth.clamp(viewH / Math.max(1.0f, totalH), 0.14f, 1.0f);
            float thumbH = Math.max(20.0f, scrollbarTrackH * thumbRatio);
            float thumbY = scrollbarTrackY + (float) (displayedScroll / contentMaxScroll) * (scrollbarTrackH - thumbH);
            SmoothVectorGui.fillRoundedRect(graphics, sbX, scrollbarTrackY, 3.0f, scrollbarTrackH, 1.5f, EtherloomTheme.trackBg());
            SmoothVectorGui.fillRoundedRect(graphics, sbX, thumbY, 3.0f, thumbH, 1.5f, EtherloomTheme.scrollThumb());
        }
    }

    private void renderTuneDomainBar(GuiGraphics graphics, int mouseX, int mouseY, float dt, float x, float y, float w) {
        List<String> avail = availableTuneDomains();
        if (avail.isEmpty()) {
            return;
        }
        float pillH = 19.0f;
        float[] xs = new float[avail.size()];
        float[] ws = new float[avail.size()];
        float curX = x;
        float selX = x;
        float selW = 40.0f;
        int activeAccentRgb = EtherloomTheme.domainAccentRgb(activeTuneDomain);

        for (int i = 0; i < avail.size(); i++) {
            String id = avail.get(i);
            String name = LanternFuelRegistry.findById(id)
                    .map(ft -> ft.shortName().getString())
                    .orElse(id);
            float pw = Math.max(38.0f, SmoothTextRenderer.measureWidth(name, FONT_SMALL, true) + 20.0f);
            xs[i] = curX;
            ws[i] = pw;
            if (id.equals(activeTuneDomain)) {
                selX = curX;
                selW = pw;
            }
            curX += pw + 4.5f;
        }
        tuneDomainPill.update(selX, selW, dt);

        // Background inactive pills first
        for (int i = 0; i < avail.size(); i++) {
            String id = avail.get(i);
            boolean sel = id.equals(activeTuneDomain);
            boolean hov = !sel && isHover(mouseX, mouseY, xs[i], y, ws[i], pillH);
            float hovAnim = UiMotion.animateKey(hoverAnims, "tune_tab_" + id, hov ? 1.0f : 0.0f, 16.0f, dt);
            int rgb = EtherloomTheme.domainAccentRgb(id);
            if (!sel) {
                SmoothVectorGui.drawRoundedCard(graphics, xs[i], y, ws[i], pillH, 9.5f,
                        EtherloomTheme.bentoTileFillSmooth(rgb, hovAnim * 0.7f, 0.0f, hovAnim),
                        EtherloomTheme.bentoTileBorderSmooth(rgb, hovAnim * 0.7f, 0.0f, hovAnim));
            }
        }

        // Gliding active domain pill
        SmoothVectorGui.drawRoundedCard(graphics, tuneDomainPill.x(), y, tuneDomainPill.w(), pillH, 9.5f,
                EtherloomTheme.bentoTileFill(activeAccentRgb, true, true, false),
                EtherloomTheme.bentoTileBorder(activeAccentRgb, true, true, false));

        // Labels + dots above gliding pill
        for (int i = 0; i < avail.size(); i++) {
            String id = avail.get(i);
            String name = LanternFuelRegistry.findById(id)
                    .map(ft -> ft.shortName().getString())
                    .orElse(id);
            boolean sel = id.equals(activeTuneDomain);
            int rgb = EtherloomTheme.domainAccentRgb(id);
            SmoothVectorGui.fillCircle(graphics, xs[i] + 8.0f, y + pillH * 0.5f, 2.4f, 0xFF000000 | rgb);
            SmoothTextRenderer.drawString(graphics, name, xs[i] + 13.0f,
                    y + (pillH - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f, FONT_SMALL, sel,
                    sel ? EtherloomTheme.textPrimary() : EtherloomTheme.textSecondary());

            final int clickedIdx = i;
            regions.add(new InteractiveRegion(xs[i], y, ws[i], pillH, () -> {
                if (!id.equals(this.activeTuneDomain)) {
                    int oldIdx = avail.indexOf(this.activeTuneDomain);
                    this.tuneSubSlideDir = clickedIdx >= oldIdx ? 1.0f : -1.0f;
                    this.tuneSubSlideAnim = 0.0f;
                    this.activeTuneDomain = id;
                    this.contentScroll = 0.0;
                    this.displayedScroll = 0.0;
                    this.searchFocused = false;
                    this.draggingColorChannel = -1;
                    playUiClick(1.08f);
                }
            }));
        }

        // Inline Ore Search Pill on right when Amethyst is active
        if ("amethyst".equals(activeTuneDomain)) {
            float searchW = Math.min(118.0f, Math.max(70.0f, x + w - curX - 4.0f));
            if (searchW >= 66.0f) {
                renderOreSearchPill(graphics, mouseX, mouseY, x + w - searchW, y, searchW, pillH);
            }
        }
    }

    private void renderOreSearchPill(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, h * 0.5f,
                EtherloomTheme.cardFill(),
                searchFocused ? EtherloomTheme.accentPrimary() : (hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder()));
        SmoothVectorGui.drawSearchIcon(graphics, x + 9.0f, y + h * 0.5f - 0.5f, 3.0f,
                searchFocused ? EtherloomTheme.accentPrimary() : EtherloomTheme.textMuted());

        String text = oreSearchQuery.isEmpty()
                ? Component.translatable("gui.etherloom.lantern.ores.search_placeholder").getString()
                : oreSearchQuery + (searchFocused && (System.currentTimeMillis() / 500L) % 2 == 0 ? "|" : "");
        float maxW = w - (oreSearchQuery.isEmpty() ? 22.0f : 32.0f);
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(text, maxW, FONT_TINY, false),
                x + 17.5f, y + (h - SmoothTextRenderer.lineHeight(FONT_TINY)) * 0.5f, FONT_TINY, false,
                oreSearchQuery.isEmpty() ? EtherloomTheme.textMuted() : EtherloomTheme.textPrimary());

        regions.add(new InteractiveRegion(x, y, w - (oreSearchQuery.isEmpty() ? 0.0f : 14.0f), h, () -> this.searchFocused = true));
        if (!oreSearchQuery.isEmpty()) {
            float cx = x + w - 13.0f;
            SmoothVectorGui.drawCloseIcon(graphics, cx + 4.5f, y + h * 0.5f, 2.3f, 0.85f, EtherloomTheme.textMuted());
            regions.add(new InteractiveRegion(cx - 1.0f, y, 14.0f, h, () -> {
                this.oreSearchQuery = "";
                this.contentScroll = 0.0;
            }));
        }
    }

    // ==================== TAB 1: FUEL & CONVERSION STUDIO ====================

    private float renderFuelStudioPage(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            Optional<LanternFuelType> fuelOpt
    ) {
        if (isSelectedLanternSky()) {
            y = renderSkyChargeCard(graphics, x, y, w, fuelData, upgrades, false);
            y += 6.0f;
            y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "fuel_ambient", Component.translatable("gui.etherloom.lantern.row.ambient"),
                    Component.translatable("gui.etherloom.lantern.tip.ambient"),
                    fuelData.ambientParticles(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES));
            return y + 8.0f;
        }

        // Fuel Tank Card with Style-3 Aurora Progress Bar
        float tankH = 70.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, tankH, 10.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        Component fuelTitle = fuelOpt
                .map(ft -> Component.translatable("gui.etherloom.lantern.fuel_label", ft.displayName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        SmoothTextRenderer.drawString(graphics, fuelTitle, x + 12.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(Math.max(1, fuelData.maxFuelTicks()));
        String timeStr = DomainLanternItem.formatTicks(fuelData.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        SmoothTextRenderer.drawRightAlignedString(graphics, timeStr, x + w - 12.0f, y + 9.5f, FONT_SMALL, true, EtherloomTheme.accentText());

        String boundId = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getBoundFuelId() : "omni";
        float barX = x + 12.0f;
        float barY = y + 25.5f;
        float barW = w - 24.0f;
        float barH = 7.0f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, barY, barW, barH, barH * 0.5f, EtherloomTheme.trackBg());
        float fillW = barW * displayedFuelRatio;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillGradientRoundedRect(graphics, barX, barY, Math.max(barH, fillW), barH, barH * 0.5f,
                    0xFF000000 | EtherloomTheme.domainAccentRgb(boundId),
                    0xFF000000 | EtherloomTheme.domainSecondaryRgb(boundId), true);
        }

        List<InvFuelEntry> invFuels = collectInventoryFuels(lantern, fuelData, fuelOpt);
        syncSelectedFuelSlot(invFuels);

        float btnY = y + 40.5f;
        float btnH = 20.0f;
        float gap = 5.0f;
        float btnW = (barW - gap * 4.0f) / 5.0f;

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
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap) * 2.0f, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.extract"),
                Component.translatable("gui.etherloom.lantern.tip.extract"),
                PillStyle.NEUTRAL,
                () -> sendControl(LanternGuiController.Action.EXTRACT_ONE));

        boolean isOmni = isSelectedLanternOmni();
        boolean isPotion = isSelectedLanternPotion();
        boolean isVerdant = isSelectedLanternVerdant();
        Component replaceTip = Component.translatable(
                isOmni ? "gui.etherloom.lantern.tip.replace"
                        : (isPotion ? "gui.etherloom.lantern.tip.replace_potion"
                                : (isVerdant ? "gui.etherloom.lantern.tip.replace_verdant" : "gui.etherloom.lantern.tip.replace_normal"))
        );
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap) * 3.0f, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.replace"),
                replaceTip,
                PillStyle.NEUTRAL_BLUE,
                () -> sendControl(LanternGuiController.Action.REPLACE_FUEL, selectedFuelInvSlot, ""));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, barX + (btnW + gap) * 4.0f, btnY, btnW, btnH,
                Component.translatable("gui.etherloom.lantern.btn.clear"),
                Component.translatable("gui.etherloom.lantern.tip.clear"),
                PillStyle.DANGER_SOFT,
                () -> sendControl(LanternGuiController.Action.CLEAR_FUEL));

        y += tankH + 7.0f;

        // Inventory + Backpack Fuel Grid Card
        float slotSize = 25.0f;
        float slotGap = 5.0f;
        int perRow = Math.max(1, (int) ((w - 24.0f + slotGap) / (slotSize + slotGap)));
        int rows = invFuels.isEmpty() ? 1 : (int) Math.ceil(invFuels.size() / (double) perRow);
        float invCardH = 29.0f + rows * (slotSize + slotGap) + 6.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, invCardH, 10.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.inv_fuels"),
                x + 12.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
        Component invHint = Component.translatable(
                isOmni ? "gui.etherloom.lantern.inv_hint_omni"
                        : (isPotion ? "gui.etherloom.lantern.inv_hint_potion"
                                : (isVerdant ? "gui.etherloom.lantern.inv_hint_verdant" : "gui.etherloom.lantern.inv_hint_normal"))
        );
        SmoothTextRenderer.drawRightAlignedString(graphics, invHint, x + w - 12.0f, y + 9.5f, FONT_TINY, false, EtherloomTheme.textMuted());

        if (invFuels.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.no_inv_fuel"),
                    x + 12.0f, y + 30.0f, FONT_SMALL, false, EtherloomTheme.textMuted());
        } else {
            String currentBoundId = (lantern.getItem() instanceof DomainLanternItem dl) ? dl.getBoundFuelId() : "";
            for (int i = 0; i < invFuels.size(); i++) {
                InvFuelEntry entry = invFuels.get(i);
                int col = i % perRow;
                int row = i / perRow;
                float sx = x + 12.0f + col * (slotSize + slotGap);
                float sy = y + 26.0f + row * (slotSize + slotGap);

                boolean selected = (entry.invSlot == selectedFuelInvSlot);
                boolean inView = sy + slotSize > clipTop && sy < clipBottom;
                boolean hover = inView && isHover(mouseX, mouseY, sx, sy, slotSize, slotSize);

                int sBg = selected ? EtherloomTheme.accentSoftFill() : (hover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
                int sBorder = selected ? EtherloomTheme.accentPrimary() : (hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder());
                SmoothVectorGui.drawRoundedCard(graphics, sx, sy, slotSize, slotSize, 6.5f, sBg, sBorder);

                graphics.renderItem(entry.stack, Math.round(sx + 4.5f), Math.round(sy + 4.5f));
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, 200.0f);
                if (entry.displayCount > 1) {
                    String cnt = formatCompactCount(entry.displayCount);
                    float cw = SmoothTextRenderer.measureWidth(cnt, 6.1f, true) + 5.0f;
                    SmoothVectorGui.fillRoundedRect(graphics, sx + slotSize - cw - 1.5f, sy + slotSize - 8.5f, cw, 7.5f, 3.5f, 0xCC0F172A);
                    SmoothTextRenderer.drawCenteredString(graphics, cnt, sx + slotSize - cw * 0.5f - 1.5f, sy + slotSize - 8.2f, 6.1f, true, 0xFFFFFFFF);
                }
                if (entry.fromBackpack) {
                    SmoothVectorGui.fillCircle(graphics, sx + 4.5f, sy + 4.5f, 2.5f, EtherloomTheme.emeraldFill());
                    SmoothVectorGui.strokeCircle(graphics, sx + 4.5f, sy + 4.5f, 2.5f, 0.5f, 0xFFFFFFFF);
                }
                Optional<LanternFuelType> entryNormalFuel = isOmni ? Optional.empty() : LanternGuiController.findMatchingNormalFuel(entry.stack);
                boolean switchesType = entryNormalFuel.isPresent() && !entryNormalFuel.get().id().equals(currentBoundId);
                if (switchesType) {
                    SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.5f, 0xFF000000 | entryNormalFuel.get().colorRgb());
                    SmoothVectorGui.strokeCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.5f, 0.5f, 0xFFFFFFFF);
                }
                graphics.pose().popPose();

                if (hover) {
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack));
                    if (entry.fromBackpack) {
                        lines.add(Component.translatable("gui.etherloom.lantern.tip.from_backpack", entry.displayCount));
                    }
                    if (switchesType) {
                        lines.add(Component.translatable("gui.etherloom.lantern.tip.switch_to_type", entryNormalFuel.get().shortName()));
                    }
                    queueTooltip(lines);
                }

                if (inView) {
                    final int invSlot = entry.invSlot;
                    regions.add(new InteractiveRegion(sx, sy, slotSize, slotSize, () -> {
                        if (this.selectedFuelInvSlot != invSlot) {
                            this.selectedFuelInvSlot = invSlot;
                            playUiClick(1.12f);
                        }
                    }));
                }
            }
        }

        y += invCardH + 7.0f;
        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "fuel_ambient_row", Component.translatable("gui.etherloom.lantern.row.ambient"),
                Component.translatable("gui.etherloom.lantern.tip.ambient"),
                fuelData.ambientParticles(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES));
        return y + 6.0f;
    }

    // ==================== TAB 2: DEEP DOMAIN TUNING DISPATCH ====================

    private float renderActiveTuneDomain(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        return switch (activeTuneDomain) {
            case "amethyst" -> renderAmethystTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, upgrades);
            case "blaze" -> renderBlazeTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, upgrades);
            case "soul" -> renderSoulTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, upgrades);
            case "sky" -> renderSkyTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, fuelData, upgrades);
            case "potion" -> renderPotionTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, lantern, upgrades);
            case "verdant" -> renderVerdantTab(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, lantern, upgrades);
            default -> y;
        };
    }

    // ==================== TAB 3: BENTO UPGRADE MATRIX ====================

    private float renderUpgradesBentoPage(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            ItemStack lantern,
            LanternUpgradeComponent upgrades
    ) {
        List<UpgradeEntry> entries = new ArrayList<>();
        if (isSelectedLanternOmni()) {
            int maxAmR = LanternUpgradeComponent.maxAmethystRadius(upgrades.amethystLevel());
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_AMETHYST, upgrades.amethystLevel(),
                    Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"),
                    upgrades.hasAmethystXray()
                            ? Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap_xray", maxAmR)
                            : Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap", maxAmR),
                    "amethyst"
            ));
            int maxSoulR = LanternUpgradeComponent.maxSoulRadius(upgrades.soulLevel());
            int maxSoulS = LanternUpgradeComponent.maxSoulStrength(upgrades.soulLevel());
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_SOUL, upgrades.soulLevel(),
                    Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                    Component.translatable("gui.etherloom.lantern.upgrade.soul_cap", maxSoulR, formatSoulStrength(maxSoulS)),
                    "soul"
            ));
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_BLAZE, upgrades.blazeLevel(),
                    Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                    Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap", LanternUpgradeComponent.maxBlazeRadius(upgrades.blazeLevel())),
                    "blaze"
            ));
        }
        if (hasSelectedSkyModule()) {
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_SKY, upgrades.skyLevel(),
                    Component.translatable("gui.etherloom.sky.upgrade_title"),
                    upgrades.isSkyPermanent()
                            ? Component.translatable("gui.etherloom.sky.upgrade_cap_perm")
                            : Component.translatable("gui.etherloom.sky.upgrade_cap",
                                    SkyFlightHudOverlay.formatHudDuration(LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel()), false)),
                    "sky"
            ));
        }
        if (hasSelectedPotionModule()) {
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_POTION_PLAYER, upgrades.potionPlayerLevel(),
                    Component.translatable("gui.etherloom.potion.upgrade_player_title"),
                    Component.translatable("gui.etherloom.potion.upgrade_player_cap", LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel())),
                    "potion"
            ));
            int eRad = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
            int eSlots = LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_POTION_ENEMY, upgrades.potionEnemyLevel(),
                    Component.translatable("gui.etherloom.potion.upgrade_enemy_title"),
                    upgrades.isPotionEnemyUnlocked()
                            ? Component.translatable("gui.etherloom.potion.upgrade_enemy_cap", eRad, eSlots)
                            : Component.translatable("gui.etherloom.potion.upgrade_enemy_locked"),
                    "potion"
            ));
        }
        if (hasSelectedVerdantModule()) {
            LanternVerdantComponent v = DomainLanternItem.getVerdantData(lantern);
            int maxRad = LanternVerdantComponent.maxRadius(v.level());
            entries.add(new UpgradeEntry(
                    LanternGuiController.DOMAIN_VERDANT, v.level(),
                    Component.translatable("gui.etherloom.verdant.upgrade_title"),
                    v.isAutoHarvestUnlocked()
                            ? Component.translatable("gui.etherloom.verdant.upgrade_cap_harvest", maxRad)
                            : Component.translatable("gui.etherloom.verdant.upgrade_cap", maxRad),
                    "verdant"
            ));
        }

        int cols = 2;
        float gap = 7.0f;
        float cardW = (w - gap) / cols;
        float cardH = 54.0f;
        for (int i = 0; i < entries.size(); i++) {
            UpgradeEntry e = entries.get(i);
            float cx = x + (i % cols) * (cardW + gap);
            float cy = y + (i / cols) * (cardH + gap);
            renderBentoUpgradeTile(graphics, mouseX, mouseY, clipTop, clipBottom, cx, cy, cardW, cardH, e);
        }
        int rows = (int) Math.ceil(entries.size() / (double) cols);
        return y + rows * (cardH + gap) + 4.0f;
    }

    private void renderBentoUpgradeTile(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            float h,
            UpgradeEntry entry
    ) {
        int rgb = EtherloomTheme.domainAccentRgb(entry.accentDomain);
        Item matItem = LanternGuiController.getUpgradeItem(entry.domainId);
        ItemStack matStack = new ItemStack(matItem);
        int owned = countClientInventory(matItem);
        int cost = LanternGuiController.getUpgradeCost(entry.level);
        int maxLvl = (entry.domainId == LanternGuiController.DOMAIN_SKY)
                ? LanternUpgradeComponent.SKY_MAX_LEVEL
                : LanternUpgradeComponent.MAX_LEVEL;
        boolean maxed = entry.level >= maxLvl;
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.getAbilities().instabuild;
        boolean canUpgrade = !maxed && (creative || owned >= cost);

        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.5f,
                EtherloomTheme.bentoTileFill(rgb, true, false, false),
                EtherloomTheme.bentoTileBorder(rgb, true, false, canUpgrade));

        SmoothVectorGui.fillRoundedRect(graphics, x + 8.0f, y + 9.0f, 22.0f, 22.0f, 6.5f,
                EtherloomTheme.bentoBadgeFill(rgb, true));
        drawScaledItem(graphics, matStack, x + 11.2f, y + 12.2f, 0.96f);

        String header = entry.title.getString() + "  Lv." + entry.level + "/" + maxLvl;
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(header, w - 40.0f, FONT_SMALL, true),
                x + 35.0f, y + 9.5f, FONT_SMALL, true, EtherloomTheme.textPrimary());
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(entry.capText.getString(), w - 40.0f, FONT_TINY, false),
                x + 35.0f, y + 21.5f, FONT_TINY, false, EtherloomTheme.textSecondary());

        float btnW = 50.0f;
        float btnH = 16.0f;
        float btnX = x + w - 8.0f - btnW;
        float btnY = y + h - 7.0f - btnH;

        if (!maxed) {
            String countStr = owned + "/" + cost;
            SmoothTextRenderer.drawString(graphics, countStr, x + 10.0f, btnY + 4.0f, FONT_TINY, true,
                    canUpgrade ? EtherloomTheme.bentoAccentText(rgb) : EtherloomTheme.dangerText());
        } else {
            SmoothTextRenderer.drawString(graphics, "★ MAX", x + 10.0f, btnY + 4.0f, FONT_TINY, true, EtherloomTheme.amberText());
        }

        Component btnLabel = maxed
                ? Component.translatable("gui.etherloom.lantern.btn.maxed")
                : Component.translatable("gui.etherloom.lantern.btn.upgrade");
        Component btnTip = maxed
                ? Component.translatable("gui.etherloom.lantern.feedback.max_level")
                : Component.translatable("gui.etherloom.lantern.tip.upgrade_cost", cost, matStack.getHoverName(), entry.level + 1);
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, btnX, btnY, btnW, btnH,
                btnLabel, btnTip,
                maxed ? PillStyle.DISABLED : (canUpgrade ? PillStyle.PRIMARY_BLUE : PillStyle.NEUTRAL),
                () -> sendControl(LanternGuiController.Action.UPGRADE_DOMAIN, entry.domainId, ""));
    }

    // ==================== DEEP DOMAIN DETAIL PANELS ====================

    private float renderAmethystTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        float initialY = y;
        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_amethyst", Component.translatable("gui.etherloom.lantern.row.enable_amethyst"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("amethyst"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "amethyst"));
        y += 6.5f;

        int maxAmethystR = LanternUpgradeComponent.maxAmethystRadius(upgrades.amethystLevel());
        Component amethystCap = upgrades.hasAmethystXray()
                ? Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap_xray", maxAmethystR)
                : Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap", maxAmethystR);
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_AMETHYST, upgrades.amethystLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"), amethystCap);
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 1,
                Component.translatable("gui.etherloom.lantern.ctrl.amethyst_radius"),
                Component.translatable("gui.etherloom.lantern.radius", upgrades.amethystRadius()).getString(),
                Component.translatable("gui.etherloom.lantern.ctrl.beam_note"),
                4, maxAmethystR, upgrades.amethystRadius(),
                val -> sendControl(LanternGuiController.Action.SET_AMETHYST_RADIUS, val, ""));
        y += 6.5f;

        this.colorCardOffsetFromTop = Math.max(0.0f, y - initialY - 6.0f);
        y = renderParticleColorCard(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, upgrades);
        y += 6.5f;

        List<String> tracked = upgrades.trackedOres();
        Map<String, Integer> oreColors = upgrades.oreColors();
        List<OreTrackingHelper.OreOption> filteredOres = filterOreOptions();

        int cols = 2;
        float chipGap = 5.5f;
        float chipW = (w - 24.0f - chipGap) / cols;
        float chipH = 22.0f;
        int oreRows = filteredOres.isEmpty() ? 1 : (int) Math.ceil(filteredOres.size() / (double) cols);
        float oreCardH = 34.0f + oreRows * (chipH + 4.5f) + 6.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, oreCardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        Component oreHeader = tracked.isEmpty()
                ? Component.translatable("gui.etherloom.lantern.ores.header_all", oreOptions.size())
                : Component.translatable("gui.etherloom.lantern.ores.header_selected", tracked.size());
        SmoothTextRenderer.drawString(graphics, oreHeader, x + 12.0f, y + 9.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - 66.0f, y + 6.5f, 54.0f, 16.5f,
                Component.translatable("gui.etherloom.lantern.ores.all_btn"),
                Component.translatable("gui.etherloom.lantern.tip.ores_all"),
                tracked.isEmpty() ? PillStyle.PRIMARY_BLUE : PillStyle.SOFT_BLUE,
                () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, ""));

        if (filteredOres.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.ores.no_match"),
                    x + 12.0f, y + 34.0f, FONT_SMALL, false, EtherloomTheme.textMuted());
        } else {
            for (int i = 0; i < filteredOres.size(); i++) {
                OreTrackingHelper.OreOption opt = filteredOres.get(i);
                int col = i % cols;
                int row = i / cols;
                float ox = x + 12.0f + col * (chipW + chipGap);
                float oy = y + 30.0f + row * (chipH + 4.5f);
                if (oy + chipH <= clipTop || oy >= clipBottom) {
                    continue;
                }

                boolean selected = tracked.contains(opt.key());
                boolean editingThisColor = opt.key().equals(editingOreColorKey);
                Integer customOreRgb = oreColors.get(opt.key());
                int effectiveRgb = customOreRgb != null
                        ? customOreRgb
                        : (upgrades.customParticleColor() >= 0 ? upgrades.customParticleColor() : opt.defaultColorRgb());

                float swatchCenterX = ox + chipW - 10.0f;
                float swatchCenterY = oy + chipH * 0.5f;
                boolean swatchHover = isHover(mouseX, mouseY, ox + chipW - 18.0f, oy + 2.0f, 16.0f, chipH - 4.0f);
                boolean chipHover = !swatchHover && isHover(mouseX, mouseY, ox, oy, chipW - 18.0f, chipH);

                int cBg = selected ? EtherloomTheme.accentSoftFill() : (chipHover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
                int cBorder = editingThisColor ? EtherloomTheme.accentPrimary() : (selected ? EtherloomTheme.accentPrimary() : (chipHover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder()));
                SmoothVectorGui.drawRoundedCard(graphics, ox, oy, chipW, chipH, 6.5f, cBg, cBorder);

                drawScaledItem(graphics, opt.icon(), ox + 4.0f, oy + 4.0f, 0.84f);

                String trimmed = SmoothTextRenderer.trimToWidth(opt.displayName().getString(), chipW - 44.0f, FONT_SMALL, selected);
                SmoothTextRenderer.drawString(graphics, trimmed, ox + 20.5f, oy + 6.5f, FONT_SMALL, selected,
                        selected ? EtherloomTheme.accentText() : EtherloomTheme.textPrimary());

                if (selected) {
                    SmoothVectorGui.drawCheckIcon(graphics, ox + chipW - 22.0f, oy + chipH * 0.5f, 4.2f, EtherloomTheme.accentPrimary());
                }

                if (editingThisColor || customOreRgb != null || swatchHover) {
                    SmoothVectorGui.strokeCircle(graphics, swatchCenterX, swatchCenterY, 5.2f,
                            editingThisColor ? 1.2f : 0.85f,
                            editingThisColor ? EtherloomTheme.accentPrimary() : (customOreRgb != null ? EtherloomTheme.accentPrimary() : EtherloomTheme.textMuted()));
                }
                SmoothVectorGui.fillCircle(graphics, swatchCenterX, swatchCenterY, 3.6f, 0xFF000000 | effectiveRgb);

                if (swatchHover) {
                    String hex = String.format("%06X", effectiveRgb);
                    Component tip = customOreRgb != null
                            ? Component.translatable("gui.etherloom.lantern.tip.ore_swatch_custom", hex)
                            : Component.translatable("gui.etherloom.lantern.tip.ore_swatch_default", opt.displayName());
                    queueTooltip(List.of(tip));
                } else if (chipHover) {
                    queueTooltip(List.of(opt.displayName(), Component.literal(opt.key())));
                }

                final String key = opt.key();
                regions.add(new InteractiveRegion(ox, oy, chipW - 18.0f, chipH,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, key)));
                regions.add(new InteractiveRegion(ox + chipW - 18.0f, oy, 18.0f, chipH, () -> {
                    this.editingOreColorKey = key;
                    this.contentScroll = Mth.clamp(this.colorCardOffsetFromTop, 0.0, this.contentMaxScroll);
                }));
            }
        }
        return y + oreCardH + 6.0f;
    }

    private float renderParticleColorCard(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        boolean editingSingleOre = !editingOreColorKey.isEmpty();
        OreTrackingHelper.OreOption targetOre = editingSingleOre ? findOreOption(editingOreColorKey) : null;
        if (editingSingleOre && targetOre == null) {
            editingOreColorKey = "";
            editingSingleOre = false;
        }

        if (!editingSingleOre) {
            boolean autoColor = upgrades.customParticleColor() < 0;
            int curColor = autoColor ? 0x8B5CF6 : upgrades.customParticleColor();
            int customOreCount = upgrades.oreColors().size();
            float cardH = autoColor ? 48.0f : 114.0f;
            SmoothVectorGui.drawBentoCard(graphics, x, y, w, cardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.color.global_title"),
                    x + 12.0f, y + 10.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

            float toggleX = x + w - 42.0f;
            float toggleY = y + 8.5f;
            renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, toggleX - 18.0f, y + 10.5f,
                    Component.translatable("gui.etherloom.lantern.tip.color_mode"));
            renderIosSwitch(graphics, dt, clipTop, clipBottom, "global_color", toggleX, toggleY, !autoColor,
                    () -> sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR,
                            autoColor ? 0x8B5CF6 : LanternUpgradeComponent.AUTO_PARTICLE_COLOR, ""));

            Component subHint = customOreCount > 0
                    ? Component.translatable("gui.etherloom.lantern.color.custom_count", customOreCount)
                    : Component.translatable("gui.etherloom.lantern.color.hint_per_ore");
            SmoothTextRenderer.drawString(graphics, subHint, x + 12.0f, y + 29.0f, FONT_TINY, false,
                    customOreCount > 0 ? EtherloomTheme.accentText() : EtherloomTheme.textMuted());

            if (!autoColor) {
                renderColorEditorControls(graphics, mouseX, mouseY, clipTop, clipBottom, x, y + 43.0f, w, curColor, "");
            }
            return y + cardH;
        }

        Integer customOreRgb = upgrades.oreColors().get(targetOre.key());
        boolean hasOverride = customOreRgb != null;
        int curColor = hasOverride
                ? customOreRgb
                : (upgrades.customParticleColor() >= 0 ? upgrades.customParticleColor() : targetOre.defaultColorRgb());

        float cardH = 104.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, cardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.accentPrimary());

        drawScaledItem(graphics, targetOre.icon(), x + 10.0f, y + 8.0f, 0.88f);
        Component title = Component.translatable("gui.etherloom.lantern.color.ore_title", targetOre.displayName());
        SmoothTextRenderer.drawString(graphics, SmoothTextRenderer.trimToWidth(title.getString(), w - 132.0f, FONT_BODY, true),
                x + 28.0f, y + 10.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

        float backW = 44.0f;
        float resetW = 46.0f;
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - backW - 10.0f, y + 7.0f, backW, 16.5f,
                Component.translatable("gui.etherloom.lantern.color.back_global"), null,
                PillStyle.NEUTRAL, () -> this.editingOreColorKey = "");

        final String oreKey = targetOre.key();
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - backW - resetW - 14.0f, y + 7.0f, resetW, 16.5f,
                Component.translatable("gui.etherloom.lantern.color.reset_ore"), null,
                hasOverride ? PillStyle.SOFT_BLUE : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.SET_ORE_COLOR, LanternUpgradeComponent.AUTO_PARTICLE_COLOR, oreKey));

        renderColorEditorControls(graphics, mouseX, mouseY, clipTop, clipBottom, x, y + 32.0f, w, curColor, oreKey);
        return y + cardH;
    }

    private void renderColorEditorControls(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom,
            float x, float py, float w, int curColor, String targetOreKey
    ) {
        SmoothVectorGui.drawRoundedCard(graphics, x + 12.0f, py, 24.0f, 14.0f, 7.0f, 0xFF000000 | curColor, EtherloomTheme.cardBorder());
        String hex = String.format("#%06X", curColor & 0xFFFFFF);
        SmoothTextRenderer.drawString(graphics, hex, x + 41.0f, py + 2.8f, FONT_TINY, true, EtherloomTheme.textSecondary());

        float dotX = x + 88.0f;
        for (int preset : COLOR_PRESETS) {
            boolean selected = (preset == (curColor & 0xFFFFFF));
            boolean inView = py + 14.0f > clipTop && py < clipBottom;
            boolean hover = inView && isHover(mouseX, mouseY, dotX, py, 14.0f, 14.0f);
            if (selected || hover) {
                SmoothVectorGui.strokeCircle(graphics, dotX + 7.0f, py + 7.0f, 6.2f, 1.1f,
                        selected ? EtherloomTheme.accentPrimary() : EtherloomTheme.textMuted());
            }
            SmoothVectorGui.fillCircle(graphics, dotX + 7.0f, py + 7.0f, 4.6f, 0xFF000000 | preset);
            if (inView) {
                final int col = preset;
                regions.add(new InteractiveRegion(dotX, py, 14.0f, 14.0f, () -> applyTargetColor(targetOreKey, col)));
            }
            dotX += 18.0f;
        }

        int r = (curColor >> 16) & 0xFF;
        int g = (curColor >> 8) & 0xFF;
        int b = curColor & 0xFF;
        float slX = x + 28.0f;
        float slW = w - 66.0f;
        renderRgbSlider(graphics, mouseX, clipTop, clipBottom, 0, "R", r, x + 12.0f, py + 20.0f, slX, slW, 0xFFEF4444, curColor, targetOreKey);
        renderRgbSlider(graphics, mouseX, clipTop, clipBottom, 1, "G", g, x + 12.0f, py + 34.5f, slX, slW, 0xFF10B981, curColor, targetOreKey);
        renderRgbSlider(graphics, mouseX, clipTop, clipBottom, 2, "B", b, x + 12.0f, py + 49.0f, slX, slW, 0xFF3B82F6, curColor, targetOreKey);
    }

    private void applyTargetColor(String targetOreKey, int rgb) {
        if (targetOreKey == null || targetOreKey.isEmpty()) {
            sendControl(LanternGuiController.Action.SET_PARTICLE_COLOR, rgb, "");
        } else {
            sendControl(LanternGuiController.Action.SET_ORE_COLOR, rgb, targetOreKey);
        }
    }

    private float renderBlazeTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_blaze", Component.translatable("gui.etherloom.lantern.row.enable_blaze"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("blaze"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "blaze"));
        y += 6.5f;

        int maxBlazeR = LanternUpgradeComponent.maxBlazeRadius(upgrades.blazeLevel());
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_BLAZE, upgrades.blazeLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap", maxBlazeR));
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 2,
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_radius"),
                Component.translatable("gui.etherloom.lantern.radius", upgrades.blazeRadius()).getString(),
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_desc"),
                2, maxBlazeR, upgrades.blazeRadius(),
                val -> sendControl(LanternGuiController.Action.SET_BLAZE_RADIUS, val, ""));
        y += 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "blaze_drop", Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_title"),
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_desc"),
                upgrades.blazeDropString(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_BLAZE_DROP_STRING));
        return y + 6.0f;
    }

    private float renderSoulTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_soul", Component.translatable("gui.etherloom.lantern.row.enable_soul"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("soul"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "soul"));
        y += 6.5f;

        int maxSoulR = LanternUpgradeComponent.maxSoulRadius(upgrades.soulLevel());
        int maxSoulS = LanternUpgradeComponent.maxSoulStrength(upgrades.soulLevel());
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_SOUL, upgrades.soulLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_cap", maxSoulR, formatSoulStrength(maxSoulS)));
        y += 6.5f;

        String soulRadText = pedestalPos.isPresent()
                ? Component.translatable("gui.etherloom.lantern.radius_pedestal",
                        upgrades.soulRadius(),
                        Math.round(upgrades.soulRadius() * SoulDomainFuel.PEDESTAL_RADIUS_MULTIPLIER)).getString()
                : Component.translatable("gui.etherloom.lantern.radius", upgrades.soulRadius()).getString();
        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 3,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius"),
                soulRadText,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius_desc"),
                4, maxSoulR, upgrades.soulRadius(),
                val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, ""));
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 4,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength"),
                formatSoulStrength(upgrades.soulStrength()),
                Component.translatable("gui.etherloom.lantern.ctrl.soul_strength_desc"),
                1, maxSoulS, upgrades.soulStrength(),
                val -> sendControl(LanternGuiController.Action.SET_SOUL_STRENGTH, val, ""));
        return y + 6.0f;
    }

    private float renderSkyChargeCard(
            GuiGraphics graphics, float x, float y, float w,
            LanternFuelComponent fuelData, LanternUpgradeComponent upgrades, boolean isOmniFused
    ) {
        boolean hasCore = isOmniFused || fuelData.autoRefuel();
        boolean isPermanent = upgrades.isSkyPermanent();
        int capTicks = isPermanent ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());
        int curTicks = isOmniFused ? fuelData.skyTicks() : fuelData.fuelTicks();
        float ratio = isPermanent
                ? 1.0f
                : (isOmniFused
                        ? (capTicks > 0 ? Mth.clamp(curTicks / (float) capTicks, 0.0f, 1.0f) : 0.0f)
                        : displayedFuelRatio);

        float cardH = 74.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, cardH, 9.5f, EtherloomTheme.cardFill(),
                hasCore ? EtherloomTheme.cardBorder() : EtherloomTheme.dangerSoftBorder());

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.charge_title"),
                x + 12.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());

        String timeStr = !hasCore
                ? Component.translatable("gui.etherloom.sky.status.no_core").getString()
                : (isPermanent
                        ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                        : SkyFlightHudOverlay.formatHudDuration(curTicks, false)
                                + " / " + SkyFlightHudOverlay.formatHudDuration(capTicks, false));
        SmoothTextRenderer.drawRightAlignedString(graphics, timeStr, x + w - 12.0f, y + 9.5f, FONT_SMALL, true,
                hasCore ? EtherloomTheme.accentText() : EtherloomTheme.dangerText());

        float barX = x + 12.0f;
        float barY = y + 25.5f;
        float barW = w - 24.0f;
        float barH = 6.5f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, barY, barW, barH, barH * 0.5f, EtherloomTheme.trackBg());
        float fillW = hasCore ? (barW * ratio) : 0.0f;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillGradientRoundedRect(graphics, barX, barY, Math.max(barH, fillW), barH, barH * 0.5f,
                    0xFF38BDF8, 0xFF6366F1, true);
        }

        int feathers = countClientInventory(Items.FEATHER) + (fuelData.backpackLink() ? backpackSync.feathers() : 0);
        int compressed = countClientInventory(LanternItems.COMPRESSED_FEATHER.get())
                + (fuelData.backpackLink() ? backpackSync.compressedFeathers() : 0);
        String featherTxt = Component.translatable("gui.etherloom.sky.inv_feathers", feathers).getString();
        float fw = SmoothTextRenderer.measureWidth(featherTxt, FONT_TINY, true) + 12.0f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, y + 38.5f, fw, 14.0f, 7.0f, EtherloomTheme.accentSoftFill());
        SmoothTextRenderer.drawCenteredString(graphics, featherTxt, barX + fw * 0.5f, y + 41.2f, FONT_TINY, true, EtherloomTheme.accentText());

        String compTxt = Component.translatable("gui.etherloom.sky.inv_compressed", compressed).getString();
        float cw = SmoothTextRenderer.measureWidth(compTxt, FONT_TINY, true) + 12.0f;
        float compX = barX + fw + 5.0f;
        SmoothVectorGui.fillRoundedRect(graphics, compX, y + 38.5f, cw, 14.0f, 7.0f, EtherloomTheme.bentoBadgeFill(0x38BDF8, true));
        SmoothTextRenderer.drawCenteredString(graphics, compTxt, compX + cw * 0.5f, y + 41.2f, FONT_TINY, true, EtherloomTheme.bentoAccentText(0x38BDF8));

        Component ruleLine = Component.translatable(
                !hasCore ? "gui.etherloom.sky.rule_need_core"
                        : (upgrades.skyLevel() == 0 ? "gui.etherloom.sky.rule_auto_lv0" : "gui.etherloom.sky.rule_auto")
        );
        SmoothTextRenderer.drawString(graphics, ruleLine, barX, y + 57.0f, FONT_TINY, false,
                hasCore ? EtherloomTheme.textSecondary() : EtherloomTheme.dangerText());

        return y + cardH + 6.0f;
    }

    private float renderSkyTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            LanternFuelComponent fuelData, LanternUpgradeComponent upgrades
    ) {
        if (isSelectedLanternOmni()) {
            y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "tab_eff_sky", Component.translatable("gui.etherloom.lantern.row.enable_sky"),
                    Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                    upgrades.isEffectEnabled("sky"),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "sky"));
            y += 6.5f;
            y = renderSkyChargeCard(graphics, x, y, w, fuelData, upgrades, true);
            y += 1.0f;
        }

        Component capLabel = upgrades.isSkyPermanent()
                ? Component.translatable("gui.etherloom.sky.upgrade_cap_perm")
                : Component.translatable("gui.etherloom.sky.upgrade_cap",
                        SkyFlightHudOverlay.formatHudDuration(LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel()), false));
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_SKY, upgrades.skyLevel(),
                Component.translatable("gui.etherloom.sky.upgrade_title"), capLabel);
        y += 6.5f;

        boolean featherFirst = EtherloomConfig.isSkyLastQuarterFeatherFirst();
        float prioH = 34.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, prioH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.cfg_priority"),
                x + 13.0f, y + 11.5f, FONT_BODY, false, EtherloomTheme.textPrimary());

        float pillW = 54.0f;
        float pillH = 18.0f;
        float pillY = y + (prioH - pillH) * 0.5f;
        float rightPillX = x + w - 10.0f - pillW;
        float leftPillX = rightPillX - 4.0f - pillW;
        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, leftPillX - 16.0f, y + 11.0f,
                Component.translatable("gui.etherloom.sky.cfg_priority_tip"));

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, leftPillX, pillY, pillW, pillH,
                Component.translatable("gui.etherloom.sky.priority_compressed"), null,
                !featherFirst ? PillStyle.PRIMARY_BLUE : PillStyle.NEUTRAL,
                () -> {
                    EtherloomConfig.setSkyLastQuarterPriority(EtherloomConfig.PRIORITY_COMPRESSED_FIRST);
                    sendControl(LanternGuiController.Action.SET_SKY_LAST_QUARTER_PRIORITY, 0, EtherloomConfig.PRIORITY_COMPRESSED_FIRST);
                });
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, rightPillX, pillY, pillW, pillH,
                Component.translatable("gui.etherloom.sky.priority_feather"), null,
                featherFirst ? PillStyle.PRIMARY_BLUE : PillStyle.NEUTRAL,
                () -> {
                    EtherloomConfig.setSkyLastQuarterPriority(EtherloomConfig.PRIORITY_FEATHER_FIRST);
                    sendControl(LanternGuiController.Action.SET_SKY_LAST_QUARTER_PRIORITY, 0, EtherloomConfig.PRIORITY_FEATHER_FIRST);
                });
        y += prioH + 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "sky_overflow_fallback", Component.translatable("gui.etherloom.sky.cfg_overflow"),
                Component.translatable("gui.etherloom.sky.cfg_overflow_tip"),
                EtherloomConfig.isSkyOverflowCompressedFallback(),
                () -> {
                    boolean next = !EtherloomConfig.isSkyOverflowCompressedFallback();
                    EtherloomConfig.setSkyOverflowCompressedFallback(next);
                    sendControl(LanternGuiController.Action.SET_SKY_OVERFLOW_FALLBACK, next ? 1 : 0, "");
                });
        y += 6.5f;

        int hudX = EtherloomConfig.getFlightHudX();
        int hudY = EtherloomConfig.getFlightHudY();
        int hudScale = EtherloomConfig.getFlightHudScale();

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 5,
                Component.translatable("gui.etherloom.sky.hud_pos_x"), hudX + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"), 0, 100, hudX,
                val -> EtherloomConfig.setFlightHudPosition(val, EtherloomConfig.getFlightHudY()));
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 6,
                Component.translatable("gui.etherloom.sky.hud_pos_y"), hudY + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"), 0, 100, hudY,
                val -> EtherloomConfig.setFlightHudPosition(EtherloomConfig.getFlightHudX(), val));
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 7,
                Component.translatable("gui.etherloom.sky.hud_scale"), hudScale + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"), 50, 200, hudScale, 5,
                EtherloomConfig::setFlightHudScale);
        y += 6.5f;

        float presetCardH = 50.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, presetCardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_presets_title"),
                x + 12.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
        SmoothTextRenderer.drawRightAlignedString(graphics, Component.translatable("gui.etherloom.sky.hud_synced_badge"),
                x + w - 12.0f, y + 9.5f, FONT_TINY, false, EtherloomTheme.accentText());

        float by = y + 24.5f;
        float bh = 18.5f;
        float gap = 4.5f;
        float bx = x + 12.0f;
        float totalW = w - 24.0f;
        float dragW = 70.0f;
        float presetW = (totalW - dragW - gap * 4.0f) / 4.0f;

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, bx, by, presetW, bh,
                Component.translatable("gui.etherloom.sky.preset_hotbar"), null, PillStyle.NEUTRAL,
                () -> EtherloomConfig.setFlightHudPosition(50, 82));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, bx + (presetW + gap), by, presetW, bh,
                Component.translatable("gui.etherloom.sky.preset_top"), null, PillStyle.NEUTRAL,
                () -> EtherloomConfig.setFlightHudPosition(50, 5));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, bx + (presetW + gap) * 2.0f, by, presetW, bh,
                Component.translatable("gui.etherloom.sky.preset_tl"), null, PillStyle.NEUTRAL,
                () -> EtherloomConfig.setFlightHudPosition(2, 5));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, bx + (presetW + gap) * 3.0f, by, presetW, bh,
                Component.translatable("gui.etherloom.sky.preset_tr"), null, PillStyle.NEUTRAL,
                () -> EtherloomConfig.setFlightHudPosition(98, 5));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - 12.0f - dragW, by, dragW, bh,
                Component.translatable("gui.etherloom.sky.hud_drag_btn"),
                Component.translatable("gui.etherloom.sky.hud_sync_tip"),
                PillStyle.PRIMARY_BLUE,
                () -> Minecraft.getInstance().setScreen(new SkyHudPositionScreen(this)));
        return y + presetCardH + 6.0f;
    }

    private float renderPotionTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            ItemStack lantern, LanternUpgradeComponent upgrades
    ) {
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lantern);

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "pot_player_mod", Component.translatable("gui.etherloom.potion.row.player_module"),
                Component.translatable("gui.etherloom.potion.tip.player_module"),
                potions.playerModuleEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE));
        y += 6.5f;

        int maxPlayerSlots = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel());
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_POTION_PLAYER, upgrades.potionPlayerLevel(),
                Component.translatable("gui.etherloom.potion.upgrade_player_title"),
                Component.translatable("gui.etherloom.potion.upgrade_player_cap", maxPlayerSlots));
        y += 6.5f;

        y = renderStoredPotionGridCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                Component.translatable("gui.etherloom.potion.player_slots_title", potions.playerPotions().size(), maxPlayerSlots),
                Component.translatable("gui.etherloom.potion.empty_player_hint"),
                potions.playerPotions(), false);
        y += 6.5f;

        boolean enemyUnlocked = upgrades.isPotionEnemyUnlocked();
        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "pot_enemy_mod", Component.translatable("gui.etherloom.potion.row.enemy_module"),
                Component.translatable("gui.etherloom.potion.tip.enemy_module"),
                enemyUnlocked && potions.enemyModuleEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_ENEMY_MODULE));
        y += 6.5f;

        int enemyRadius = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
        int maxEnemySlots = LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_POTION_ENEMY, upgrades.potionEnemyLevel(),
                Component.translatable("gui.etherloom.potion.upgrade_enemy_title"),
                enemyUnlocked
                        ? Component.translatable("gui.etherloom.potion.upgrade_enemy_cap", enemyRadius, maxEnemySlots)
                        : Component.translatable("gui.etherloom.potion.upgrade_enemy_locked"));
        y += 6.5f;

        if (enemyUnlocked) {
            y = renderStoredPotionGridCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                    Component.translatable("gui.etherloom.potion.enemy_slots_title", potions.enemyPotions().size(), maxEnemySlots, enemyRadius),
                    Component.translatable("gui.etherloom.potion.empty_enemy_hint"),
                    potions.enemyPotions(), true);
            y += 6.5f;
        }

        List<InvFuelEntry> invPotions = collectInventoryPotions();
        if (selectedPotionInvSlot >= 0) {
            boolean stillPresent = invPotions.stream().anyMatch(e -> e.invSlot == selectedPotionInvSlot);
            if (!stillPresent) {
                selectedPotionInvSlot = invPotions.isEmpty() ? -1 : invPotions.getFirst().invSlot;
            }
        } else if (!invPotions.isEmpty()) {
            selectedPotionInvSlot = invPotions.getFirst().invSlot;
        }

        float slotSize = 25.0f;
        float slotGap = 5.0f;
        int perRow = Math.max(1, (int) ((w - 24.0f + slotGap) / (slotSize + slotGap)));
        int rows = invPotions.isEmpty() ? 1 : (int) Math.ceil(invPotions.size() / (double) perRow);
        float invCardH = 31.0f + rows * (slotSize + slotGap) + 6.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, invCardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.inv_title"),
                x + 12.0f, y + 9.5f, FONT_BODY, true, EtherloomTheme.textPrimary());

        boolean hasSelected = selectedPotionInvSlot >= 0;
        ItemStack selectedPotionStack = ItemStack.EMPTY;
        if (hasSelected) {
            for (InvFuelEntry e : invPotions) {
                if (e.invSlot == selectedPotionInvSlot) {
                    selectedPotionStack = e.stack;
                    break;
                }
            }
        }
        boolean stacksIntoExistingEnemy = enemyUnlocked && !selectedPotionStack.isEmpty()
                && potions.findMatchingEnemySlot(selectedPotionStack) >= 0;
        boolean canAddEnemy = hasSelected && enemyUnlocked
                && (stacksIntoExistingEnemy || potions.enemyPotions().size() < maxEnemySlots);

        float btnH = 16.5f;
        float btnW = 58.0f;
        float enemyBtnX = x + w - 10.0f - btnW;
        float playerBtnX = enemyBtnX - 4.0f - btnW;
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, playerBtnX, y + 6.5f, btnW, btnH,
                Component.translatable("gui.etherloom.potion.btn.add_player"),
                Component.translatable("gui.etherloom.potion.tip.no_consume"),
                hasSelected ? PillStyle.PRIMARY_BLUE : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.ADD_POTION_SLOT, selectedPotionInvSlot, "player"));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, enemyBtnX, y + 6.5f, btnW, btnH,
                Component.translatable(stacksIntoExistingEnemy ? "gui.etherloom.potion.btn.stack_enemy" : "gui.etherloom.potion.btn.add_enemy"),
                Component.translatable("gui.etherloom.potion.tip.enemy_stack_rule"),
                canAddEnemy ? (stacksIntoExistingEnemy ? PillStyle.PRIMARY_BLUE : PillStyle.SOFT_BLUE) : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.ADD_POTION_SLOT, selectedPotionInvSlot, "enemy"));

        if (invPotions.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.no_inv_potions"),
                    x + 12.0f, y + 32.0f, FONT_SMALL, false, EtherloomTheme.textMuted());
        } else {
            for (int i = 0; i < invPotions.size(); i++) {
                InvFuelEntry entry = invPotions.get(i);
                int col = i % perRow;
                int row = i / perRow;
                float sx = x + 12.0f + col * (slotSize + slotGap);
                float sy = y + 28.0f + row * (slotSize + slotGap);
                if (sy + slotSize <= clipTop || sy >= clipBottom) {
                    continue;
                }
                boolean selected = (entry.invSlot == selectedPotionInvSlot);
                boolean instant = PotionDomainHelper.hasInstantEffect(entry.stack);
                boolean hover = isHover(mouseX, mouseY, sx, sy, slotSize, slotSize);

                int sBg = selected ? (instant ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.accentSoftFill())
                        : (hover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill());
                int sBorder = selected ? (instant ? EtherloomTheme.dangerText() : EtherloomTheme.accentPrimary())
                        : (instant ? EtherloomTheme.dangerSoftBorder() : (hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder()));
                SmoothVectorGui.drawRoundedCard(graphics, sx, sy, slotSize, slotSize, 6.5f, sBg, sBorder);

                graphics.renderItem(entry.stack, Math.round(sx + 4.5f), Math.round(sy + 4.5f));
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, 200.0f);
                if (entry.stack.getCount() > 1) {
                    String cnt = String.valueOf(entry.stack.getCount());
                    float cw = SmoothTextRenderer.measureWidth(cnt, 6.1f, true) + 5.0f;
                    SmoothVectorGui.fillRoundedRect(graphics, sx + slotSize - cw - 1.5f, sy + slotSize - 8.5f, cw, 7.5f, 3.5f, 0xCC0F172A);
                    SmoothTextRenderer.drawCenteredString(graphics, cnt, sx + slotSize - cw * 0.5f - 1.5f, sy + slotSize - 8.2f, 6.1f, true, 0xFFFFFFFF);
                }
                if (instant) {
                    SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.6f, EtherloomTheme.dangerText());
                }
                graphics.pose().popPose();

                if (hover) {
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack));
                    if (instant) {
                        lines.add(Component.translatable("gui.etherloom.potion.feedback.instant_forbidden"));
                    }
                    queueTooltip(lines);
                }

                final int invSlot = entry.invSlot;
                regions.add(new InteractiveRegion(sx, sy, slotSize, slotSize, () -> this.selectedPotionInvSlot = invSlot));
            }
        }
        return y + invCardH + 6.0f;
    }

    private float renderStoredPotionGridCard(
            GuiGraphics graphics, int mouseX, int mouseY, float clipTop, float clipBottom,
            float x, float y, float w, Component title, Component emptyHint,
            List<LanternPotionComponent.StoredPotionEntry> entries, boolean isEnemy
    ) {
        int cols = 2;
        float gap = 5.5f;
        float cellW = (w - 24.0f - gap) / cols;
        float cellH = isEnemy ? 31.0f : 26.0f;
        int rows = entries.isEmpty() ? 1 : (int) Math.ceil(entries.size() / (double) cols);
        float cardH = entries.isEmpty() ? 46.0f : (28.0f + rows * (cellH + 4.5f) + 5.0f);
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, cardH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        SmoothTextRenderer.drawString(graphics, title, x + 12.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
        if (entries.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, emptyHint, x + 12.0f, y + 27.5f, FONT_SMALL, false, EtherloomTheme.textMuted());
            return y + cardH;
        }

        String sideArg = isEnemy ? "enemy" : "player";
        for (int i = 0; i < entries.size(); i++) {
            LanternPotionComponent.StoredPotionEntry entry = entries.get(i);
            int col = i % cols;
            int row = i / cols;
            float cx = x + 12.0f + col * (cellW + gap);
            float cy = y + 26.0f + row * (cellH + 4.5f);
            if (cy + cellH <= clipTop || cy >= clipBottom) {
                continue;
            }
            boolean on = entry.enabled();
            int potRgb = PotionDomainHelper.getPotionColorRgb(entry.stack());
            float removeX = cx + cellW - 15.0f;
            float removeY = cy + (cellH - 12.0f) * 0.5f;
            float toggleX = removeX - 15.0f;
            float toggleY = cy + (cellH - 12.0f) * 0.5f;

            boolean removeHover = isHover(mouseX, mouseY, removeX, removeY, 12.0f, 12.0f);
            boolean toggleHover = !removeHover && isHover(mouseX, mouseY, toggleX, toggleY, 12.0f, 12.0f);
            boolean bodyHover = !removeHover && !toggleHover && isHover(mouseX, mouseY, cx, cy, cellW - 32.0f, cellH);

            SmoothVectorGui.drawRoundedCard(graphics, cx, cy, cellW, cellH, 6.5f,
                    EtherloomTheme.bentoTileFill(potRgb, on, false, bodyHover),
                    EtherloomTheme.bentoTileBorder(potRgb, on, false, bodyHover));

            drawScaledItem(graphics, entry.stack(), cx + 4.0f, cy + (cellH - 13.6f) * 0.5f, 0.85f);

            String summary = SmoothTextRenderer.trimToWidth(
                    PotionDomainHelper.formatShortEffectSummary(entry.stack()), cellW - 52.0f, FONT_SMALL, on);
            if (isEnemy) {
                SmoothTextRenderer.drawString(graphics, summary, cx + 21.0f, cy + 4.8f, FONT_SMALL, on,
                        on ? EtherloomTheme.textPrimary() : EtherloomTheme.textMuted());
                int pct = LanternPotionComponent.enemyDurationPercent(entry.count());
                SmoothTextRenderer.drawString(graphics, "×" + entry.count() + " · " + pct + "%", cx + 21.0f, cy + 16.5f,
                        FONT_TINY, true, on ? EtherloomTheme.accentText() : EtherloomTheme.textMuted());
            } else {
                SmoothTextRenderer.drawString(graphics, summary, cx + 21.0f,
                        cy + (cellH - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                        FONT_SMALL, on, on ? EtherloomTheme.textPrimary() : EtherloomTheme.textMuted());
            }

            SmoothVectorGui.fillCircle(graphics, toggleX + 6.0f, toggleY + 6.0f, 5.5f,
                    toggleHover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill());
            SmoothVectorGui.fillCircle(graphics, toggleX + 6.0f, toggleY + 6.0f, 2.8f,
                    on ? (0xFF000000 | potRgb) : EtherloomTheme.textMuted());

            SmoothVectorGui.fillCircle(graphics, removeX + 6.0f, removeY + 6.0f, 5.5f,
                    removeHover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill());
            SmoothVectorGui.drawCloseIcon(graphics, removeX + 6.0f, removeY + 6.0f, 2.4f, 0.85f,
                    removeHover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary());

            if (removeHover) {
                queueTooltip(List.of(Component.translatable(
                        (isEnemy && entry.count() > 1) ? "gui.etherloom.potion.tip.remove_stacked" : "gui.etherloom.potion.tip.remove")));
            } else if (toggleHover) {
                queueTooltip(List.of(Component.translatable(on ? "gui.etherloom.potion.tip.toggle_off" : "gui.etherloom.potion.tip.toggle_on")));
            } else if (bodyHover) {
                List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack()));
                if (isEnemy) {
                    lines.add(Component.translatable("gui.etherloom.potion.tip.enemy_stack_info",
                            entry.count(), LanternPotionComponent.enemyDurationPercent(entry.count())));
                }
                queueTooltip(lines);
            }

            final int idx = i;
            final boolean stackedEnemy = isEnemy && entry.count() > 1;
            regions.add(new InteractiveRegion(toggleX, toggleY, 12.0f, 12.0f,
                    () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_SLOT, idx, sideArg)));
            regions.add(new InteractiveRegion(removeX, removeY, 12.0f, 12.0f, () -> {
                String removeArg = (stackedEnemy && Screen.hasShiftDown()) ? "enemy_all" : sideArg;
                sendControl(LanternGuiController.Action.REMOVE_POTION_SLOT, idx, removeArg);
            }));
        }
        return y + cardH;
    }

    private float renderVerdantTab(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            ItemStack lantern, LanternUpgradeComponent upgrades
    ) {
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lantern);

        float noticeH = 26.0f;
        boolean onPedestal = pedestalPos.isPresent();
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, noticeH, 8.0f,
                onPedestal ? EtherloomTheme.emeraldSoftFill() : EtherloomTheme.amberSoftFill(),
                onPedestal ? EtherloomTheme.emeraldSoftBorder() : EtherloomTheme.amberSoftBorder());
        SmoothVectorGui.fillCircle(graphics, x + 13.0f, y + noticeH * 0.5f, 3.0f,
                onPedestal ? EtherloomTheme.emeraldFill() : 0xFFF59E0B);
        SmoothTextRenderer.drawString(graphics, Component.translatable(
                        onPedestal ? "gui.etherloom.verdant.pedestal_active_banner" : "gui.etherloom.verdant.pedestal_required_banner"),
                x + 21.0f, y + 8.0f, FONT_SMALL, true,
                onPedestal ? EtherloomTheme.emeraldText() : EtherloomTheme.amberText());
        y += noticeH + 6.5f;

        if (isSelectedLanternOmni()) {
            y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "tab_eff_verdant", Component.translatable("gui.etherloom.lantern.row.enable_verdant"),
                    Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                    upgrades.isEffectEnabled("verdant"),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "verdant"));
            y += 6.5f;
        }

        int maxRad = LanternVerdantComponent.maxRadius(verdant.level());
        y = renderUpgradeCard(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_VERDANT, verdant.level(),
                Component.translatable("gui.etherloom.verdant.upgrade_title"),
                verdant.isAutoHarvestUnlocked()
                        ? Component.translatable("gui.etherloom.verdant.upgrade_cap_harvest", maxRad)
                        : Component.translatable("gui.etherloom.verdant.upgrade_cap", maxRad));
        y += 6.5f;

        y = renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w, 8,
                Component.translatable("gui.etherloom.verdant.ctrl_radius"),
                Component.translatable("gui.etherloom.lantern.radius", verdant.radius()).getString(),
                Component.translatable("gui.etherloom.verdant.ctrl_radius_desc"),
                4, maxRad, verdant.radius(),
                val -> sendControl(LanternGuiController.Action.SET_VERDANT_RADIUS, val, ""));
        y += 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_growth", Component.translatable("gui.etherloom.verdant.row.growth"),
                Component.translatable("gui.etherloom.verdant.tip.growth"),
                verdant.growthEnabled(), () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_GROWTH));
        y += 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_satiation", Component.translatable("gui.etherloom.verdant.row.satiation"),
                Component.translatable("gui.etherloom.verdant.tip.satiation"),
                verdant.satiationEnabled(), () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_SATIATION));
        y += 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_harvest", Component.translatable("gui.etherloom.verdant.row.harvest"),
                Component.translatable(verdant.isAutoHarvestUnlocked() ? "gui.etherloom.verdant.tip.harvest" : "gui.etherloom.verdant.tip.harvest_locked"),
                verdant.isAutoHarvestActive(), () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_HARVEST));
        y += 6.5f;

        y = renderToggleSettingRow(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_trample", Component.translatable("gui.etherloom.verdant.row.trample"),
                Component.translatable("gui.etherloom.verdant.tip.trample"),
                verdant.preventTrample(), () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_TRAMPLE));
        y += 6.5f;

        float chestH = 48.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, chestH, 9.5f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothVectorGui.fillCircle(graphics, x + 15.0f, y + 14.0f, 3.2f, verdant.hasBoundChest() ? EtherloomTheme.emeraldFill() : EtherloomTheme.textMuted());
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.verdant.chest_title"),
                x + 23.0f, y + 9.0f, FONT_BODY, true, EtherloomTheme.textPrimary());

        if (verdant.hasBoundChest()) {
            BlockPos bp = verdant.boundPos();
            String shortDim = verdant.boundDim().contains(":")
                    ? verdant.boundDim().substring(verdant.boundDim().indexOf(':') + 1)
                    : verdant.boundDim();
            SmoothTextRenderer.drawString(graphics,
                    Component.translatable("gui.etherloom.verdant.chest_coords", bp.getX(), bp.getY(), bp.getZ(), shortDim),
                    x + 12.0f, y + 27.0f, FONT_SMALL, false, EtherloomTheme.emeraldText());

            float clrW = 54.0f;
            renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - clrW - 10.0f, y + 15.0f, clrW, 18.0f,
                    Component.translatable("gui.etherloom.verdant.btn.clear_chest"),
                    Component.translatable("gui.etherloom.verdant.tip.clear_chest"),
                    PillStyle.NEUTRAL, () -> sendControl(LanternGuiController.Action.CLEAR_VERDANT_CHEST));
        } else {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.verdant.chest_unbound"),
                    x + 12.0f, y + 27.0f, FONT_SMALL, false, EtherloomTheme.textSecondary());
        }
        return y + chestH + 6.0f;
    }

    // ==================== REUSABLE THEME-AWARE BENTO WIDGETS ====================

    private float renderToggleSettingRow(
            GuiGraphics graphics, int mouseX, int mouseY, float dt,
            float x, float y, float w, float clipTop, float clipBottom,
            String switchKey, Component title, Component infoTooltip,
            boolean state, Runnable onToggle
    ) {
        float h = 34.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawString(graphics, title, x + 13.0f, y + 11.5f, FONT_BODY, false, EtherloomTheme.textPrimary());

        float toggleX = x + w - 42.0f;
        float toggleY = y + 9.0f;
        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, toggleX - 18.0f, y + 11.0f, infoTooltip);
        renderIosSwitch(graphics, dt, clipTop, clipBottom, switchKey, toggleX, toggleY, state, onToggle);
        return y + h;
    }

    private float renderSliderSettingRow(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom,
            float x, float y, float w, int sliderId,
            Component title, String valueText, Component infoTooltip,
            int minVal, int maxVal, int currentVal,
            java.util.function.IntConsumer onValueChange
    ) {
        return renderSliderSettingRow(graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                sliderId, title, valueText, infoTooltip, minVal, maxVal, currentVal, 1, onValueChange);
    }

    private float renderSliderSettingRow(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom,
            float x, float y, float w, int sliderId,
            Component title, String valueText, Component infoTooltip,
            int minVal, int maxVal, int currentVal, int step,
            java.util.function.IntConsumer onValueChange
    ) {
        float h = 50.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());
        SmoothTextRenderer.drawString(graphics, title, x + 12.0f, y + 9.0f, FONT_BODY, false, EtherloomTheme.textPrimary());

        float valW = SmoothTextRenderer.measureWidth(valueText, FONT_TINY, true) + 12.0f;
        float valX = x + w - valW - 11.0f;
        SmoothVectorGui.fillRoundedRect(graphics, valX, y + 7.5f, valW, 14.0f, 7.0f, EtherloomTheme.accentSoftFill());
        SmoothTextRenderer.drawCenteredString(graphics, valueText, valX + valW * 0.5f, y + 10.3f, FONT_TINY, true, EtherloomTheme.accentText());

        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, valX - 16.0f, y + 8.5f, infoTooltip);

        float rowY = y + 27.5f;
        float minusX = x + 12.0f;
        float plusX = x + w - 28.0f;
        float trackX = minusX + 22.0f;
        float trackW = plusX - trackX - 6.0f;

        boolean canDec = currentVal > minVal;
        boolean canInc = currentVal < maxVal;
        boolean inView = rowY + 16.0f > clipTop && rowY < clipBottom;

        drawMiniStepBtn(graphics, mouseX, mouseY, inView, minusX, rowY, false, canDec,
                () -> onValueChange.accept(Math.max(minVal, currentVal - step)));
        drawMiniStepBtn(graphics, mouseX, mouseY, inView, plusX, rowY, true, canInc,
                () -> onValueChange.accept(Math.min(maxVal, currentVal + step)));

        float trackY = rowY + 5.5f;
        SmoothVectorGui.fillRoundedRect(graphics, trackX, trackY, trackW, 5.0f, 2.5f, EtherloomTheme.trackBg());
        float targetRatio = maxVal > minVal ? Mth.clamp((currentVal - minVal) / (float) (maxVal - minVal), 0.0f, 1.0f) : 1.0f;
        float animRatio = UiMotion.animateKey(sliderAnims, "sl_row_" + sliderId, targetRatio, 22.0f, frameDt);
        float fillW = trackW * animRatio;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillGradientRoundedRect(graphics, trackX, trackY, Math.max(5.0f, fillW), 5.0f, 2.5f,
                    EtherloomTheme.accentPrimary(), 0xFF60A5FA, true);
        }
        boolean sliderHover = inView && (activeSliderId == sliderId || isHover(mouseX, mouseY, trackX - 4.0f, rowY, trackW + 8.0f, 16.0f));
        float knobBoost = UiMotion.animateKey(hoverAnims, "sl_row_k_" + sliderId, sliderHover ? 1.0f : 0.0f, 18.0f, frameDt);
        float outerR = Mth.lerp(knobBoost, 5.4f, 6.4f);
        float innerR = Mth.lerp(knobBoost, 3.4f, 4.0f);
        float knobCx = trackX + Mth.clamp(fillW, 5.0f, trackW - 5.0f);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 3.2f, outerR + 0.35f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, outerR, EtherloomTheme.accentPrimary());
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, innerR, 0xFFFFFFFF);

        if (inView && maxVal > minVal) {
            sliderTracks.add(new SliderTrack(sliderId, trackX, rowY, trackW, 16.0f, minVal, maxVal, onValueChange));
        }
        return y + h;
    }

    private float renderUpgradeCard(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom,
            float x, float y, float w,
            int domainId, int level, Component title, Component capText
    ) {
        float h = 46.0f;
        SmoothVectorGui.drawBentoCard(graphics, x, y, w, h, 9.0f, EtherloomTheme.cardFill(), EtherloomTheme.cardBorder());

        Item matItem = LanternGuiController.getUpgradeItem(domainId);
        ItemStack matStack = new ItemStack(matItem);
        int owned = countClientInventory(matItem);
        int cost = LanternGuiController.getUpgradeCost(level);
        int maxLvl = (domainId == LanternGuiController.DOMAIN_SKY)
                ? LanternUpgradeComponent.SKY_MAX_LEVEL
                : LanternUpgradeComponent.MAX_LEVEL;
        boolean maxed = level >= maxLvl;
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.getAbilities().instabuild;
        boolean canUpgrade = !maxed && (creative || owned >= cost);

        SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, y + 11.0f, 24.0f, 24.0f, 7.0f,
                EtherloomTheme.accentSoftFill(), EtherloomTheme.accentSoftBorder());
        graphics.renderItem(matStack, Math.round(x + 14.0f), Math.round(y + 15.0f));

        String header = title.getString() + "  Lv." + level + "/" + maxLvl;
        SmoothTextRenderer.drawString(graphics, header, x + 40.0f, y + 10.0f, FONT_BODY, true, EtherloomTheme.textPrimary());
        SmoothTextRenderer.drawString(graphics, capText, x + 40.0f, y + 24.5f, FONT_TINY, false, EtherloomTheme.textSecondary());

        float btnW = 54.0f;
        float btnH = 20.0f;
        float btnX = x + w - btnW - 10.0f;
        float btnY = y + 13.0f;

        if (!maxed) {
            SmoothTextRenderer.drawRightAlignedString(graphics, owned + "/" + cost, btnX - 7.0f, y + 18.5f, FONT_SMALL, true,
                    canUpgrade ? EtherloomTheme.accentText() : EtherloomTheme.dangerText());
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

    private float animateSwitch(String key, boolean isOn, float dt) {
        float target = isOn ? 1.0f : 0.0f;
        float current = switchAnims.getOrDefault(key, target);
        float speed = 1.0f - (float) Math.exp(-16.0 * dt);
        current = Mth.lerp(speed, current, target);
        if (Math.abs(current - target) < 0.005f) {
            current = target;
        }
        switchAnims.put(key, current);
        return current;
    }

    private void renderIosSwitch(
            GuiGraphics graphics, float dt, float clipTop, float clipBottom,
            String key, float x, float y, boolean isOn, Runnable onClick
    ) {
        float sw = 30.0f;
        float sh = 16.0f;
        float current = animateSwitch(key, isOn, dt);

        int trackColor = EtherloomTheme.blendArgb(EtherloomTheme.switchOff(), EtherloomTheme.accentPrimary(), current);
        SmoothVectorGui.fillRoundedRect(graphics, x, y, sw, sh, sh * 0.5f, trackColor);

        float knobCx = Mth.lerp(current, x + 8.0f, x + sw - 8.0f);
        float knobCy = y + sh * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy + 0.8f, 6.1f, 0x26000000);
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy, 5.9f, EtherloomTheme.switchKnob());

        if (y + sh > clipTop && y < clipBottom) {
            regions.add(new InteractiveRegion(x, y, sw, sh, onClick));
        }
    }

    private void renderInfoBadge(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom, float x, float y, Component tooltip
    ) {
        boolean inView = y + 12.0f > clipTop && y < clipBottom;
        boolean hover = inView && isHover(mouseX, mouseY, x, y, 12.0f, 12.0f);
        SmoothVectorGui.drawInfoIcon(graphics, x + 6.0f, y + 6.0f, 5.5f,
                hover ? EtherloomTheme.accentPrimary() : EtherloomTheme.infoBadgeBg(), 0xFFFFFFFF);
        if (hover && tooltip != null) {
            queueTooltip(List.of(tooltip));
        }
    }

    private void drawMiniStepBtn(
            GuiGraphics graphics, int mouseX, int mouseY, boolean inView,
            float x, float y, boolean isPlus, boolean enabled, Runnable onClick
    ) {
        boolean hover = inView && enabled && isHover(mouseX, mouseY, x, y, 16.0f, 16.0f);
        int bg = !enabled ? EtherloomTheme.cardSubtleFill() : (hover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill());
        int border = !enabled ? EtherloomTheme.divider() : (hover ? EtherloomTheme.accentPrimary() : EtherloomTheme.cardBorder());
        int fg = !enabled ? EtherloomTheme.textMuted() : (hover ? EtherloomTheme.accentText() : EtherloomTheme.textPrimary());
        SmoothVectorGui.drawRoundedCard(graphics, x, y, 16.0f, 16.0f, 5.5f, bg, border);
        if (isPlus) {
            SmoothVectorGui.drawPlusIcon(graphics, x + 8.0f, y + 8.0f, 3.0f, fg);
        } else {
            SmoothVectorGui.drawMinusIcon(graphics, x + 8.0f, y + 8.0f, 3.0f, fg);
        }
        if (inView && enabled) {
            regions.add(new InteractiveRegion(x, y, 16.0f, 16.0f, onClick));
        }
    }

    private void renderRgbSlider(
            GuiGraphics graphics, int mouseX, float clipTop, float clipBottom,
            int channel, String label, int value, float labelX, float y,
            float sliderX, float sliderW, int barColor, int curColor, String targetOreKey
    ) {
        SmoothTextRenderer.drawString(graphics, label, labelX, y + 1.0f, FONT_SMALL, true, EtherloomTheme.textSecondary());
        SmoothVectorGui.fillRoundedRect(graphics, sliderX, y + 3.5f, sliderW, 4.5f, 2.25f, EtherloomTheme.trackBg());
        float fillW = (value / 255.0f) * sliderW;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillRoundedRect(graphics, sliderX, y + 3.5f, Math.max(4.5f, fillW), 4.5f, 2.25f, barColor);
        }
        float knobX = sliderX + Mth.clamp(fillW, 3.5f, sliderW - 3.5f);
        SmoothVectorGui.fillCircle(graphics, knobX, y + 5.75f, 4.3f, barColor);
        SmoothVectorGui.fillCircle(graphics, knobX, y + 5.75f, 2.4f, 0xFFFFFFFF);
        SmoothTextRenderer.drawString(graphics, String.valueOf(value), sliderX + sliderW + 6.5f, y + 1.2f, FONT_TINY, false, EtherloomTheme.textMuted());

        if (y + 11.0f > clipTop && y < clipBottom) {
            regions.add(new InteractiveRegion(sliderX - 3.0f, y, sliderW + 6.0f, 11.5f, () -> {
                draggingColorChannel = channel;
                applyColorDrag(channel, mouseX, sliderX, sliderW, curColor, targetOreKey);
            }));
        }
    }

    private void applyColorDrag(int channel, double mouseX, float sliderX, float sliderW, int curColor, String targetOreKey) {
        int val = Mth.clamp((int) Math.round(((mouseX - sliderX) / sliderW) * 255.0), 0, 255);
        int r = (curColor >> 16) & 0xFF;
        int g = (curColor >> 8) & 0xFF;
        int b = curColor & 0xFF;
        if (channel == 0) r = val;
        else if (channel == 1) g = val;
        else if (channel == 2) b = val;
        applyTargetColor(targetOreKey, (r << 16) | (g << 8) | b);
    }

    private enum PillStyle {
        PRIMARY_BLUE, SOFT_BLUE, NEUTRAL, NEUTRAL_BLUE, DANGER_SOFT, DISABLED
    }

    private void renderActionPill(
            GuiGraphics graphics, int mouseX, int mouseY,
            float clipTop, float clipBottom,
            float x, float y, float w, float h,
            Component label, Component tooltip, PillStyle style, Runnable onClick
    ) {
        boolean inView = y + h > clipTop && y < clipBottom;
        boolean hover = inView && isHover(mouseX, mouseY, x, y, w, h);

        int bg;
        int border;
        int fg;
        switch (style) {
            case PRIMARY_BLUE -> {
                bg = hover ? EtherloomTheme.accentPrimaryHover() : EtherloomTheme.accentPrimary();
                border = bg;
                fg = 0xFFFFFFFF;
            }
            case SOFT_BLUE -> {
                bg = hover ? EtherloomTheme.accentPrimary() : EtherloomTheme.accentSoftFill();
                border = hover ? EtherloomTheme.accentPrimary() : EtherloomTheme.accentSoftBorder();
                fg = hover ? 0xFFFFFFFF : EtherloomTheme.accentText();
            }
            case NEUTRAL_BLUE -> {
                bg = hover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill();
                border = hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder();
                fg = EtherloomTheme.accentText();
            }
            case DANGER_SOFT -> {
                bg = hover ? EtherloomTheme.dangerSoftFill() : EtherloomTheme.softBtnFill();
                border = hover ? EtherloomTheme.dangerSoftBorder() : EtherloomTheme.cardBorder();
                fg = hover ? EtherloomTheme.dangerText() : EtherloomTheme.textSecondary();
            }
            case DISABLED -> {
                bg = EtherloomTheme.cardSubtleFill();
                border = EtherloomTheme.divider();
                fg = EtherloomTheme.textMuted();
            }
            default -> {
                bg = hover ? EtherloomTheme.softBtnHover() : EtherloomTheme.softBtnFill();
                border = hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder();
                fg = EtherloomTheme.textPrimary();
            }
        }

        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, Math.min(7.0f, h * 0.45f), bg, border);
        float fontSize = h < 18.0f ? FONT_TINY : FONT_SMALL;
        SmoothTextRenderer.drawCenteredString(graphics,
                SmoothTextRenderer.trimToWidth(label.getString(), w - 6.0f, fontSize, style == PillStyle.PRIMARY_BLUE),
                x + w * 0.5f, y + (h - SmoothTextRenderer.lineHeight(fontSize)) * 0.5f,
                fontSize, style == PillStyle.PRIMARY_BLUE, fg);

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
        float alpha = UiMotion.toastAlpha(age, 2800L);
        int a = Mth.clamp((int) (alpha * 242.0f), 0, 242);
        if (a <= 10) {
            return;
        }

        String msg = Component.translatable(feedbackKey).getString();
        float tw = SmoothTextRenderer.measureWidth(msg, FONT_SMALL, false) + 22.0f;
        float th = 19.0f;
        float tx = panelX + (PANEL_W - tw) * 0.5f;
        float ty = bodyY + BODY_H - th - 8.0f + UiMotion.toastSlideY(age, 2800L);

        SmoothVectorGui.drawSoftShadow(graphics, tx, ty, tw, th, th * 0.5f, 3.5f, 1.2f, EtherloomTheme.shadowRgb(), a / 5);
        SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, th * 0.5f, EtherloomTheme.toastFill(a));
        SmoothTextRenderer.drawCenteredString(graphics, msg, tx + tw * 0.5f, ty + 4.8f, FONT_SMALL, false, EtherloomTheme.toastText(a));
    }

    private void renderLiveSkyHudPreview(
            GuiGraphics graphics,
            ItemStack lantern,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        boolean isOmni = isSelectedLanternOmni();
        boolean isPermanent = upgrades.isSkyPermanent();
        int maxTicks = isPermanent ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());
        int curTicks = isOmni ? fuelData.skyTicks() : fuelData.fuelTicks();
        boolean useSample = !isPermanent && curTicks <= 0;

        float ratio = isPermanent
                ? 1.0f
                : (useSample ? 0.72f : (maxTicks > 0 ? Mth.clamp(curTicks / (float) maxTicks, 0.0f, 1.0f) : 0.0f));
        String timeText = isPermanent
                ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                : (useSample
                        ? SkyFlightHudOverlay.formatHudDuration(Math.round(maxTicks * 0.72f), true)
                                + " / " + SkyFlightHudOverlay.formatHudDuration(maxTicks, false)
                        : SkyFlightHudOverlay.formatHudDuration(curTicks, false)
                                + " / " + SkyFlightHudOverlay.formatHudDuration(maxTicks, false));
        Component statusLabel = Component.translatable(
                isPermanent ? "hud.etherloom.sky.permanent_ready"
                        : (useSample ? "hud.etherloom.sky.flying" : "hud.etherloom.sky.ready")
        );
        float scale = EtherloomConfig.getFlightHudScaleFactor();
        float hudX = SkyFlightHudOverlay.computeX(this.width, EtherloomConfig.getFlightHudX(), scale);
        float hudY = SkyFlightHudOverlay.computeY(this.height, EtherloomConfig.getFlightHudY(), scale);
        SkyFlightHudOverlay.renderCard(
                graphics, hudX, hudY, scale, ratio, statusLabel, timeText,
                EtherloomTheme.accentPrimary(), lantern
        );
    }

    // ==================== INPUT HANDLING ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || closing) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        boolean wasSearchFocused = this.searchFocused;
        this.searchFocused = false;

        float sbX = panelX + PANEL_W - 11.0f;
        if (contentMaxScroll > 0.5f && mouseX >= sbX && mouseX <= panelX + PANEL_W
                && mouseY >= scrollbarTrackY && mouseY <= scrollbarTrackY + scrollbarTrackH) {
            draggingScrollbar = true;
            updateScrollbarFromMouse(mouseY);
            return true;
        }

        for (SliderTrack track : sliderTracks) {
            if (mouseX >= track.x - 4.0f && mouseX <= track.x + track.w + 4.0f
                    && mouseY >= track.y && mouseY <= track.y + track.h) {
                activeSliderId = track.id;
                applySliderTrack(track, mouseX);
                return true;
            }
        }

        for (int i = regions.size() - 1; i >= 0; i--) {
            InteractiveRegion r = regions.get(i);
            if (mouseX >= r.x && mouseX < r.x + r.w && mouseY >= r.y && mouseY < r.y + r.h) {
                r.action.run();
                return true;
            }
        }

        boolean insideHeader = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= panelY && mouseY <= panelY + HEADER_H;
        boolean insideBody = mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= bodyY && mouseY <= bodyY + BODY_H;
        if (!insideHeader && !insideBody) {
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
            if (draggingScrollbar && contentMaxScroll > 0.5f) {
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
            if (draggingColorChannel >= 0 && activeTab == TAB_TUNE && "amethyst".equals(activeTuneDomain)) {
                LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(currentLantern());
                int curColor;
                if (!editingOreColorKey.isEmpty()) {
                    Integer custom = u.oreColors().get(editingOreColorKey);
                    OreTrackingHelper.OreOption opt = findOreOption(editingOreColorKey);
                    curColor = custom != null ? custom : (u.customParticleColor() >= 0
                            ? u.customParticleColor()
                            : (opt != null ? opt.defaultColorRgb() : 0x8B5CF6));
                } else {
                    curColor = u.customParticleColor() < 0 ? 0x8B5CF6 : u.customParticleColor();
                }
                float viewX = panelX + 12.0f;
                float viewW = PANEL_W - 28.0f;
                applyColorDrag(draggingColorChannel, mouseX, viewX + 28.0f, viewW - 66.0f, curColor, editingOreColorKey);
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
        if (contentMaxScroll > 0.5f
                && mouseX >= panelX && mouseX <= panelX + PANEL_W
                && mouseY >= bodyY && mouseY <= bodyY + BODY_H) {
            contentScroll = Mth.clamp(contentScroll - scrollY * 18.0, 0.0, contentMaxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchFocused && activeTab == TAB_TUNE && "amethyst".equals(activeTuneDomain)
                && codePoint >= 32 && oreSearchQuery.length() < 28) {
            oreSearchQuery += codePoint;
            contentScroll = 0.0;
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchFocused && activeTab == TAB_TUNE && "amethyst".equals(activeTuneDomain)) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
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
            return true;
        }

        if (LanternClientSetup.OPEN_LANTERN_GUI_KEY.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void updateScrollbarFromMouse(double mouseY) {
        float ratio = Mth.clamp((float) ((mouseY - scrollbarTrackY) / Math.max(1.0f, scrollbarTrackH)), 0.0f, 1.0f);
        contentScroll = ratio * contentMaxScroll;
        displayedScroll = contentScroll;
    }

    private void applySliderTrack(SliderTrack track, double mouseX) {
        float ratio = Mth.clamp((float) ((mouseX - track.x) / Math.max(1.0f, track.w)), 0.0f, 1.0f);
        int value = track.min + Math.round(ratio * (track.max - track.min));
        track.onValueChange.accept(Mth.clamp(value, track.min, track.max));
    }

    // ==================== HELPERS ====================

    private boolean isPowerRunning(ItemStack lantern, LanternFuelComponent fuelData) {
        if (isSelectedLanternSky()) {
            return fuelData.autoRefuel() && fuelData.enabled();
        }
        boolean omniHasSky = isSelectedLanternOmni() && DomainLanternItem.getUpgradeData(lantern).skyInstalled();
        return (fuelData.hasFuel() || omniHasSky) && fuelData.enabled();
    }

    private List<LanternFuelType> collectActiveOmniDomains(
            ItemStack lantern, LanternFuelComponent fuelData, LanternUpgradeComponent upgrades
    ) {
        List<LanternFuelType> out = new ArrayList<>();
        if (fuelData.hasFuel() && !fuelData.activeEffects().isEmpty()) {
            for (String effId : fuelData.activeEffects()) {
                LanternFuelRegistry.findById(effId).ifPresent(out::add);
            }
        }
        if (upgrades.skyInstalled()) {
            LanternFuelRegistry.findById("sky").ifPresent(out::add);
        }
        if (upgrades.potionInstalled()) {
            LanternFuelRegistry.findById("potion").ifPresent(out::add);
        }
        if (DomainLanternItem.getVerdantData(lantern).installed()) {
            LanternFuelRegistry.findById("verdant").ifPresent(out::add);
        }
        return out;
    }

    private int getDomainUpgradeLevel(String domainId, ItemStack lantern, LanternUpgradeComponent upgrades) {
        return switch (domainId) {
            case "amethyst" -> upgrades.amethystLevel();
            case "blaze" -> upgrades.blazeLevel();
            case "soul" -> upgrades.soulLevel();
            case "sky" -> upgrades.skyLevel();
            case "potion" -> Math.max(upgrades.potionPlayerLevel(), upgrades.potionEnemyLevel());
            case "verdant" -> DomainLanternItem.getVerdantData(lantern).level();
            default -> 0;
        };
    }

    private String buildCompactBentoStat(LanternFuelType domain, boolean isOmni, LanternUpgradeComponent upgrades) {
        return switch (domain.id()) {
            case "amethyst" -> {
                int r = isOmni ? upgrades.amethystRadius() : (int) Math.round(domain.domainRadius());
                String base = Component.translatable("gui.etherloom.lantern.radius", r).getString();
                yield (isOmni && upgrades.hasAmethystXray())
                        ? base + " · " + Component.translatable("gui.etherloom.lantern.stat.xray").getString()
                        : base;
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
                double baseR = isOmni ? upgrades.soulRadius() : domain.domainRadius();
                int r = (int) Math.round(pedestalPos.isPresent()
                        ? baseR * SoulDomainFuel.PEDESTAL_RADIUS_MULTIPLIER : baseR);
                int str = isOmni ? upgrades.soulStrength() : 1;
                yield Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + formatSoulStrength(str);
            }
            case "sky" -> upgrades.isSkyPermanent()
                    ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                    : Component.translatable("gui.etherloom.sky.stat_cap",
                            SkyFlightHudOverlay.formatHudDuration(LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel()), false)).getString();
            case "potion" -> {
                int pSlots = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel());
                int eRad = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
                yield eRad > 0
                        ? Component.translatable("gui.etherloom.potion.stat_both", pSlots, eRad).getString()
                        : Component.translatable("gui.etherloom.potion.stat_player_only", pSlots).getString();
            }
            case "verdant" -> {
                LanternVerdantComponent v = DomainLanternItem.getVerdantData(currentLantern());
                String base = Component.translatable("gui.etherloom.lantern.radius", v.radius()).getString();
                yield v.isAutoHarvestActive()
                        ? base + " · " + Component.translatable("gui.etherloom.verdant.stat_harvest").getString()
                        : base;
            }
            default -> Component.translatable("gui.etherloom.lantern.bento.active").getString();
        };
    }

    private static String formatSoulStrength(int strength) {
        int slowLevel = LanternUpgradeComponent.soulSlownessAmplifier(strength) + 1;
        int weakAmp = LanternUpgradeComponent.soulWeaknessAmplifier(strength);
        String slowText = Component.translatable("gui.etherloom.lantern.stat.slow_tier", ROMAN[Mth.clamp(slowLevel, 1, 2)]).getString();
        if (weakAmp >= 0) {
            String weakText = Component.translatable("gui.etherloom.lantern.stat.weak_tier", ROMAN[Mth.clamp(weakAmp + 1, 1, 2)]).getString();
            return slowText + " · " + weakText;
        }
        return slowText;
    }

    private void syncSelectedFuelSlot(List<InvFuelEntry> invFuels) {
        if (selectedFuelInvSlot != -1) {
            boolean stillValid = invFuels.stream().anyMatch(e -> e.invSlot == selectedFuelInvSlot);
            if (!stillValid) {
                selectedFuelInvSlot = invFuels.isEmpty() ? -1 : invFuels.getFirst().invSlot;
            }
        } else if (!invFuels.isEmpty()) {
            selectedFuelInvSlot = invFuels.getFirst().invSlot;
        }
    }

    private OreTrackingHelper.OreOption findOreOption(String key) {
        for (OreTrackingHelper.OreOption opt : oreOptions) {
            if (opt.key().equals(key)) {
                return opt;
            }
        }
        return null;
    }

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

    private List<InvFuelEntry> collectInventoryFuels(
            ItemStack lantern, LanternFuelComponent fuelData, Optional<LanternFuelType> fuelOpt
    ) {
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
                list.add(new InvFuelEntry(i, stack, stack.getCount(), false));
            }
        }
        if (fuelData.backpackLink() && !backpackSync.fuels().isEmpty()) {
            List<LanternGuiSyncPayload.BackpackFuelEntry> bpFuels = backpackSync.fuels();
            for (int i = 0; i < bpFuels.size(); i++) {
                LanternGuiSyncPayload.BackpackFuelEntry entry = bpFuels.get(i);
                if (!entry.sample().isEmpty() && entry.totalCount() > 0) {
                    list.add(new InvFuelEntry(
                            LanternGuiController.BACKPACK_SLOT_BASE - i,
                            entry.sample(), entry.totalCount(), true
                    ));
                }
            }
        }
        return list;
    }

    private List<InvFuelEntry> collectInventoryPotions() {
        List<InvFuelEntry> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return list;
        }
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (PotionDomainHelper.isPotionContainer(stack)) {
                list.add(new InvFuelEntry(i, stack, stack.getCount(), false));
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

    private static String formatCompactCount(int count) {
        if (count >= 10_000) {
            return (count / 1000) + "k";
        }
        if (count >= 1_000) {
            return String.format(Locale.ROOT, "%.1fk", count / 1000.0f);
        }
        return String.valueOf(count);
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

    private static boolean isHover(int mx, int my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private record TabDef(int id, Component label) {
    }

    private record UpgradeEntry(int domainId, int level, Component title, Component capText, String accentDomain) {
    }

    private record InvFuelEntry(int invSlot, ItemStack stack, int displayCount, boolean fromBackpack) {
    }

    private record InteractiveRegion(float x, float y, float w, float h, Runnable action) {
    }

    private record SliderTrack(int id, float x, float y, float w, float h, int min, int max, java.util.function.IntConsumer onValueChange) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
