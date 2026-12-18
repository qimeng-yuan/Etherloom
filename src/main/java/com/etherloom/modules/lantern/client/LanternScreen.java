package com.etherloom.modules.lantern.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.mojang.blaze3d.systems.RenderSystem;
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
 * Resolution-independent, zero-pixelation standalone Lantern Control Screen
 * (extends {@link Screen}, never triggers JEI/REI overlays).
 * <p>
 * Built entirely on {@link SmoothVectorGui} anti-aliased OpenGL vector geometry and
 * {@link SmoothTextRenderer} high-DPI TrueType typography — silky curves, hairline borders,
 * diffused ambient shadows, animated iOS toggle switches, per-ore color customization,
 * live ore search, and armor stat badges.
 */
public class LanternScreen extends ThrottledScreen {

    private static final float PANEL_W = 396.0f;
    private static final float PANEL_H = 262.0f;
    private static final float TOP_BAR_H = 34.0f;
    private static final float SIDEBAR_W = 96.0f;

    // Clean Daylight Settings Palette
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
    private static final int COL_SCROLL_THUMB = 0xFF8AB4F8;

    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_TEXT_MUTED = 0xFF8A97AB;

    private static final int COL_SWITCH_OFF = 0xFFCFD6E2;
    private static final int COL_INFO_BADGE = 0xFFC5CDD9;
    private static final int COL_DANGER_TEXT = 0xFFC83737;
    private static final int COL_DANGER_BG_HOVER = 0xFFFEECEC;
    private static final int COL_DANGER_BORDER_HOVER = 0xFFF5B8B8;

    // Typography sizes (in GUI units, rendered at physical monitor DPI)
    private static final float FONT_HEADING = 10.4f;
    private static final float FONT_BODY = 8.4f;
    private static final float FONT_SMALL = 7.3f;
    private static final float FONT_TINY = 6.7f;

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_EFFECTS = 1;
    private static final int TAB_AMETHYST = 2;
    private static final int TAB_BLAZE = 3;
    private static final int TAB_SOUL = 4;
    private static final int TAB_SKY = 5;
    private static final int TAB_POTION = 6;
    private static final int TAB_VERDANT = 7;

    private static final int[] COLOR_PRESETS = {
            0x8B5CF6, // Amethyst
            0x06B6D4, // Diamond Cyan
            0x10B981, // Emerald
            0xEAB308, // Gold
            0xF97316, // Blaze Orange
            0xEF4444, // Redstone Red
            0x3B82F6, // Lapis Blue
            0x475569  // Slate
    };

    private static final String[] ROMAN = {"I", "I", "II", "III", "IV", "V", "VI"};

    private List<ItemStack> equippedLanterns;
    private LanternGuiSyncPayload.BackpackSyncData backpackSync;
    private final Optional<BlockPos> pedestalPos;
    private int selectedIndex;
    private int activeTab = TAB_OVERVIEW;
    private int selectedFuelInvSlot = -1;
    private int selectedPotionInvSlot = -1;

    // Smooth animation state
    private float openAnim = 0.0f;
    private boolean closing = false;
    private float displayedFuelRatio = 0.0f;
    private final Map<String, Float> switchAnims = new HashMap<>();
    private long lastPollMs = 0L;

    // Scroll & interactive state
    private double contentScroll = 0.0;
    private float contentMaxScroll = 0.0f;
    private boolean draggingScrollbar = false;
    private float scrollbarTrackY = 0.0f;
    private float scrollbarTrackH = 1.0f;
    private int draggingColorChannel = -1;
    private int activeSliderId = -1;

    // Live ore search & per-ore color editor target ("" = global default)
    private String oreSearchQuery = "";
    private boolean searchFocused = false;
    private String editingOreColorKey = "";
    private float colorCardOffsetFromTop = 106.0f;

    private List<OreTrackingHelper.OreOption> oreOptions = List.of();
    private String feedbackKey = "";
    private long feedbackTimeMs = 0L;

    private final List<InteractiveRegion> regions = new ArrayList<>();
    private final List<SliderTrack> sliderTracks = new ArrayList<>();
    private final List<TooltipRequest> deferredTooltips = new ArrayList<>();

    private float panelX;
    private float panelY;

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
        this.panelY = (this.height - PANEL_H) * 0.5f;
        this.oreOptions = OreTrackingHelper.collectAvailableOreOptions();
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
            this.activeTab = TAB_OVERVIEW;
            this.contentScroll = 0.0;
            this.searchFocused = false;
            this.editingOreColorKey = "";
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
        return screen instanceof LanternScreen ls && !ls.closing && ls.activeTab == TAB_SKY && ls.hasSelectedSkyModule();
    }

    private boolean isTabValidForCurrentLantern(int tabId) {
        if (tabId == TAB_OVERVIEW || tabId == TAB_EFFECTS) {
            return true;
        }
        if (tabId == TAB_SKY) {
            return hasSelectedSkyModule();
        }
        if (tabId == TAB_POTION) {
            return hasSelectedPotionModule();
        }
        if (tabId == TAB_VERDANT) {
            return hasSelectedVerdantModule();
        }
        return isSelectedLanternOmni();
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
            this.activeTab = targetTab;
            this.contentScroll = 0.0;
            this.searchFocused = false;
            this.draggingColorChannel = -1;
            this.activeSliderId = -1;
            playUiClick(1.06f);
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
        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 8.2f);
            if (openAnim <= 0.01f) {
                super.onClose();
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 6.2f);
        }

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

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);

        // Airy light backdrop scrim
        int scrimAlpha = (int) (eased * 82.0f);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, (scrimAlpha << 24) | 0x0F172A);

        regions.clear();
        sliderTracks.clear();
        deferredTooltips.clear();

        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W * 0.5f;
        float cy = panelY + PANEL_H * 0.5f;

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + liftY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-cx, -cy, 0.0f);

        // Smooth diffused window drop shadow
        SmoothVectorGui.drawSoftShadow(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, 9.5f, 3.0f, 0x0F172A, 38);

        // Unified rounded window canvas
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, COL_CANVAS);

        // Top chrome strip (rounded top corners)
        SmoothVectorGui.fillRoundedRect(graphics, panelX, panelY, PANEL_W, TOP_BAR_H, 12.0f, 12.0f, 0.0f, 0.0f, COL_TOP_BAR);

        // Pure white left sidebar (rounded bottom-left corner)
        float sideY = panelY + TOP_BAR_H;
        float sideH = PANEL_H - TOP_BAR_H;
        SmoothVectorGui.fillRoundedRect(graphics, panelX, sideY, SIDEBAR_W, sideH, 0.0f, 0.0f, 0.0f, 12.0f, COL_WHITE);

        // Ultra-crisp 1-physical-pixel dividers & outer frame rim
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        SmoothVectorGui.fillRect(graphics, panelX + SIDEBAR_W, sideY, hair, sideH, COL_DIVIDER);
        SmoothVectorGui.fillRect(graphics, panelX, sideY, PANEL_W, hair, COL_DIVIDER);
        SmoothVectorGui.drawRoundedStroke(graphics, panelX, panelY, PANEL_W, PANEL_H, 12.0f, hair, 0xFFDCE3EE);

        renderTopBar(graphics, mouseX, mouseY, lantern, fuelData);
        renderLeftSidebar(graphics, mouseX, mouseY, fuelData, upgrades);
        renderRightContent(graphics, mouseX, mouseY, dt, lantern, fuelData, upgrades, fuelOpt);
        renderFeedbackToast(graphics, nowMs);

        graphics.pose().popPose();

        // Live full-screen Flight HUD preview while editing HUD position & scale on Sky tab
        if (!closing && activeTab == TAB_SKY && hasSelectedSkyModule()) {
            renderLiveSkyHudPreview(graphics, lantern, fuelData, upgrades);
        }

        // Non-pixelated smooth floating tooltip rendered above everything
        if (!deferredTooltips.isEmpty() && !closing) {
            renderSmoothTooltip(graphics, deferredTooltips.getLast().lines(), mouseX, mouseY);
        }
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
        Component status = Component.translatable(
                isPermanent ? "hud.etherloom.sky.permanent_ready" : "hud.etherloom.sky.flying"
        );

        float scale = EtherloomConfig.getFlightHudScaleFactor();
        float hudW = SkyFlightHudOverlay.scaledWidth(scale);
        float hudH = SkyFlightHudOverlay.scaledHeight(scale);
        float hudX = SkyFlightHudOverlay.computeX(this.width, EtherloomConfig.getFlightHudX(), scale);
        float hudY = SkyFlightHudOverlay.computeY(this.height, EtherloomConfig.getFlightHudY(), scale);

        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, 260.0f);
        SkyFlightHudOverlay.renderCard(graphics, hudX, hudY, scale, ratio, status, timeText, COL_BLUE, lantern);
        SmoothVectorGui.drawRoundedStroke(
                graphics,
                hudX - 1.5f,
                hudY - 1.5f,
                hudW + 3.0f,
                hudH + 3.0f,
                9.0f * scale + 1.5f,
                1.2f,
                COL_BLUE
        );
        graphics.pose().popPose();
    }

    private void renderTopBar(GuiGraphics graphics, int mouseX, int mouseY, ItemStack currentStack, LanternFuelComponent fuelData) {
        float tx = panelX + 9.0f;
        float ty = panelY + 6.0f;
        float pillH = 22.0f;

        // Right-side badges: close button + armor badge + auto-refuel badge
        float rightCursor = panelX + PANEL_W - 10.0f;

        // Circular vector close button
        float closeD = 16.0f;
        float closeX = rightCursor - closeD;
        float closeY = panelY + (TOP_BAR_H - closeD) * 0.5f;
        boolean closeHover = isHover(mouseX, mouseY, closeX, closeY, closeD, closeD);
        SmoothVectorGui.fillCircle(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, closeD * 0.5f,
                closeHover ? COL_DANGER_BG_HOVER : 0xFFE5EAF3);
        SmoothVectorGui.drawCloseIcon(graphics, closeX + closeD * 0.5f, closeY + closeD * 0.5f, 3.0f, 0.9f,
                closeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);
        regions.add(new InteractiveRegion(closeX, closeY, closeD, closeD, this::onClose));
        rightCursor = closeX - 6.0f;

        // Passive armor bonus pill (+1 / +2 护甲)
        if (currentStack.getItem() instanceof DomainLanternItem dl) {
            String armorText = Component.translatable("gui.etherloom.lantern.armor_badge", dl.getArmorBonus()).getString();
            float aw = SmoothTextRenderer.measureWidth(armorText, FONT_SMALL, true) + 14.0f;
            float ax = rightCursor - aw;
            float ay = panelY + 9.0f;
            SmoothVectorGui.drawRoundedCard(graphics, ax, ay, aw, 16.0f, 8.0f, COL_BLUE_SOFT, 0xFFC5DCFD);
            SmoothTextRenderer.drawCenteredString(graphics, armorText, ax + aw * 0.5f, ay + 3.8f, FONT_SMALL, true, COL_BLUE_TEXT);
            rightCursor = ax - 5.0f;
        }

        // Auto-refuel badge if installed
        if (fuelData.autoRefuel()) {
            String autoText = Component.translatable("gui.etherloom.lantern.auto_badge").getString();
            float bw = SmoothTextRenderer.measureWidth(autoText, FONT_SMALL, true) + 14.0f;
            float bx = rightCursor - bw;
            float by = panelY + 9.0f;
            SmoothVectorGui.drawRoundedCard(graphics, bx, by, bw, 16.0f, 8.0f, 0xFFFEF6E4, 0xFFF3DCA2);
            SmoothTextRenderer.drawCenteredString(graphics, autoText, bx + bw * 0.5f, by + 3.8f, FONT_SMALL, true, 0xFFB45309);
            rightCursor = bx - 5.0f;
        }

        // Backpack fuel-link badge if installed
        if (fuelData.backpackLink()) {
            String bpText = Component.translatable("gui.etherloom.lantern.backpack_badge").getString();
            float bw = SmoothTextRenderer.measureWidth(bpText, FONT_SMALL, true) + 14.0f;
            float bx = rightCursor - bw;
            float by = panelY + 9.0f;
            SmoothVectorGui.drawRoundedCard(graphics, bx, by, bw, 16.0f, 8.0f, 0xFFECFDF5, 0xFFA7F3D0);
            SmoothTextRenderer.drawCenteredString(graphics, bpText, bx + bw * 0.5f, by + 3.8f, FONT_SMALL, true, 0xFF047857);
            rightCursor = bx - 5.0f;
        }

        // Pedestal mode badge when editing a lantern mounted on a Light-Domain Pedestal
        if (pedestalPos.isPresent()) {
            String pedText = Component.translatable("gui.etherloom.lantern.pedestal_badge").getString();
            float bw = SmoothTextRenderer.measureWidth(pedText, FONT_SMALL, true) + 14.0f;
            float bx = rightCursor - bw;
            float by = panelY + 9.0f;
            SmoothVectorGui.drawRoundedCard(graphics, bx, by, bw, 16.0f, 8.0f, 0xFFEEF2FF, 0xFFC7D2FE);
            SmoothTextRenderer.drawCenteredString(graphics, pedText, bx + bw * 0.5f, by + 3.8f, FONT_SMALL, true, 0xFF4338CA);
            rightCursor = bx - 5.0f;
        }

        // Equipped lantern pill tabs on top-left
        for (int i = 0; i < equippedLanterns.size(); i++) {
            ItemStack stack = equippedLanterns.get(i);
            boolean active = (i == selectedIndex);
            String label = shortLanternTabName(stack);
            float labelW = SmoothTextRenderer.measureWidth(label, FONT_BODY, active);
            float pillW = Math.min(116.0f, 26.0f + labelW);
            if (tx + pillW > rightCursor - 4.0f && i > 0) {
                break;
            }
            boolean hover = isHover(mouseX, mouseY, tx, ty, pillW, pillH);

            if (active) {
                SmoothVectorGui.drawSoftShadow(graphics, tx, ty, pillW, pillH, 7.0f, 2.2f, 0.8f, 0x1E293B, 16);
                SmoothVectorGui.drawRoundedCard(graphics, tx, ty, pillW, pillH, 7.0f, COL_WHITE, COL_CARD_BORDER);
            } else if (hover) {
                SmoothVectorGui.fillRoundedRect(graphics, tx, ty, pillW, pillH, 7.0f, 0xFFE5EAF3);
            }

            graphics.pose().pushPose();
            graphics.pose().translate(tx + 5.0f, ty + 5.0f, 0.0f);
            graphics.pose().scale(0.75f, 0.75f, 1.0f);
            graphics.renderItem(stack, 0, 0);
            graphics.pose().popPose();

            String trimmed = SmoothTextRenderer.trimToWidth(label, pillW - 24.0f, FONT_BODY, active);
            SmoothTextRenderer.drawString(graphics, trimmed, tx + 20.0f, ty + 6.2f, FONT_BODY, active,
                    active ? COL_TEXT_PRIMARY : COL_TEXT_SECONDARY);

            final int targetIdx = i;
            regions.add(new InteractiveRegion(tx, ty, pillW, pillH, () -> {
                if (this.selectedIndex != targetIdx) {
                    this.selectedIndex = targetIdx;
                    this.selectedFuelInvSlot = -1;
                    this.contentScroll = 0.0;
                    this.editingOreColorKey = "";
                    if (!isTabValidForCurrentLantern(this.activeTab)) {
                        this.activeTab = TAB_OVERVIEW;
                    }
                    playUiClick(1.08f);
                    sendControl(LanternGuiController.Action.SYNC_POLL);
                }
            }));

            tx += pillW + 4.0f;
        }
    }

    private void renderLeftSidebar(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        float sx = panelX + 7.0f;
        float sy = panelY + TOP_BAR_H + 8.0f;
        float itemW = SIDEBAR_W - 14.0f;
        boolean isOmni = isSelectedLanternOmni();
        boolean isSky = isSelectedLanternSky();
        boolean isPotion = isSelectedLanternPotion();
        boolean isVerdant = isSelectedLanternVerdant();
        LanternPotionComponent potions = DomainLanternItem.getPotionData(currentLantern());
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(currentLantern());
        int loadedPotions = potions.playerPotions().size() + potions.enemyPotions().size();

        List<NavEntry> navEntries = new ArrayList<>();
        navEntries.add(new NavEntry(TAB_OVERVIEW, Component.translatable("gui.etherloom.lantern.nav.overview"), null));
        navEntries.add(new NavEntry(TAB_EFFECTS, Component.translatable("gui.etherloom.lantern.nav.effects"), null));
        if (isOmni) {
            navEntries.add(new NavEntry(TAB_AMETHYST, Component.translatable("gui.etherloom.lantern.nav.amethyst"), "Lv." + upgrades.amethystLevel()));
            navEntries.add(new NavEntry(TAB_BLAZE, Component.translatable("gui.etherloom.lantern.nav.blaze"), "Lv." + upgrades.blazeLevel()));
            navEntries.add(new NavEntry(TAB_SOUL, Component.translatable("gui.etherloom.lantern.nav.soul"), "Lv." + upgrades.soulLevel()));
            if (upgrades.skyInstalled()) {
                navEntries.add(new NavEntry(TAB_SKY, Component.translatable("gui.etherloom.lantern.nav.sky"), "Lv." + upgrades.skyLevel()));
            }
            if (upgrades.potionInstalled()) {
                int maxPot = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel())
                        + LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
                navEntries.add(new NavEntry(TAB_POTION, Component.translatable("gui.etherloom.lantern.nav.potion"),
                        loadedPotions > 0 ? loadedPotions + "/" + maxPot : "Lv." + upgrades.potionPlayerLevel()));
            }
            if (verdant.installed()) {
                navEntries.add(new NavEntry(TAB_VERDANT, Component.translatable("gui.etherloom.lantern.nav.verdant"), "Lv." + verdant.level()));
            }
        } else if (isSky) {
            navEntries.add(new NavEntry(TAB_SKY, Component.translatable("gui.etherloom.lantern.nav.sky"), "Lv." + upgrades.skyLevel()));
        } else if (isPotion) {
            int maxPot = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel())
                    + LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
            navEntries.add(new NavEntry(TAB_POTION, Component.translatable("gui.etherloom.lantern.nav.potion"),
                    loadedPotions > 0 ? loadedPotions + "/" + maxPot : "Lv." + upgrades.potionPlayerLevel()));
        } else if (isVerdant) {
            navEntries.add(new NavEntry(TAB_VERDANT, Component.translatable("gui.etherloom.lantern.nav.verdant"), "Lv." + verdant.level()));
        }

        float itemH = navEntries.size() >= 8 ? 19.5f : (navEntries.size() >= 7 ? 21.0f : 24.0f);
        float itemGap = navEntries.size() >= 8 ? 2.0f : (navEntries.size() >= 7 ? 2.5f : 3.0f);
        float bodyLineH = SmoothTextRenderer.lineHeight(FONT_BODY);
        float smallLineH = SmoothTextRenderer.lineHeight(FONT_SMALL);

        for (NavEntry entry : navEntries) {
            boolean active = (activeTab == entry.tabId);
            boolean hover = isHover(mouseX, mouseY, sx, sy, itemW, itemH);

            if (active) {
                SmoothVectorGui.fillRoundedRect(graphics, sx, sy, itemW, itemH, 7.0f, COL_BLUE_SOFT);
                // Signature royal-blue rounded vertical bar on left edge
                SmoothVectorGui.fillRoundedRect(graphics, sx + 2.5f, sy + 5.0f, 2.2f, itemH - 10.0f, 1.1f, COL_BLUE);
            } else if (hover) {
                SmoothVectorGui.fillRoundedRect(graphics, sx, sy, itemW, itemH, 7.0f, COL_SOFT_BTN);
            }

            SmoothTextRenderer.drawString(graphics, entry.label, sx + 10.5f, sy + (itemH - bodyLineH) * 0.5f, FONT_BODY, active,
                    active ? COL_BLUE_TEXT : COL_TEXT_SECONDARY);

            if (entry.badge != null) {
                SmoothTextRenderer.drawRightAlignedString(graphics, entry.badge, sx + itemW - 5.5f, sy + (itemH - smallLineH) * 0.5f,
                        FONT_SMALL, false, active ? COL_BLUE_TEXT : COL_TEXT_MUTED);
            }

            final int tid = entry.tabId;
            regions.add(new InteractiveRegion(sx, sy, itemW, itemH, () -> switchTab(tid)));
            sy += itemH + itemGap;
        }

        // Bottom left destructive action pill ("清空返还" disabled on Sky Lantern)
        float btnW = SIDEBAR_W - 14.0f;
        float btnH = 22.0f;
        float btnX = panelX + 7.0f;
        float btnY = panelY + PANEL_H - btnH - 9.0f;
        boolean canClear = !isSky && fuelData.hasFuel();
        boolean clearHover = isHover(mouseX, mouseY, btnX, btnY, btnW, btnH);

        int bg = !canClear ? 0xFFF5F7FA : (clearHover ? COL_DANGER_BG_HOVER : COL_SOFT_BTN);
        int border = !canClear ? 0xFFECEFF5 : (clearHover ? COL_DANGER_BORDER_HOVER : COL_DIVIDER);
        int txtCol = !canClear ? COL_TEXT_MUTED : COL_DANGER_TEXT;

        SmoothVectorGui.drawRoundedCard(graphics, btnX, btnY, btnW, btnH, 7.0f, bg, border);
        SmoothTextRenderer.drawCenteredString(graphics, Component.translatable("gui.etherloom.lantern.btn.clear"),
                btnX + btnW * 0.5f, btnY + 6.2f, FONT_BODY, false, txtCol);

        if (clearHover) {
            queueTooltip(List.of(Component.translatable(
                    isSky ? "gui.etherloom.lantern.feedback.sky_auto_only" : "gui.etherloom.lantern.tip.clear"
            )));
        }
        if (!isSky) {
            regions.add(new InteractiveRegion(btnX, btnY, btnW, btnH, () -> sendControl(LanternGuiController.Action.CLEAR_FUEL)));
        }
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
        float areaX = panelX + SIDEBAR_W + 1.0f;
        float areaY = panelY + TOP_BAR_H + 1.0f;
        float areaW = PANEL_W - SIDEBAR_W - 1.0f;
        float areaH = PANEL_H - TOP_BAR_H - 1.0f;

        float padX = 12.0f;
        float headerY = areaY + 10.0f;

        Component sectionTitle = switch (activeTab) {
            case TAB_EFFECTS -> Component.translatable("gui.etherloom.lantern.nav.effects");
            case TAB_AMETHYST -> Component.translatable("gui.etherloom.lantern.nav.amethyst");
            case TAB_BLAZE -> Component.translatable("gui.etherloom.lantern.nav.blaze");
            case TAB_SOUL -> Component.translatable("gui.etherloom.lantern.nav.soul");
            case TAB_SKY -> Component.translatable("gui.etherloom.lantern.nav.sky_title");
            case TAB_POTION -> Component.translatable("gui.etherloom.lantern.nav.potion_title");
            case TAB_VERDANT -> Component.translatable("gui.etherloom.lantern.nav.verdant_title");
            default -> Component.translatable("gui.etherloom.lantern.nav.overview");
        };
        SmoothTextRenderer.drawString(graphics, sectionTitle, areaX + padX, headerY + 2.5f, FONT_HEADING, true, COL_TEXT_PRIMARY);

        if (activeTab == TAB_AMETHYST) {
            renderOreSearchPill(graphics, mouseX, mouseY, areaX + areaW - padX - 122.0f, headerY, 122.0f, 18.0f);
        } else {
            renderLanternStatusPill(graphics, areaX + areaW - padX, headerY + 1.0f, fuelData, upgrades);
        }

        float viewX = areaX + padX;
        float viewY = headerY + 24.0f;
        float viewW = areaW - padX * 2.0f - 7.0f;
        float viewH = (areaY + areaH) - viewY - 9.0f;

        float eased = 1.0f - (float) Math.pow(1.0f - openAnim, 3.0);
        float scale = Mth.lerp(eased, 0.94f, 1.0f);
        float liftY = (1.0f - eased) * 8.0f;
        float cx = panelX + PANEL_W * 0.5f;
        float cy = panelY + PANEL_H * 0.5f;

        int sx1 = Math.round(cx + (viewX - 4.0f - cx) * scale);
        int sy1 = Math.round(cy + liftY + (viewY - 3.0f - cy) * scale);
        int sx2 = Math.round(cx + (viewX + viewW + 4.0f - cx) * scale);
        int sy2 = Math.round(cy + liftY + (viewY + viewH + 3.0f - cy) * scale);

        graphics.enableScissor(sx1, sy1, Math.max(sx1 + 1, sx2), Math.max(sy1 + 1, sy2));

        float startY = viewY - (float) contentScroll;
        float endY = switch (activeTab) {
            case TAB_EFFECTS -> renderEffectsTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, lantern, fuelData, upgrades, fuelOpt);
            case TAB_AMETHYST -> renderAmethystTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            case TAB_BLAZE -> renderBlazeTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            case TAB_SOUL -> renderSoulTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, upgrades);
            case TAB_SKY -> renderSkyTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, fuelData, upgrades);
            case TAB_POTION -> renderPotionTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, lantern, upgrades);
            case TAB_VERDANT -> renderVerdantTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, lantern, upgrades);
            default -> renderOverviewTab(graphics, mouseX, mouseY, dt, viewX, startY, viewW, viewY, viewY + viewH, lantern, fuelData, upgrades, fuelOpt);
        };

        graphics.flush();
        graphics.disableScissor();

        float totalContentH = Math.max(0.0f, endY - startY);
        this.contentMaxScroll = Math.max(0.0f, totalContentH - viewH);
        this.contentScroll = Mth.clamp(this.contentScroll, 0.0, this.contentMaxScroll);

        // Signature ultra-thin smooth blue scrollbar
        float sbX = areaX + areaW - 7.5f;
        this.scrollbarTrackY = viewY;
        this.scrollbarTrackH = viewH;
        if (contentMaxScroll > 0.5f) {
            SmoothVectorGui.fillRoundedRect(graphics, sbX, viewY, 3.0f, viewH, 1.5f, 0xFFE3EAF4);
            float thumbH = Math.max(22.0f, (viewH / totalContentH) * viewH);
            float thumbY = viewY + (float) ((contentScroll / contentMaxScroll) * (viewH - thumbH));
            SmoothVectorGui.fillRoundedRect(graphics, sbX, thumbY, 3.0f, thumbH, 1.5f,
                    draggingScrollbar ? COL_BLUE : COL_SCROLL_THUMB);
        } else {
            SmoothVectorGui.fillRoundedRect(graphics, sbX, viewY, 2.2f, Math.min(viewH, 68.0f), 1.1f, 0xFFD9E5F8);
        }
    }

    private void renderOreSearchPill(GuiGraphics graphics, int mouseX, int mouseY, float x, float y, float w, float h) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int border = searchFocused ? COL_BLUE : (hover ? 0xFFB8C7DC : 0xFFD5DDE9);
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, h * 0.5f, COL_WHITE, border);

        // Smooth vector magnifying glass
        SmoothVectorGui.drawSearchIcon(graphics, x + 9.5f, y + h * 0.5f, 2.6f, COL_TEXT_MUTED);

        float textX = x + 18.0f;
        float textMaxW = w - (oreSearchQuery.isEmpty() ? 24.0f : 34.0f);
        if (oreSearchQuery.isEmpty() && !searchFocused) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.search_placeholder"),
                    textX, y + 4.8f, FONT_SMALL, false, COL_TEXT_MUTED);
        } else {
            String visible = SmoothTextRenderer.trimToWidth(oreSearchQuery, textMaxW, FONT_SMALL, false);
            SmoothTextRenderer.drawString(graphics, visible, textX, y + 4.8f, FONT_SMALL, false, COL_TEXT_PRIMARY);
            if (searchFocused && (System.currentTimeMillis() / 500L) % 2 == 0) {
                float cursorX = textX + SmoothTextRenderer.measureWidth(visible, FONT_SMALL, false) + 0.8f;
                SmoothVectorGui.fillRoundedRect(graphics, cursorX, y + 4.0f, 1.0f, h - 8.0f, 0.5f, COL_BLUE);
            }
        }

        if (!oreSearchQuery.isEmpty()) {
            float cx = x + w - 13.0f;
            float cy = y + 3.5f;
            boolean cHover = isHover(mouseX, mouseY, cx, cy, 11.0f, 11.0f);
            SmoothVectorGui.drawCloseIcon(graphics, cx + 5.5f, cy + 5.5f, 2.5f, 0.85f, cHover ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
            regions.add(new InteractiveRegion(cx, cy, 11.0f, 11.0f, () -> {
                oreSearchQuery = "";
                contentScroll = 0.0;
            }));
        }

        regions.add(new InteractiveRegion(x, y, oreSearchQuery.isEmpty() ? w : w - 15.0f, h, () -> searchFocused = true));
    }

    private void renderLanternStatusPill(GuiGraphics graphics, float rightX, float y, LanternFuelComponent fuelData, LanternUpgradeComponent upgrades) {
        String label;
        int dotCol;
        int bg;
        int fg;
        if (isSelectedLanternSky()) {
            if (!fuelData.autoRefuel()) {
                label = Component.translatable("gui.etherloom.sky.status.no_core").getString();
                dotCol = COL_DANGER_TEXT;
                bg = COL_DANGER_BG_HOVER;
                fg = COL_DANGER_TEXT;
            } else if (!fuelData.enabled()) {
                label = Component.translatable("gui.etherloom.lantern.status.off").getString();
                dotCol = COL_TEXT_SECONDARY;
                bg = 0xFFE9EEF5;
                fg = COL_TEXT_SECONDARY;
            } else if (upgrades.isSkyPermanent()) {
                label = Component.translatable("tooltip.etherloom.sky.permanent").getString();
                dotCol = COL_BLUE;
                bg = COL_BLUE_SOFT;
                fg = COL_BLUE_TEXT;
            } else if (fuelData.fuelTicks() > 0) {
                label = Component.translatable("hud.etherloom.sky.ready").getString();
                dotCol = COL_BLUE;
                bg = COL_BLUE_SOFT;
                fg = COL_BLUE_TEXT;
            } else {
                label = Component.translatable("hud.etherloom.sky.charging").getString();
                dotCol = 0xFF0EA5E9;
                bg = 0xFFE0F2FE;
                fg = 0xFF0369A1;
            }
        } else if (!fuelData.hasFuel() && !(isSelectedLanternOmni() && upgrades.skyInstalled())) {
            label = Component.translatable("gui.etherloom.lantern.status.empty").getString();
            dotCol = COL_TEXT_MUTED;
            bg = 0xFFE9EEF5;
            fg = COL_TEXT_MUTED;
        } else if (fuelData.enabled()) {
            label = Component.translatable("gui.etherloom.lantern.status.on").getString();
            dotCol = COL_BLUE;
            bg = COL_BLUE_SOFT;
            fg = COL_BLUE_TEXT;
        } else {
            label = Component.translatable("gui.etherloom.lantern.status.off").getString();
            dotCol = COL_TEXT_SECONDARY;
            bg = 0xFFE9EEF5;
            fg = COL_TEXT_SECONDARY;
        }
        float w = SmoothTextRenderer.measureWidth(label, FONT_SMALL, true) + 21.0f;
        SmoothVectorGui.fillRoundedRect(graphics, rightX - w, y, w, 16.0f, 8.0f, bg);
        SmoothVectorGui.fillCircle(graphics, rightX - w + 7.5f, y + 8.0f, 2.4f, dotCol);
        SmoothTextRenderer.drawString(graphics, label, rightX - w + 13.5f, y + 3.8f, FONT_SMALL, true, fg);
    }

    // ==================== TAB 0: OVERVIEW & FUEL ====================

    private float renderOverviewTab(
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
        boolean isSky = isSelectedLanternSky();
        boolean omniHasSky = isSelectedLanternOmni() && upgrades.skyInstalled();
        boolean powerOn = isSky
                ? (fuelData.autoRefuel() && fuelData.enabled())
                : ((fuelData.hasFuel() || omniHasSky) && fuelData.enabled());
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "power",
                Component.translatable("gui.etherloom.lantern.row.power"),
                Component.translatable("gui.etherloom.lantern.tip.toggle"),
                powerOn,
                () -> sendControl(LanternGuiController.Action.TOGGLE_POWER)
        );
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "ambient",
                Component.translatable("gui.etherloom.lantern.row.ambient"),
                Component.translatable("gui.etherloom.lantern.tip.ambient"),
                fuelData.ambientParticles(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_AMBIENT_PARTICLES)
        );
        y += 7.0f;

        if (isSky) {
            return renderSkyOverviewCards(graphics, x, y, w, fuelData, upgrades);
        }

        // Quick Player / Enemy potion toggles on standalone Potion Lantern
        if (isSelectedLanternPotion()) {
            LanternPotionComponent potions = DomainLanternItem.getPotionData(lantern);
            y = renderToggleSettingRow(
                    graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "ov_pot_player",
                    Component.translatable("gui.etherloom.potion.row.player_module"),
                    Component.translatable("gui.etherloom.potion.tip.player_module"),
                    potions.playerModuleEnabled(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE)
            );
            y += 7.0f;
            y = renderToggleSettingRow(
                    graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "ov_pot_enemy",
                    Component.translatable("gui.etherloom.potion.row.enemy_module"),
                    Component.translatable("gui.etherloom.potion.tip.enemy_module"),
                    upgrades.isPotionEnemyUnlocked() && potions.enemyModuleEnabled(),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_ENEMY_MODULE)
            );
            y += 7.0f;
        }

        // Omni quick per-effect toggle card when amalgam effects, fused Sky, fused Potion, or fused Verdant are present
        LanternVerdantComponent omniVerdant = DomainLanternItem.getVerdantData(lantern);
        if (isSelectedLanternOmni() && ((fuelData.hasFuel() && !fuelData.activeEffects().isEmpty()) || upgrades.skyInstalled() || upgrades.potionInstalled() || omniVerdant.installed())) {
            List<LanternFuelType> loadedDomains = new ArrayList<>();
            if (fuelData.hasFuel()) {
                for (String effId : fuelData.activeEffects()) {
                    LanternFuelRegistry.findById(effId).ifPresent(loadedDomains::add);
                }
            }
            if (upgrades.skyInstalled()) {
                LanternFuelRegistry.findById("sky").ifPresent(loadedDomains::add);
            }
            if (omniVerdant.installed()) {
                LanternFuelRegistry.findById("verdant").ifPresent(loadedDomains::add);
            }
            LanternPotionComponent omniPotions = DomainLanternItem.getPotionData(lantern);
            int totalCells = loadedDomains.size() + (upgrades.potionInstalled() ? 2 : 0);
            if (totalCells > 0) {
                int cols = 2;
                float cellGap = 6.0f;
                float cellW = (w - 24.0f - cellGap) / cols;
                float cellH = 24.0f;
                int rows = (int) Math.ceil(totalCells / (double) cols);
                float cardH = 29.0f + rows * (cellH + 5.0f) + 5.0f;
                SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

                SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.omni_switches_title"),
                        x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);
                SmoothTextRenderer.drawRightAlignedString(graphics, Component.translatable("gui.etherloom.lantern.omni_switches_hint"),
                        x + w - 12.0f, y + 9.5f, FONT_TINY, false, COL_TEXT_MUTED);

                for (int i = 0; i < loadedDomains.size(); i++) {
                    LanternFuelType dom = loadedDomains.get(i);
                    int col = i % cols;
                    int row = i / cols;
                    float cx = x + 12.0f + col * (cellW + cellGap);
                    float cy = y + 26.0f + row * (cellH + 5.0f);
                    boolean enabled = upgrades.isEffectEnabled(dom.id());

                    SmoothVectorGui.drawRoundedCard(graphics, cx, cy, cellW, cellH, 6.5f,
                            enabled ? 0xFFF7FAFF : COL_SOFT_BTN, enabled ? 0xFFD2E3FD : COL_DIVIDER);
                    SmoothVectorGui.fillCircle(graphics, cx + 10.0f, cy + cellH * 0.5f, 3.0f,
                            enabled ? (0xFF000000 | dom.colorRgb()) : COL_TEXT_MUTED);
                    SmoothTextRenderer.drawString(graphics, dom.shortName(), cx + 17.0f, cy + 7.2f, FONT_SMALL, enabled,
                            enabled ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);

                    final String effId = dom.id();
                    renderIosSwitch(graphics, dt, clipTop, clipBottom, "ov_eff_" + effId,
                            cx + cellW - 34.0f, cy + (cellH - 16.0f) * 0.5f, enabled,
                            () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, effId));
                }

                if (upgrades.potionInstalled()) {
                    // Player Potion quick toggle cell
                    int pIdx = loadedDomains.size();
                    float pcx = x + 12.0f + (pIdx % cols) * (cellW + cellGap);
                    float pcy = y + 26.0f + (pIdx / cols) * (cellH + 5.0f);
                    boolean pOn = omniPotions.playerModuleEnabled();
                    SmoothVectorGui.drawRoundedCard(graphics, pcx, pcy, cellW, cellH, 6.5f,
                            pOn ? 0xFFFDF4FF : COL_SOFT_BTN, pOn ? 0xFFF0ABFC : COL_DIVIDER);
                    SmoothVectorGui.fillCircle(graphics, pcx + 10.0f, pcy + cellH * 0.5f, 3.0f,
                            pOn ? 0xFFD946EF : COL_TEXT_MUTED);
                    SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.short_player"),
                            pcx + 17.0f, pcy + 7.2f, FONT_SMALL, pOn, pOn ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
                    renderIosSwitch(graphics, dt, clipTop, clipBottom, "ov_eff_pot_p",
                            pcx + cellW - 34.0f, pcy + (cellH - 16.0f) * 0.5f, pOn,
                            () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE));

                    // Enemy Potion quick toggle cell
                    int eIdx = loadedDomains.size() + 1;
                    float ecx = x + 12.0f + (eIdx % cols) * (cellW + cellGap);
                    float ecy = y + 26.0f + (eIdx / cols) * (cellH + 5.0f);
                    boolean eOn = upgrades.isPotionEnemyUnlocked() && omniPotions.enemyModuleEnabled();
                    SmoothVectorGui.drawRoundedCard(graphics, ecx, ecy, cellW, cellH, 6.5f,
                            eOn ? 0xFFF0FDF4 : COL_SOFT_BTN, eOn ? 0xFF86EFAC : COL_DIVIDER);
                    SmoothVectorGui.fillCircle(graphics, ecx + 10.0f, ecy + cellH * 0.5f, 3.0f,
                            eOn ? 0xFF22C55E : COL_TEXT_MUTED);
                    SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.short_enemy"),
                            ecx + 17.0f, ecy + 7.2f, FONT_SMALL, eOn, eOn ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
                    renderIosSwitch(graphics, dt, clipTop, clipBottom, "ov_eff_pot_e",
                            ecx + cellW - 34.0f, ecy + (cellH - 16.0f) * 0.5f, eOn,
                            () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_ENEMY_MODULE));
                }
                y += cardH + 7.0f;
            }
        }

        // Fuel Gauge & Action Card
        float tankH = 68.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, tankH, 8.5f, COL_WHITE, COL_CARD_BORDER);

        Component fuelTitle = fuelOpt
                .map(ft -> Component.translatable("gui.etherloom.lantern.fuel_label", ft.displayName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        SmoothTextRenderer.drawString(graphics, fuelTitle, x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(Math.max(1, fuelData.maxFuelTicks()));
        String timeStr = DomainLanternItem.formatTicks(fuelData.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        SmoothTextRenderer.drawRightAlignedString(graphics, timeStr, x + w - 12.0f, y + 9.5f, FONT_SMALL, false, COL_TEXT_SECONDARY);

        float barX = x + 12.0f;
        float barY = y + 25.5f;
        float barW = w - 24.0f;
        float barH = 6.5f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, barY, barW, barH, barH * 0.5f, 0xFFEAEEF6);
        float fillW = barW * displayedFuelRatio;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillRoundedRect(graphics, barX, barY, Math.max(barH, fillW), barH, barH * 0.5f, COL_BLUE);
        }

        float btnY = y + 40.0f;
        float btnH = 20.0f;
        float gap = 5.0f;
        float btnW = (barW - gap * 3.0f) / 4.0f;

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

        y += tankH + 7.0f;

        // Inventory + Synced Sophisticated Backpack Fuel Picker Card
        List<InvFuelEntry> invFuels = collectInventoryFuels(lantern, fuelData, fuelOpt);
        if (selectedFuelInvSlot != -1) {
            boolean stillValid = invFuels.stream().anyMatch(e -> e.invSlot == selectedFuelInvSlot);
            if (!stillValid) {
                selectedFuelInvSlot = invFuels.isEmpty() ? -1 : invFuels.getFirst().invSlot;
            }
        } else if (!invFuels.isEmpty()) {
            selectedFuelInvSlot = invFuels.getFirst().invSlot;
        }

        float slotSize = 25.0f;
        float slotGap = 5.0f;
        int perRow = Math.max(1, (int) ((w - 24.0f + slotGap) / (slotSize + slotGap)));
        int rows = invFuels.isEmpty() ? 1 : (int) Math.ceil(invFuels.size() / (double) perRow);
        float invCardH = 29.0f + rows * (slotSize + slotGap) + 6.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, invCardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.inv_fuels"),
                x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);
        Component invHint = Component.translatable(
                isOmni ? "gui.etherloom.lantern.inv_hint_omni"
                        : (isPotion ? "gui.etherloom.lantern.inv_hint_potion"
                                : (isVerdant ? "gui.etherloom.lantern.inv_hint_verdant" : "gui.etherloom.lantern.inv_hint_normal"))
        );
        SmoothTextRenderer.drawRightAlignedString(graphics, invHint, x + w - 12.0f, y + 9.5f, FONT_TINY, false, COL_TEXT_MUTED);

        if (invFuels.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.no_inv_fuel"),
                    x + 12.0f, y + 30.0f, FONT_SMALL, false, COL_TEXT_MUTED);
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

                int sBg = selected ? COL_BLUE_SOFT : (hover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN);
                int sBorder = selected ? COL_BLUE : (hover ? 0xFFB8C7DC : COL_DIVIDER);
                SmoothVectorGui.drawRoundedCard(graphics, sx, sy, slotSize, slotSize, 6.5f, sBg, sBorder);

                graphics.renderItem(entry.stack, Math.round(sx + 4.5f), Math.round(sy + 4.5f));
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, 200.0f);
                if (entry.displayCount > 1) {
                    String cnt = formatCompactCount(entry.displayCount);
                    float cw = SmoothTextRenderer.measureWidth(cnt, 6.2f, true) + 5.0f;
                    SmoothVectorGui.fillRoundedRect(graphics, sx + slotSize - cw - 1.5f, sy + slotSize - 8.5f, cw, 7.5f, 3.5f, 0xCC1E293B);
                    SmoothTextRenderer.drawCenteredString(graphics, cnt, sx + slotSize - cw * 0.5f - 1.5f, sy + slotSize - 8.2f, 6.2f, true, COL_WHITE);
                }

                if (entry.fromBackpack) {
                    SmoothVectorGui.fillCircle(graphics, sx + 4.5f, sy + 4.5f, 2.5f, 0xFF10B981);
                    SmoothVectorGui.strokeCircle(graphics, sx + 4.5f, sy + 4.5f, 2.5f, 0.5f, COL_WHITE);
                }

                Optional<LanternFuelType> entryNormalFuel = isOmni ? Optional.empty() : LanternGuiController.findMatchingNormalFuel(entry.stack);
                boolean switchesType = entryNormalFuel.isPresent() && !entryNormalFuel.get().id().equals(currentBoundId);
                if (switchesType) {
                    SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.5f, 0xFF000000 | entryNormalFuel.get().colorRgb());
                    SmoothVectorGui.strokeCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.5f, 0.5f, COL_WHITE);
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

        return y + invCardH + 6.0f;
    }

    // ==================== TAB 1: DOMAIN EFFECTS ====================

    private float renderEffectsTab(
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
        boolean isOmni = isSelectedLanternOmni();

        // Passive armor info card
        if (lantern.getItem() instanceof DomainLanternItem dl) {
            float armorH = 38.0f;
            SmoothVectorGui.drawFloatingCard(graphics, x, y, w, armorH, 8.5f, COL_WHITE, COL_CARD_BORDER);
            SmoothVectorGui.fillCircle(graphics, x + 15.0f, y + 14.0f, 3.2f, COL_BLUE);
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.armor_title"),
                    x + 23.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);
            String badge = Component.translatable("gui.etherloom.lantern.armor_badge", dl.getArmorBonus()).getString();
            float bw = SmoothTextRenderer.measureWidth(badge, FONT_TINY, true) + 12.0f;
            SmoothVectorGui.fillRoundedRect(graphics, x + w - bw - 11.0f, y + 8.0f, bw, 13.5f, 6.5f, COL_BLUE_SOFT);
            SmoothTextRenderer.drawCenteredString(graphics, badge, x + w - bw * 0.5f - 11.0f, y + 10.6f, FONT_TINY, true, COL_BLUE_TEXT);
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.armor_desc"),
                    x + 12.0f, y + 23.5f, FONT_SMALL, false, COL_TEXT_SECONDARY);
            y += armorH + 7.0f;
        }

        List<LanternFuelType> activeDomains = new ArrayList<>();
        if (isOmni) {
            if (fuelData.hasFuel() && !fuelData.activeEffects().isEmpty()) {
                for (String effectId : fuelData.activeEffects()) {
                    LanternFuelRegistry.findById(effectId).ifPresent(activeDomains::add);
                }
            }
            if (upgrades.skyInstalled()) {
                LanternFuelRegistry.findById("sky").ifPresent(activeDomains::add);
            }
            if (upgrades.potionInstalled()) {
                LanternFuelRegistry.findById("potion").ifPresent(activeDomains::add);
            }
            if (DomainLanternItem.getVerdantData(lantern).installed()) {
                LanternFuelRegistry.findById("verdant").ifPresent(activeDomains::add);
            }
        } else {
            fuelOpt.ifPresent(activeDomains::add);
        }

        if (activeDomains.isEmpty()) {
            List<String> lines = SmoothTextRenderer.wrapLines(
                    Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint").getString(),
                    w - 24.0f, FONT_SMALL, false
            );
            float cardH = 18.0f + lines.size() * SmoothTextRenderer.lineHeight(FONT_SMALL) + 8.0f;
            SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_CARD_BORDER);
            float ly = y + 12.0f;
            for (String line : lines) {
                SmoothTextRenderer.drawString(graphics, line, x + 12.0f, ly, FONT_SMALL, false, COL_TEXT_SECONDARY);
                ly += SmoothTextRenderer.lineHeight(FONT_SMALL);
            }
            return y + cardH + 6.0f;
        }

        for (LanternFuelType domain : activeDomains) {
            boolean isPotionDomain = "potion".equals(domain.id());
            LanternPotionComponent potComp = isPotionDomain ? DomainLanternItem.getPotionData(lantern) : LanternPotionComponent.EMPTY;
            boolean effectEnabled = isPotionDomain
                    ? (potComp.playerModuleEnabled() || (upgrades.isPotionEnemyUnlocked() && potComp.enemyModuleEnabled()))
                    : (!isOmni || upgrades.isEffectEnabled(domain.id()));
            String statBadge = effectEnabled
                    ? buildDomainStatSummary(domain, isOmni, upgrades)
                    : Component.translatable("gui.etherloom.lantern.effect_disabled").getString();
            List<String> descLines = SmoothTextRenderer.wrapLines(
                    domain.effectSummary().getString(), w - 24.0f, FONT_SMALL, false
            );
            float lh = SmoothTextRenderer.lineHeight(FONT_SMALL);
            float cardH = 27.0f + descLines.size() * lh + 8.0f;

            SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_CARD_BORDER);
            SmoothVectorGui.fillCircle(graphics, x + 15.0f, y + 14.0f, 3.2f,
                    effectEnabled ? (0xFF000000 | domain.colorRgb()) : COL_TEXT_MUTED);
            SmoothTextRenderer.drawString(graphics, domain.shortName(), x + 23.0f, y + 9.0f, FONT_BODY, true,
                    effectEnabled ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);

            float badgeRightX = x + w - 11.0f;
            if (isOmni && !isPotionDomain) {
                float toggleX = x + w - 41.0f;
                final String effId = domain.id();
                renderIosSwitch(graphics, dt, clipTop, clipBottom, "fx_eff_" + effId,
                        toggleX, y + 6.5f, effectEnabled,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, effId));
                badgeRightX = toggleX - 6.0f;
            }

            float statW = SmoothTextRenderer.measureWidth(statBadge, FONT_TINY, true) + 12.0f;
            SmoothVectorGui.fillRoundedRect(graphics, badgeRightX - statW, y + 7.8f, statW, 13.5f, 6.5f,
                    effectEnabled ? COL_BLUE_SOFT : 0xFFE9EEF5);
            SmoothTextRenderer.drawCenteredString(graphics, statBadge, badgeRightX - statW * 0.5f, y + 10.5f, FONT_TINY, true,
                    effectEnabled ? COL_BLUE_TEXT : COL_TEXT_MUTED);

            float ly = y + 26.0f;
            int descCol = effectEnabled ? COL_TEXT_SECONDARY : COL_TEXT_MUTED;
            for (String line : descLines) {
                SmoothTextRenderer.drawString(graphics, line, x + 12.0f, ly, FONT_SMALL, false, descCol);
                ly += lh;
            }
            y += cardH + 7.0f;
        }

        return y;
    }

    // ==================== TAB 2: AMETHYST TUNING (OMNI) ====================

    private float renderAmethystTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        float initialY = y;
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_amethyst",
                Component.translatable("gui.etherloom.lantern.row.enable_amethyst"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("amethyst"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "amethyst")
        );
        y += 7.0f;

        int maxAmethystR = LanternUpgradeComponent.maxAmethystRadius(upgrades.amethystLevel());
        Component amethystCap = upgrades.hasAmethystXray()
                ? Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap_xray", maxAmethystR)
                : Component.translatable("gui.etherloom.lantern.upgrade.amethyst_cap", maxAmethystR);
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_AMETHYST,
                upgrades.amethystLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.amethyst_title"),
                amethystCap
        );
        y += 7.0f;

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
        y += 7.0f;

        // Track card vertical offset so clicking any ore swatch dot scrolls cleanly to the color card
        this.colorCardOffsetFromTop = Math.max(0.0f, y - initialY - 6.0f);

        // Per-Ore & Global Particle Color Card
        y = renderParticleColorCard(graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom, upgrades);
        y += 7.0f;

        // Ore Tracking + Per-Ore Color Swatch Card
        List<String> tracked = upgrades.trackedOres();
        Map<String, Integer> oreColors = upgrades.oreColors();
        List<OreTrackingHelper.OreOption> filteredOres = filterOreOptions();

        int cols = 2;
        float chipGap = 5.5f;
        float chipW = (w - 24.0f - chipGap) / cols;
        float chipH = 22.0f;
        int oreRows = filteredOres.isEmpty() ? 1 : (int) Math.ceil(filteredOres.size() / (double) cols);
        float oreCardH = 34.0f + oreRows * (chipH + 4.5f) + 6.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, oreCardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

        Component oreHeader = tracked.isEmpty()
                ? Component.translatable("gui.etherloom.lantern.ores.header_all", oreOptions.size())
                : Component.translatable("gui.etherloom.lantern.ores.header_selected", tracked.size());
        SmoothTextRenderer.drawString(graphics, oreHeader, x + 12.0f, y + 9.5f, FONT_BODY, true, COL_TEXT_PRIMARY);

        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - 66.0f, y + 6.5f, 54.0f, 16.5f,
                Component.translatable("gui.etherloom.lantern.ores.all_btn"),
                Component.translatable("gui.etherloom.lantern.tip.ores_all"),
                tracked.isEmpty() ? PillStyle.PRIMARY_BLUE : PillStyle.SOFT_BLUE,
                () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, ""));

        if (filteredOres.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.ores.no_match"),
                    x + 12.0f, y + 34.0f, FONT_SMALL, false, COL_TEXT_MUTED);
        } else {
            for (int i = 0; i < filteredOres.size(); i++) {
                OreTrackingHelper.OreOption opt = filteredOres.get(i);
                int col = i % cols;
                int row = i / cols;
                float ox = x + 12.0f + col * (chipW + chipGap);
                float oy = y + 30.0f + row * (chipH + 4.5f);
                boolean inView = oy + chipH > clipTop && oy < clipBottom;
                if (!inView) {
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

                int cBg = selected ? COL_BLUE_SOFT : (chipHover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN);
                int cBorder = editingThisColor ? COL_BLUE : (selected ? COL_BLUE : (chipHover ? 0xFFB8C7DC : COL_DIVIDER));
                SmoothVectorGui.drawRoundedCard(graphics, ox, oy, chipW, chipH, 6.5f, cBg, cBorder);

                // Ore icon
                graphics.pose().pushPose();
                graphics.pose().translate(ox + 4.0f, oy + 4.0f, 0.0f);
                graphics.pose().scale(0.84f, 0.84f, 1.0f);
                graphics.renderItem(opt.icon(), 0, 0);
                graphics.pose().popPose();

                String trimmed = SmoothTextRenderer.trimToWidth(opt.displayName().getString(), chipW - 44.0f, FONT_SMALL, selected);
                SmoothTextRenderer.drawString(graphics, trimmed, ox + 20.5f, oy + 6.5f, FONT_SMALL, selected,
                        selected ? COL_BLUE_TEXT : COL_TEXT_PRIMARY);

                // Checkmark indicator if tracked
                if (selected) {
                    SmoothVectorGui.drawCheckIcon(graphics, ox + chipW - 22.0f, oy + chipH * 0.5f, 4.2f, COL_BLUE);
                }

                // Per-ore clickable circular color swatch on right edge of chip
                if (editingThisColor || customOreRgb != null || swatchHover) {
                    SmoothVectorGui.strokeCircle(graphics, swatchCenterX, swatchCenterY, 5.2f,
                            editingThisColor ? 1.2f : 0.85f,
                            editingThisColor ? COL_BLUE : (customOreRgb != null ? COL_BLUE : 0xFFA5B4C8));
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
                // Click main body -> toggle tracking
                regions.add(new InteractiveRegion(ox, oy, chipW - 18.0f, chipH,
                        () -> sendControl(LanternGuiController.Action.TOGGLE_TRACKED_ORE, 0, key)));
                // Click right color dot -> open per-ore color editor for this exact ore!
                regions.add(new InteractiveRegion(ox + chipW - 18.0f, oy, 18.0f, chipH, () -> {
                    this.editingOreColorKey = key;
                    this.contentScroll = Mth.clamp(this.colorCardOffsetFromTop, 0.0, this.contentMaxScroll);
                }));
            }
        }

        return y + oreCardH + 6.0f;
    }

    private float renderParticleColorCard(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        boolean editingSingleOre = !editingOreColorKey.isEmpty();
        OreTrackingHelper.OreOption targetOre = editingSingleOre ? findOreOption(editingOreColorKey) : null;
        if (editingSingleOre && targetOre == null) {
            editingOreColorKey = "";
            editingSingleOre = false;
        }

        if (!editingSingleOre) {
            // GLOBAL DEFAULT MODE
            boolean autoColor = upgrades.customParticleColor() < 0;
            int curColor = autoColor ? 0x8B5CF6 : upgrades.customParticleColor();
            int customOreCount = upgrades.oreColors().size();
            float cardH = autoColor ? 48.0f : 114.0f;
            SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.lantern.color.global_title"),
                    x + 12.0f, y + 10.5f, FONT_BODY, true, COL_TEXT_PRIMARY);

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
                    customOreCount > 0 ? COL_BLUE_TEXT : COL_TEXT_MUTED);

            if (!autoColor) {
                renderColorEditorControls(graphics, mouseX, mouseY, clipTop, clipBottom, x, y + 43.0f, w, curColor, "");
            }
            return y + cardH;
        }

        // SINGLE-ORE COLOR CUSTOMIZATION MODE
        Integer customOreRgb = upgrades.oreColors().get(targetOre.key());
        boolean hasOverride = customOreRgb != null;
        int curColor = hasOverride
                ? customOreRgb
                : (upgrades.customParticleColor() >= 0 ? upgrades.customParticleColor() : targetOre.defaultColorRgb());

        float cardH = 104.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_BLUE);

        // Ore icon + Title
        graphics.pose().pushPose();
        graphics.pose().translate(x + 10.0f, y + 8.0f, 0.0f);
        graphics.pose().scale(0.88f, 0.88f, 1.0f);
        graphics.renderItem(targetOre.icon(), 0, 0);
        graphics.pose().popPose();

        Component title = Component.translatable("gui.etherloom.lantern.color.ore_title", targetOre.displayName());
        String trimmedTitle = SmoothTextRenderer.trimToWidth(title.getString(), w - 132.0f, FONT_BODY, true);
        SmoothTextRenderer.drawString(graphics, trimmedTitle, x + 28.0f, y + 10.5f, FONT_BODY, true, COL_TEXT_PRIMARY);

        // Right-aligned buttons: "恢复默认" + "切回全局"
        float backW = 44.0f;
        float resetW = 46.0f;
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - backW - 10.0f, y + 7.0f, backW, 16.5f,
                Component.translatable("gui.etherloom.lantern.color.back_global"),
                null,
                PillStyle.NEUTRAL,
                () -> this.editingOreColorKey = "");

        final String oreKey = targetOre.key();
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - backW - resetW - 14.0f, y + 7.0f, resetW, 16.5f,
                Component.translatable("gui.etherloom.lantern.color.reset_ore"),
                null,
                hasOverride ? PillStyle.SOFT_BLUE : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.SET_ORE_COLOR, LanternUpgradeComponent.AUTO_PARTICLE_COLOR, oreKey));

        renderColorEditorControls(graphics, mouseX, mouseY, clipTop, clipBottom, x, y + 32.0f, w, curColor, oreKey);
        return y + cardH;
    }

    private void renderColorEditorControls(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float py,
            float w,
            int curColor,
            String targetOreKey
    ) {
        // Color preview pill + Hex readout + 8 circular presets
        SmoothVectorGui.drawRoundedCard(graphics, x + 12.0f, py, 24.0f, 14.0f, 7.0f, 0xFF000000 | curColor, COL_CARD_BORDER);
        String hex = String.format("#%06X", curColor & 0xFFFFFF);
        SmoothTextRenderer.drawString(graphics, hex, x + 41.0f, py + 2.8f, FONT_TINY, true, COL_TEXT_SECONDARY);

        float dotX = x + 84.0f;
        for (int preset : COLOR_PRESETS) {
            boolean selected = (preset == (curColor & 0xFFFFFF));
            boolean inView = py + 14.0f > clipTop && py < clipBottom;
            boolean hover = inView && isHover(mouseX, mouseY, dotX, py, 14.0f, 14.0f);
            if (selected || hover) {
                SmoothVectorGui.strokeCircle(graphics, dotX + 7.0f, py + 7.0f, 6.2f, 1.1f, selected ? COL_BLUE : 0xFFB8C7DC);
            }
            SmoothVectorGui.fillCircle(graphics, dotX + 7.0f, py + 7.0f, 4.6f, 0xFF000000 | preset);
            if (inView) {
                final int col = preset;
                regions.add(new InteractiveRegion(dotX, py, 14.0f, 14.0f, () -> applyTargetColor(targetOreKey, col)));
            }
            dotX += 18.0f;
        }

        // Smooth interactive R / G / B vector sliders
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

    // ==================== TAB 3: BLAZE TUNING (OMNI) ====================

    private float renderBlazeTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_blaze",
                Component.translatable("gui.etherloom.lantern.row.enable_blaze"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("blaze"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "blaze")
        );
        y += 7.0f;

        int maxBlazeR = LanternUpgradeComponent.maxBlazeRadius(upgrades.blazeLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_BLAZE,
                upgrades.blazeLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.blaze_cap", maxBlazeR)
        );
        y += 7.0f;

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
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "blaze_drop",
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_title"),
                Component.translatable("gui.etherloom.lantern.ctrl.blaze_drop_desc"),
                upgrades.blazeDropString(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_BLAZE_DROP_STRING)
        );

        return y + 6.0f;
    }

    // ==================== TAB 4: SOUL TUNING (OMNI) ====================

    private float renderSoulTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            LanternUpgradeComponent upgrades
    ) {
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "tab_eff_soul",
                Component.translatable("gui.etherloom.lantern.row.enable_soul"),
                Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                upgrades.isEffectEnabled("soul"),
                () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "soul")
        );
        y += 7.0f;

        int maxSoulR = LanternUpgradeComponent.maxSoulRadius(upgrades.soulLevel());
        int maxSoulS = LanternUpgradeComponent.maxSoulStrength(upgrades.soulLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_SOUL,
                upgrades.soulLevel(),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_title"),
                Component.translatable("gui.etherloom.lantern.upgrade.soul_cap",
                        maxSoulR, formatSoulStrength(maxSoulS))
        );
        y += 7.0f;

        String soulRadText = pedestalPos.isPresent()
                ? Component.translatable("gui.etherloom.lantern.radius_pedestal",
                        upgrades.soulRadius(),
                        Math.round(upgrades.soulRadius() * SoulDomainFuel.PEDESTAL_RADIUS_MULTIPLIER)).getString()
                : Component.translatable("gui.etherloom.lantern.radius", upgrades.soulRadius()).getString();
        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                3,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius"),
                soulRadText,
                Component.translatable("gui.etherloom.lantern.ctrl.soul_radius_desc"),
                4,
                maxSoulR,
                upgrades.soulRadius(),
                val -> sendControl(LanternGuiController.Action.SET_SOUL_RADIUS, val, "")
        );
        y += 7.0f;

        String tierLabel = formatSoulStrength(upgrades.soulStrength());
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

        return y + 6.0f;
    }

    private float renderSkyOverviewCards(
            GuiGraphics graphics,
            float x,
            float y,
            float w,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        return renderSkyChargeCard(graphics, x, y, w, fuelData, upgrades, false);
    }

    private float renderSkyChargeCard(
            GuiGraphics graphics,
            float x,
            float y,
            float w,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades,
            boolean isOmniFused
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
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, hasCore ? COL_CARD_BORDER : COL_DANGER_BORDER_HOVER);

        Component title = Component.translatable("gui.etherloom.sky.charge_title");
        SmoothTextRenderer.drawString(graphics, title, x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);

        String timeStr = !hasCore
                ? Component.translatable("gui.etherloom.sky.status.no_core").getString()
                : (isPermanent
                        ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                        : SkyFlightHudOverlay.formatHudDuration(curTicks, false)
                                + " / " + SkyFlightHudOverlay.formatHudDuration(capTicks, false));
        SmoothTextRenderer.drawRightAlignedString(graphics, timeStr, x + w - 12.0f, y + 9.5f, FONT_SMALL, true,
                hasCore ? COL_BLUE_TEXT : COL_DANGER_TEXT);

        float barX = x + 12.0f;
        float barY = y + 25.5f;
        float barW = w - 24.0f;
        float barH = 6.5f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, barY, barW, barH, barH * 0.5f, 0xFFEAEEF6);
        float fillW = hasCore ? (barW * ratio) : 0.0f;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillRoundedRect(graphics, barX, barY, Math.max(barH, fillW), barH, barH * 0.5f, COL_BLUE);
        }

        // Feather + Compressed Feather count pills (player inventory + server-synced Sophisticated Backpacks)
        int feathers = countClientInventory(Items.FEATHER) + (fuelData.backpackLink() ? backpackSync.feathers() : 0);
        int compressed = countClientInventory(LanternItems.COMPRESSED_FEATHER.get())
                + (fuelData.backpackLink() ? backpackSync.compressedFeathers() : 0);
        String featherTxt = Component.translatable("gui.etherloom.sky.inv_feathers", feathers).getString();
        float fw = SmoothTextRenderer.measureWidth(featherTxt, FONT_TINY, true) + 12.0f;
        SmoothVectorGui.fillRoundedRect(graphics, barX, y + 38.5f, fw, 14.0f, 7.0f, COL_BLUE_SOFT);
        SmoothTextRenderer.drawCenteredString(graphics, featherTxt, barX + fw * 0.5f, y + 41.2f, FONT_TINY, true, COL_BLUE_TEXT);

        String compTxt = Component.translatable("gui.etherloom.sky.inv_compressed", compressed).getString();
        float cw = SmoothTextRenderer.measureWidth(compTxt, FONT_TINY, true) + 12.0f;
        float compX = barX + fw + 5.0f;
        SmoothVectorGui.fillRoundedRect(graphics, compX, y + 38.5f, cw, 14.0f, 7.0f, 0xFFE0F2FE);
        SmoothTextRenderer.drawCenteredString(graphics, compTxt, compX + cw * 0.5f, y + 41.2f, FONT_TINY, true, 0xFF0369A1);

        Component ruleLine = Component.translatable(
                !hasCore
                        ? "gui.etherloom.sky.rule_need_core"
                        : (upgrades.skyLevel() == 0
                                ? "gui.etherloom.sky.rule_auto_lv0"
                                : "gui.etherloom.sky.rule_auto")
        );
        SmoothTextRenderer.drawString(graphics, ruleLine, barX, y + 57.0f, FONT_TINY, false,
                hasCore ? COL_TEXT_SECONDARY : COL_DANGER_TEXT);

        return y + cardH + 6.0f;
    }

    // ==================== TAB 5: SKY FLIGHT TUNING & HUD POSITION ====================

    private float renderSkyTab(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            LanternFuelComponent fuelData,
            LanternUpgradeComponent upgrades
    ) {
        if (isSelectedLanternOmni()) {
            y = renderToggleSettingRow(
                    graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "tab_eff_sky",
                    Component.translatable("gui.etherloom.lantern.row.enable_sky"),
                    Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                    upgrades.isEffectEnabled("sky"),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "sky")
            );
            y += 7.0f;

            y = renderSkyChargeCard(graphics, x, y, w, fuelData, upgrades, true);
            y += 1.0f;
        }

        Component capLabel = upgrades.isSkyPermanent()
                ? Component.translatable("gui.etherloom.sky.upgrade_cap_perm")
                : Component.translatable("gui.etherloom.sky.upgrade_cap",
                        SkyFlightHudOverlay.formatHudDuration(LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel()), false));
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_SKY,
                upgrades.skyLevel(),
                Component.translatable("gui.etherloom.sky.upgrade_title"),
                capLabel
        );
        y += 7.0f;

        // Sky charging strategy settings (bidirectional sync with config/etherloom-common.toml)
        boolean featherFirst = EtherloomConfig.isSkyLastQuarterFeatherFirst();
        float prioH = 34.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, prioH, 8.5f, COL_WHITE, COL_CARD_BORDER);
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.cfg_priority"),
                x + 13.0f, y + 11.5f, FONT_BODY, false, COL_TEXT_PRIMARY);

        float pillW = 52.0f;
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
        y += prioH + 7.0f;

        boolean allowOverflow = EtherloomConfig.isSkyOverflowCompressedFallback();
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "sky_overflow_fallback",
                Component.translatable("gui.etherloom.sky.cfg_overflow"),
                Component.translatable("gui.etherloom.sky.cfg_overflow_tip"),
                allowOverflow,
                () -> {
                    boolean next = !EtherloomConfig.isSkyOverflowCompressedFallback();
                    EtherloomConfig.setSkyOverflowCompressedFallback(next);
                    sendControl(LanternGuiController.Action.SET_SKY_OVERFLOW_FALLBACK, next ? 1 : 0, "");
                }
        );
        y += 7.0f;

        // Live bidirectional Flight HUD X / Y / Scale sliders (synced with config/etherloom-common.toml)
        int hudX = EtherloomConfig.getFlightHudX();
        int hudY = EtherloomConfig.getFlightHudY();
        int hudScale = EtherloomConfig.getFlightHudScale();

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                5,
                Component.translatable("gui.etherloom.sky.hud_pos_x"),
                hudX + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"),
                0,
                100,
                hudX,
                val -> EtherloomConfig.setFlightHudPosition(val, EtherloomConfig.getFlightHudY())
        );
        y += 7.0f;

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                6,
                Component.translatable("gui.etherloom.sky.hud_pos_y"),
                hudY + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"),
                0,
                100,
                hudY,
                val -> EtherloomConfig.setFlightHudPosition(EtherloomConfig.getFlightHudX(), val)
        );
        y += 7.0f;

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                7,
                Component.translatable("gui.etherloom.sky.hud_scale"),
                hudScale + "%",
                Component.translatable("gui.etherloom.sky.hud_sync_tip"),
                50,
                200,
                hudScale,
                5,
                EtherloomConfig::setFlightHudScale
        );
        y += 7.0f;

        // Quick Presets + Interactive Drag-on-Screen Mode Card
        float presetCardH = 50.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, presetCardH, 8.5f, COL_WHITE, COL_CARD_BORDER);
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_presets_title"),
                x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);
        SmoothTextRenderer.drawRightAlignedString(graphics, Component.translatable("gui.etherloom.sky.hud_synced_badge"),
                x + w - 12.0f, y + 9.5f, FONT_TINY, false, COL_BLUE_TEXT);

        float by = y + 24.5f;
        float bh = 18.5f;
        float gap = 4.5f;
        float bx = x + 12.0f;
        float totalW = w - 24.0f;
        float dragW = 64.0f;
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

    // ==================== TAB 6: POTION DOMAIN TUNING & SLOTS ====================

    private float renderPotionTab(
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
            LanternUpgradeComponent upgrades
    ) {
        LanternPotionComponent potions = DomainLanternItem.getPotionData(lantern);

        // 1. Player Potion Module Toggle + Vessel Core Upgrade + Loaded Slots
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "pot_player_mod",
                Component.translatable("gui.etherloom.potion.row.player_module"),
                Component.translatable("gui.etherloom.potion.tip.player_module"),
                potions.playerModuleEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_PLAYER_MODULE)
        );
        y += 7.0f;

        int maxPlayerSlots = LanternUpgradeComponent.maxPotionPlayerSlots(upgrades.potionPlayerLevel());
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_POTION_PLAYER,
                upgrades.potionPlayerLevel(),
                Component.translatable("gui.etherloom.potion.upgrade_player_title"),
                Component.translatable("gui.etherloom.potion.upgrade_player_cap", maxPlayerSlots)
        );
        y += 7.0f;

        y = renderStoredPotionGridCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                Component.translatable("gui.etherloom.potion.player_slots_title", potions.playerPotions().size(), maxPlayerSlots),
                Component.translatable("gui.etherloom.potion.empty_player_hint"),
                potions.playerPotions(),
                false
        );
        y += 7.0f;

        // 2. Enemy Potion Aura Toggle + Miasma Core Upgrade + Loaded Enemy Slots
        boolean enemyUnlocked = upgrades.isPotionEnemyUnlocked();
        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "pot_enemy_mod",
                Component.translatable("gui.etherloom.potion.row.enemy_module"),
                Component.translatable("gui.etherloom.potion.tip.enemy_module"),
                enemyUnlocked && potions.enemyModuleEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_POTION_ENEMY_MODULE)
        );
        y += 7.0f;

        int enemyRadius = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
        int maxEnemySlots = LanternUpgradeComponent.maxPotionEnemySlots(upgrades.potionEnemyLevel());
        Component enemyCap = enemyUnlocked
                ? Component.translatable("gui.etherloom.potion.upgrade_enemy_cap", enemyRadius, maxEnemySlots)
                : Component.translatable("gui.etherloom.potion.upgrade_enemy_locked");
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_POTION_ENEMY,
                upgrades.potionEnemyLevel(),
                Component.translatable("gui.etherloom.potion.upgrade_enemy_title"),
                enemyCap
        );
        y += 7.0f;

        if (enemyUnlocked) {
            y = renderStoredPotionGridCard(
                    graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                    Component.translatable("gui.etherloom.potion.enemy_slots_title", potions.enemyPotions().size(), maxEnemySlots, enemyRadius),
                    Component.translatable("gui.etherloom.potion.empty_enemy_hint"),
                    potions.enemyPotions(),
                    true
            );
            y += 7.0f;
        }

        // 3. Inventory Potions Picker (vanilla & modded potions)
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
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, invCardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.inv_title"),
                x + 12.0f, y + 9.5f, FONT_BODY, true, COL_TEXT_PRIMARY);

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
        float btnW = 54.0f;
        float enemyBtnX = x + w - 10.0f - btnW;
        float playerBtnX = enemyBtnX - 4.0f - btnW;
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, playerBtnX, y + 6.5f, btnW, btnH,
                Component.translatable("gui.etherloom.potion.btn.add_player"),
                Component.translatable("gui.etherloom.potion.tip.no_consume"),
                hasSelected ? PillStyle.PRIMARY_BLUE : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.ADD_POTION_SLOT, selectedPotionInvSlot, "player"));
        renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, enemyBtnX, y + 6.5f, btnW, btnH,
                Component.translatable(stacksIntoExistingEnemy
                        ? "gui.etherloom.potion.btn.stack_enemy"
                        : "gui.etherloom.potion.btn.add_enemy"),
                Component.translatable("gui.etherloom.potion.tip.enemy_stack_rule"),
                canAddEnemy ? (stacksIntoExistingEnemy ? PillStyle.PRIMARY_BLUE : PillStyle.SOFT_BLUE) : PillStyle.DISABLED,
                () -> sendControl(LanternGuiController.Action.ADD_POTION_SLOT, selectedPotionInvSlot, "enemy"));

        if (invPotions.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.potion.no_inv_potions"),
                    x + 12.0f, y + 32.0f, FONT_SMALL, false, COL_TEXT_MUTED);
        } else {
            for (int i = 0; i < invPotions.size(); i++) {
                InvFuelEntry entry = invPotions.get(i);
                int col = i % perRow;
                int row = i / perRow;
                float sx = x + 12.0f + col * (slotSize + slotGap);
                float sy = y + 28.0f + row * (slotSize + slotGap);
                boolean inView = sy + slotSize > clipTop && sy < clipBottom;
                if (!inView) {
                    continue;
                }

                boolean selected = (entry.invSlot == selectedPotionInvSlot);
                boolean instant = PotionDomainHelper.hasInstantEffect(entry.stack);
                boolean hover = isHover(mouseX, mouseY, sx, sy, slotSize, slotSize);

                int sBg = selected ? (instant ? COL_DANGER_BG_HOVER : COL_BLUE_SOFT) : (hover ? COL_SOFT_BTN_HOVER : COL_SOFT_BTN);
                int sBorder = selected ? (instant ? COL_DANGER_TEXT : COL_BLUE) : (instant ? COL_DANGER_BORDER_HOVER : (hover ? 0xFFB8C7DC : COL_DIVIDER));
                SmoothVectorGui.drawRoundedCard(graphics, sx, sy, slotSize, slotSize, 6.5f, sBg, sBorder);

                graphics.renderItem(entry.stack, Math.round(sx + 4.5f), Math.round(sy + 4.5f));
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, 200.0f);
                if (entry.stack.getCount() > 1) {
                    String cnt = String.valueOf(entry.stack.getCount());
                    float cw = SmoothTextRenderer.measureWidth(cnt, 6.2f, true) + 5.0f;
                    SmoothVectorGui.fillRoundedRect(graphics, sx + slotSize - cw - 1.5f, sy + slotSize - 8.5f, cw, 7.5f, 3.5f, 0xCC1E293B);
                    SmoothTextRenderer.drawCenteredString(graphics, cnt, sx + slotSize - cw * 0.5f - 1.5f, sy + slotSize - 8.2f, 6.2f, true, COL_WHITE);
                }
                if (instant) {
                    SmoothVectorGui.fillCircle(graphics, sx + slotSize - 4.5f, sy + 4.5f, 2.6f, COL_DANGER_TEXT);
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
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            Component title,
            Component emptyHint,
            List<LanternPotionComponent.StoredPotionEntry> entries,
            boolean isEnemy
    ) {
        int cols = 2;
        float gap = 5.5f;
        float cellW = (w - 24.0f - gap) / cols;
        float cellH = isEnemy ? 31.0f : 26.0f;
        int rows = entries.isEmpty() ? 1 : (int) Math.ceil(entries.size() / (double) cols);
        float cardH = entries.isEmpty() ? 46.0f : (28.0f + rows * (cellH + 4.5f) + 5.0f);
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, cardH, 8.5f, COL_WHITE, COL_CARD_BORDER);

        SmoothTextRenderer.drawString(graphics, title, x + 12.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);

        if (entries.isEmpty()) {
            SmoothTextRenderer.drawString(graphics, emptyHint, x + 12.0f, y + 27.5f, FONT_SMALL, false, COL_TEXT_MUTED);
            return y + cardH;
        }

        String sideArg = isEnemy ? "enemy" : "player";
        for (int i = 0; i < entries.size(); i++) {
            LanternPotionComponent.StoredPotionEntry entry = entries.get(i);
            int col = i % cols;
            int row = i / cols;
            float cx = x + 12.0f + col * (cellW + gap);
            float cy = y + 26.0f + row * (cellH + 4.5f);
            boolean inView = cy + cellH > clipTop && cy < clipBottom;
            if (!inView) {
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

            int bg = on ? (bodyHover ? 0xFFF2F7FF : 0xFFF8FAFF) : COL_SOFT_BTN;
            int border = on ? 0xFFD2E3FD : COL_DIVIDER;
            SmoothVectorGui.drawRoundedCard(graphics, cx, cy, cellW, cellH, 6.5f, bg, border);

            // Real potion item icon (supports vanilla & modded textures)
            graphics.pose().pushPose();
            graphics.pose().translate(cx + 4.0f, cy + (cellH - 13.6f) * 0.5f, 0.0f);
            graphics.pose().scale(0.85f, 0.85f, 1.0f);
            graphics.renderItem(entry.stack(), 0, 0);
            graphics.pose().popPose();

            String summary = SmoothTextRenderer.trimToWidth(
                    PotionDomainHelper.formatShortEffectSummary(entry.stack()),
                    cellW - 52.0f,
                    FONT_SMALL,
                    on
            );
            if (isEnemy) {
                SmoothTextRenderer.drawString(graphics, summary, cx + 21.0f, cy + 4.8f,
                        FONT_SMALL, on, on ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
                int pct = LanternPotionComponent.enemyDurationPercent(entry.count());
                String sub = "×" + entry.count() + " · " + pct + "%";
                SmoothTextRenderer.drawString(graphics, sub, cx + 21.0f, cy + 16.5f,
                        FONT_TINY, true, on ? COL_BLUE_TEXT : COL_TEXT_MUTED);
            } else {
                SmoothTextRenderer.drawString(graphics, summary, cx + 21.0f, cy + (cellH - SmoothTextRenderer.lineHeight(FONT_SMALL)) * 0.5f,
                        FONT_SMALL, on, on ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
            }

            // Individual potion ON/OFF power dot button
            SmoothVectorGui.fillCircle(graphics, toggleX + 6.0f, toggleY + 6.0f, 5.5f,
                    toggleHover ? COL_BLUE_SOFT : (on ? 0xFFEAF2FF : 0xFFE5EAF3));
            SmoothVectorGui.fillCircle(graphics, toggleX + 6.0f, toggleY + 6.0f, 2.8f,
                    on ? (0xFF000000 | potRgb) : COL_TEXT_MUTED);

            // Remove (return bottle intact) button
            SmoothVectorGui.fillCircle(graphics, removeX + 6.0f, removeY + 6.0f, 5.5f,
                    removeHover ? COL_DANGER_BG_HOVER : 0xFFEEF2F7);
            SmoothVectorGui.drawCloseIcon(graphics, removeX + 6.0f, removeY + 6.0f, 2.4f, 0.85f,
                    removeHover ? COL_DANGER_TEXT : COL_TEXT_SECONDARY);

            if (removeHover) {
                queueTooltip(List.of(Component.translatable(
                        (isEnemy && entry.count() > 1)
                                ? "gui.etherloom.potion.tip.remove_stacked"
                                : "gui.etherloom.potion.tip.remove"
                )));
            } else if (toggleHover) {
                queueTooltip(List.of(Component.translatable(
                        on ? "gui.etherloom.potion.tip.toggle_off" : "gui.etherloom.potion.tip.toggle_on"
                )));
            } else if (bodyHover) {
                List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack()));
                if (isEnemy) {
                    int pct = LanternPotionComponent.enemyDurationPercent(entry.count());
                    lines.add(Component.translatable("gui.etherloom.potion.tip.enemy_stack_info", entry.count(), pct));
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

    // ==================== TAB 7: VERDANT / FERTILITY TUNING & CHEST BINDING ====================

    private float renderVerdantTab(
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
            LanternUpgradeComponent upgrades
    ) {
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lantern);

        // Banner reminding player that crop growth & auto-harvest operate only when mounted on a Light-Domain Pedestal
        float noticeH = 26.0f;
        boolean onPedestal = pedestalPos.isPresent();
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, noticeH, 7.5f,
                onPedestal ? 0xFFECFDF5 : 0xFFFFFBEB, onPedestal ? 0xFFA7F3D0 : 0xFFFDE68A);
        SmoothVectorGui.fillCircle(graphics, x + 13.0f, y + noticeH * 0.5f, 3.0f,
                onPedestal ? 0xFF16A34A : 0xFFD97706);
        SmoothTextRenderer.drawString(graphics, Component.translatable(
                onPedestal ? "gui.etherloom.verdant.pedestal_active_banner" : "gui.etherloom.verdant.pedestal_required_banner"),
                x + 21.0f, y + 8.0f, FONT_SMALL, true, onPedestal ? 0xFF15803D : 0xFFB45309);
        y += noticeH + 7.0f;

        if (isSelectedLanternOmni()) {
            y = renderToggleSettingRow(
                    graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                    "tab_eff_verdant",
                    Component.translatable("gui.etherloom.lantern.row.enable_verdant"),
                    Component.translatable("gui.etherloom.lantern.tip.effect_switch"),
                    upgrades.isEffectEnabled("verdant"),
                    () -> sendControl(LanternGuiController.Action.TOGGLE_OMNI_EFFECT, 0, "verdant")
            );
            y += 7.0f;
        }

        int maxRad = LanternVerdantComponent.maxRadius(verdant.level());
        Component capLabel = verdant.isAutoHarvestUnlocked()
                ? Component.translatable("gui.etherloom.verdant.upgrade_cap_harvest", maxRad)
                : Component.translatable("gui.etherloom.verdant.upgrade_cap", maxRad);
        y = renderUpgradeCard(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                LanternGuiController.DOMAIN_VERDANT,
                verdant.level(),
                Component.translatable("gui.etherloom.verdant.upgrade_title"),
                capLabel
        );
        y += 7.0f;

        y = renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                8,
                Component.translatable("gui.etherloom.verdant.ctrl_radius"),
                Component.translatable("gui.etherloom.lantern.radius", verdant.radius()).getString(),
                Component.translatable("gui.etherloom.verdant.ctrl_radius_desc"),
                4,
                maxRad,
                verdant.radius(),
                val -> sendControl(LanternGuiController.Action.SET_VERDANT_RADIUS, val, "")
        );
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_growth",
                Component.translatable("gui.etherloom.verdant.row.growth"),
                Component.translatable("gui.etherloom.verdant.tip.growth"),
                verdant.growthEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_GROWTH)
        );
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_satiation",
                Component.translatable("gui.etherloom.verdant.row.satiation"),
                Component.translatable("gui.etherloom.verdant.tip.satiation"),
                verdant.satiationEnabled(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_SATIATION)
        );
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_harvest",
                Component.translatable("gui.etherloom.verdant.row.harvest"),
                Component.translatable(verdant.isAutoHarvestUnlocked()
                        ? "gui.etherloom.verdant.tip.harvest"
                        : "gui.etherloom.verdant.tip.harvest_locked"),
                verdant.isAutoHarvestActive(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_HARVEST)
        );
        y += 7.0f;

        y = renderToggleSettingRow(
                graphics, mouseX, mouseY, dt, x, y, w, clipTop, clipBottom,
                "verd_trample",
                Component.translatable("gui.etherloom.verdant.row.trample"),
                Component.translatable("gui.etherloom.verdant.tip.trample"),
                verdant.preventTrample(),
                () -> sendControl(LanternGuiController.Action.TOGGLE_VERDANT_TRAMPLE)
        );
        y += 7.0f;

        // Bound Container Status Card
        float chestH = 48.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, chestH, 8.5f, COL_WHITE, COL_CARD_BORDER);
        SmoothVectorGui.fillCircle(graphics, x + 15.0f, y + 14.0f, 3.2f, verdant.hasBoundChest() ? 0xFF22C55E : COL_TEXT_MUTED);
        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.verdant.chest_title"),
                x + 23.0f, y + 9.0f, FONT_BODY, true, COL_TEXT_PRIMARY);

        if (verdant.hasBoundChest()) {
            net.minecraft.core.BlockPos bp = verdant.boundPos();
            String shortDim = verdant.boundDim().contains(":")
                    ? verdant.boundDim().substring(verdant.boundDim().indexOf(':') + 1)
                    : verdant.boundDim();
            Component coordText = Component.translatable("gui.etherloom.verdant.chest_coords",
                    bp.getX(), bp.getY(), bp.getZ(), shortDim);
            SmoothTextRenderer.drawString(graphics, coordText, x + 12.0f, y + 27.0f, FONT_SMALL, false, 0xFF15803D);

            float clrW = 54.0f;
            float clrH = 18.0f;
            renderActionPill(graphics, mouseX, mouseY, clipTop, clipBottom, x + w - clrW - 10.0f, y + 15.0f, clrW, clrH,
                    Component.translatable("gui.etherloom.verdant.btn.clear_chest"),
                    Component.translatable("gui.etherloom.verdant.tip.clear_chest"),
                    PillStyle.NEUTRAL,
                    () -> sendControl(LanternGuiController.Action.CLEAR_VERDANT_CHEST));
        } else {
            SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.verdant.chest_unbound"),
                    x + 12.0f, y + 27.0f, FONT_SMALL, false, COL_TEXT_SECONDARY);
        }

        return y + chestH + 6.0f;
    }

    // ==================== REUSABLE VECTOR SETTINGS WIDGETS ====================

    private float renderToggleSettingRow(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float dt,
            float x,
            float y,
            float w,
            float clipTop,
            float clipBottom,
            String switchKey,
            Component title,
            Component infoTooltip,
            boolean state,
            Runnable onToggle
    ) {
        float h = 34.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.5f, COL_WHITE, COL_CARD_BORDER);
        SmoothTextRenderer.drawString(graphics, title, x + 13.0f, y + 11.5f, FONT_BODY, false, COL_TEXT_PRIMARY);

        float toggleX = x + w - 42.0f;
        float toggleY = y + 9.0f;
        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, toggleX - 18.0f, y + 11.0f, infoTooltip);
        renderIosSwitch(graphics, dt, clipTop, clipBottom, switchKey, toggleX, toggleY, state, onToggle);

        return y + h;
    }

    private float renderSliderSettingRow(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            int sliderId,
            Component title,
            String valueText,
            Component infoTooltip,
            int minVal,
            int maxVal,
            int currentVal,
            java.util.function.IntConsumer onValueChange
    ) {
        return renderSliderSettingRow(
                graphics, mouseX, mouseY, clipTop, clipBottom, x, y, w,
                sliderId, title, valueText, infoTooltip, minVal, maxVal, currentVal, 1, onValueChange
        );
    }

    private float renderSliderSettingRow(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            int sliderId,
            Component title,
            String valueText,
            Component infoTooltip,
            int minVal,
            int maxVal,
            int currentVal,
            int step,
            java.util.function.IntConsumer onValueChange
    ) {
        float h = 51.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.5f, COL_WHITE, COL_CARD_BORDER);

        SmoothTextRenderer.drawString(graphics, title, x + 12.0f, y + 9.5f, FONT_BODY, false, COL_TEXT_PRIMARY);

        float valW = SmoothTextRenderer.measureWidth(valueText, FONT_TINY, true) + 12.0f;
        float valX = x + w - valW - 11.0f;
        SmoothVectorGui.fillRoundedRect(graphics, valX, y + 7.5f, valW, 14.0f, 7.0f, COL_BLUE_SOFT);
        SmoothTextRenderer.drawCenteredString(graphics, valueText, valX + valW * 0.5f, y + 10.3f, FONT_TINY, true, COL_BLUE_TEXT);

        renderInfoBadge(graphics, mouseX, mouseY, clipTop, clipBottom, valX - 16.0f, y + 8.5f, infoTooltip);

        float rowY = y + 28.0f;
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
        SmoothVectorGui.fillRoundedRect(graphics, trackX, trackY, trackW, 5.0f, 2.5f, 0xFFE5EAF3);
        float ratio = maxVal > minVal ? (currentVal - minVal) / (float) (maxVal - minVal) : 1.0f;
        float fillW = trackW * ratio;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillRoundedRect(graphics, trackX, trackY, Math.max(5.0f, fillW), 5.0f, 2.5f, COL_BLUE);
        }
        float knobCx = trackX + Mth.clamp(fillW, 5.0f, trackW - 5.0f);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 3.2f, 5.6f, 0x220F172A);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, 5.4f, COL_BLUE);
        SmoothVectorGui.fillCircle(graphics, knobCx, trackY + 2.5f, 3.6f, COL_WHITE);

        if (inView && maxVal > minVal) {
            sliderTracks.add(new SliderTrack(sliderId, trackX, rowY, trackW, 16.0f, minVal, maxVal, onValueChange));
        }

        return y + h;
    }

    private float renderUpgradeCard(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            int domainId,
            int level,
            Component title,
            Component capText
    ) {
        float h = 46.0f;
        SmoothVectorGui.drawFloatingCard(graphics, x, y, w, h, 8.5f, COL_WHITE, COL_CARD_BORDER);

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

        SmoothVectorGui.drawRoundedCard(graphics, x + 10.0f, y + 11.0f, 24.0f, 24.0f, 7.0f, COL_BLUE_SOFT, 0xFFD2E3FD);
        graphics.renderItem(matStack, Math.round(x + 14.0f), Math.round(y + 15.0f));

        String header = title.getString() + "  Lv." + level + "/" + maxLvl;
        SmoothTextRenderer.drawString(graphics, header, x + 40.0f, y + 10.0f, FONT_BODY, true, COL_TEXT_PRIMARY);
        SmoothTextRenderer.drawString(graphics, capText, x + 40.0f, y + 24.5f, FONT_TINY, false, COL_TEXT_SECONDARY);

        float btnW = 54.0f;
        float btnH = 20.0f;
        float btnX = x + w - btnW - 10.0f;
        float btnY = y + 13.0f;

        if (!maxed) {
            String countStr = owned + "/" + cost;
            int cCol = canUpgrade ? COL_BLUE_TEXT : COL_DANGER_TEXT;
            SmoothTextRenderer.drawRightAlignedString(graphics, countStr, btnX - 7.0f, y + 18.5f, FONT_SMALL, true, cCol);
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

    private void renderIosSwitch(
            GuiGraphics graphics,
            float dt,
            float clipTop,
            float clipBottom,
            String key,
            float x,
            float y,
            boolean isOn,
            Runnable onClick
    ) {
        float sw = 30.0f;
        float sh = 16.0f;
        float target = isOn ? 1.0f : 0.0f;
        float current = switchAnims.getOrDefault(key, target);
        float speed = 1.0f - (float) Math.exp(-16.0 * dt);
        current = Mth.lerp(speed, current, target);
        if (Math.abs(current - target) < 0.005f) {
            current = target;
        }
        switchAnims.put(key, current);

        int trackColor = blendColor(COL_SWITCH_OFF, COL_BLUE, current);
        SmoothVectorGui.fillRoundedRect(graphics, x, y, sw, sh, sh * 0.5f, trackColor);

        float knobCx = Mth.lerp(current, x + 8.0f, x + sw - 8.0f);
        float knobCy = y + sh * 0.5f;
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy + 0.8f, 6.1f, 0x260F172A);
        SmoothVectorGui.fillCircle(graphics, knobCx, knobCy, 5.9f, COL_WHITE);

        if (y + sh > clipTop && y < clipBottom) {
            regions.add(new InteractiveRegion(x, y, sw, sh, onClick));
        }
    }

    private void renderInfoBadge(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            Component tooltip
    ) {
        boolean inView = y + 12.0f > clipTop && y < clipBottom;
        boolean hover = inView && isHover(mouseX, mouseY, x, y, 12.0f, 12.0f);
        SmoothVectorGui.drawInfoIcon(graphics, x + 6.0f, y + 6.0f, 5.5f, hover ? COL_BLUE : COL_INFO_BADGE, COL_WHITE);
        if (hover && tooltip != null) {
            queueTooltip(List.of(tooltip));
        }
    }

    private void drawMiniStepBtn(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            boolean inView,
            float x,
            float y,
            boolean isPlus,
            boolean enabled,
            Runnable onClick
    ) {
        boolean hover = inView && enabled && isHover(mouseX, mouseY, x, y, 16.0f, 16.0f);
        int bg = !enabled ? 0xFFF5F7FA : (hover ? COL_BLUE_SOFT : COL_SOFT_BTN);
        int border = !enabled ? 0xFFECEFF5 : (hover ? COL_BLUE : COL_DIVIDER);
        int fg = !enabled ? COL_TEXT_MUTED : (hover ? COL_BLUE_TEXT : COL_TEXT_PRIMARY);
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
            GuiGraphics graphics,
            int mouseX,
            float clipTop,
            float clipBottom,
            int channel,
            String label,
            int value,
            float labelX,
            float y,
            float sliderX,
            float sliderW,
            int barColor,
            int curColor,
            String targetOreKey
    ) {
        SmoothTextRenderer.drawString(graphics, label, labelX, y + 1.0f, FONT_SMALL, true, COL_TEXT_SECONDARY);
        SmoothVectorGui.fillRoundedRect(graphics, sliderX, y + 3.5f, sliderW, 4.5f, 2.25f, 0xFFE5EAF3);
        float fillW = (value / 255.0f) * sliderW;
        if (fillW > 1.0f) {
            SmoothVectorGui.fillRoundedRect(graphics, sliderX, y + 3.5f, Math.max(4.5f, fillW), 4.5f, 2.25f, barColor);
        }
        float knobX = sliderX + Mth.clamp(fillW, 3.5f, sliderW - 3.5f);
        SmoothVectorGui.fillCircle(graphics, knobX, y + 5.75f, 4.3f, barColor);
        SmoothVectorGui.fillCircle(graphics, knobX, y + 5.75f, 2.4f, COL_WHITE);
        SmoothTextRenderer.drawString(graphics, String.valueOf(value), sliderX + sliderW + 6.5f, y + 1.2f, FONT_TINY, false, COL_TEXT_MUTED);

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
        PRIMARY_BLUE, SOFT_BLUE, NEUTRAL, NEUTRAL_BLUE, DISABLED
    }

    private void renderActionPill(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float clipTop,
            float clipBottom,
            float x,
            float y,
            float w,
            float h,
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

        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, 6.5f, bg, border);
        float fontSize = h < 18.0f ? FONT_TINY : FONT_SMALL;
        SmoothTextRenderer.drawCenteredString(graphics, label, x + w * 0.5f, y + (h - SmoothTextRenderer.lineHeight(fontSize)) * 0.5f,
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
        float alpha = age > 2200L ? 1.0f - (age - 2200L) / 600.0f : 1.0f;
        int a = Mth.clamp((int) (alpha * 242.0f), 0, 242);
        if (a <= 10) {
            return;
        }

        String msg = Component.translatable(feedbackKey).getString();
        float tw = SmoothTextRenderer.measureWidth(msg, FONT_SMALL, false) + 22.0f;
        float th = 19.0f;
        float tx = panelX + SIDEBAR_W + ((PANEL_W - SIDEBAR_W) - tw) * 0.5f;
        float ty = panelY + PANEL_H - th - 10.0f;

        SmoothVectorGui.drawSoftShadow(graphics, tx, ty, tw, th, th * 0.5f, 3.5f, 1.2f, 0x0F172A, a / 6);
        SmoothVectorGui.fillRoundedRect(graphics, tx, ty, tw, th, th * 0.5f, (a << 24) | 0x1E293B);
        SmoothTextRenderer.drawCenteredString(graphics, msg, tx + tw * 0.5f, ty + 4.8f, FONT_SMALL, false, (a << 24) | 0xFFFFFF);
    }

    /**
     * Smooth non-pixelated floating daylight tooltip card using {@link SmoothVectorGui}
     * and {@link SmoothTextRenderer}.
     */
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
            if (draggingColorChannel >= 0 && activeTab == TAB_AMETHYST) {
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
                float viewX = panelX + SIDEBAR_W + 13.0f;
                float viewW = PANEL_W - SIDEBAR_W - 32.0f;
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
    }

    private void applySliderTrack(SliderTrack track, double mouseX) {
        float ratio = Mth.clamp((float) ((mouseX - track.x) / Math.max(1.0f, track.w)), 0.0f, 1.0f);
        int value = track.min + Math.round(ratio * (track.max - track.min));
        track.onValueChange.accept(Mth.clamp(value, track.min, track.max));
    }

    // ==================== HELPERS ====================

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

    private String buildDomainStatSummary(LanternFuelType domain, boolean isOmni, LanternUpgradeComponent upgrades) {
        return switch (domain.id()) {
            case "amethyst" -> {
                int r = isOmni ? upgrades.amethystRadius() : (int) Math.round(domain.domainRadius());
                String oreMode = (isOmni && !upgrades.trackedOres().isEmpty())
                        ? Component.translatable("gui.etherloom.lantern.stat.ores_filtered", upgrades.trackedOres().size()).getString()
                        : Component.translatable("gui.etherloom.lantern.stat.ores_all").getString();
                String base = Component.translatable("gui.etherloom.lantern.radius", r).getString() + " · " + oreMode;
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
                        ? baseR * SoulDomainFuel.PEDESTAL_RADIUS_MULTIPLIER
                        : baseR);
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
            default -> Component.translatable("gui.etherloom.lantern.radius", (int) Math.round(domain.domainRadius())).getString();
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

    private List<InvFuelEntry> collectInventoryFuels(
            ItemStack lantern,
            LanternFuelComponent fuelData,
            Optional<LanternFuelType> fuelOpt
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
                            entry.sample(),
                            entry.totalCount(),
                            true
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

    private void queueTooltip(List<Component> lines) {
        deferredTooltips.add(new TooltipRequest(lines));
    }

    private static boolean isHover(int mouseX, int mouseY, float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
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

    private record InvFuelEntry(int invSlot, ItemStack stack, int displayCount, boolean fromBackpack) {
    }

    private record InteractiveRegion(float x, float y, float w, float h, Runnable action) {
    }

    private record SliderTrack(int id, float x, float y, float w, float h, int min, int max, java.util.function.IntConsumer onValueChange) {
    }

    private record TooltipRequest(List<Component> lines) {
    }
}
