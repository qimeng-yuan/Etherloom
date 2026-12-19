package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.EtherloomTheme;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.client.ui.UiMotion;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Interactive 60 FPS drag-to-place &amp; live-scale editor for {@link LawWeaveHudOverlay}.
 * Persists changes immediately to {@link EtherloomConfig} ({@code config/etherloom-common.toml}).
 */
public class WeaveHudPositionScreen extends ThrottledScreen {

    private final Screen parent;
    private final List<ButtonHit> buttons = new ArrayList<>();

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;

    private float openAnim = 0.0f;
    private boolean closing = false;
    private float barYAnim = -1.0f;
    private float displayHudX = -1.0f;
    private float displayHudY = -1.0f;
    private float displayScale = -1.0f;
    private float guideXAlpha = 0.0f;
    private float guideYAlpha = 0.0f;
    private float hudRingAnim = 0.0f;

    public WeaveHudPositionScreen(Screen parent) {
        super(Component.translatable("gui.etherloom.weaving.hud_editor_title"));
        this.parent = parent;
    }

    @Override
    protected boolean useFrostedBackdrop() {
        return false; // Keep live game HUD crisp and unblurred while placing
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (!closing) {
            closing = true;
            dragging = false;
        }
    }

    @Override
    protected void renderThrottled(GuiGraphics graphics, int mouseX, int mouseY, float dt) {
        EtherloomTheme.tick(dt);

        if (closing) {
            openAnim = Math.max(0.0f, openAnim - dt * 8.2f);
            if (openAnim <= 0.01f) {
                Minecraft.getInstance().setScreen(parent);
                return;
            }
        } else {
            openAnim = Math.min(1.0f, openAnim + dt * 6.0f);
        }

        float eased = UiMotion.easeOutCubic(openAnim);
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, EtherloomTheme.scrimColor(0.55f * eased));

        int posX = EtherloomConfig.getWeaveHudX();
        int posY = EtherloomConfig.getWeaveHudY();
        int scalePct = EtherloomConfig.getWeaveHudScale();
        float targetScale = scalePct / 100.0f;
        displayScale = displayScale < 0.0f ? targetScale : UiMotion.expLerp(displayScale, targetScale, 20.0f, dt);

        float hudW = LawWeaveHudOverlay.scaledRefWidth(displayScale);
        float hudH = LawWeaveHudOverlay.scaledRefHeight(displayScale);
        float targetHudX = LawWeaveHudOverlay.computeX(this.width, posX, displayScale);
        float targetHudY = LawWeaveHudOverlay.computeY(this.height, posY, displayScale);
        if (displayHudX < 0.0f || dragging) {
            displayHudX = targetHudX;
            displayHudY = targetHudY;
        } else {
            displayHudX = UiMotion.expLerp(displayHudX, targetHudX, 20.0f, dt);
            displayHudY = UiMotion.expLerp(displayHudY, targetHudY, 20.0f, dt);
        }

        // Smooth fading center alignment guides
        guideXAlpha = UiMotion.expLerp(guideXAlpha, Math.abs(posX - 50) <= 2 ? 1.0f : 0.0f, 16.0f, dt);
        guideYAlpha = UiMotion.expLerp(guideYAlpha, Math.abs(posY - 50) <= 2 ? 1.0f : 0.0f, 16.0f, dt);
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        if (guideXAlpha > 0.02f) {
            SmoothVectorGui.fillRect(graphics, this.width * 0.5f, 0, hair, this.height,
                    EtherloomTheme.withAlpha(EtherloomTheme.accentPrimary(), Math.round(145.0f * guideXAlpha * eased)));
        }
        if (guideYAlpha > 0.02f) {
            SmoothVectorGui.fillRect(graphics, 0, this.height * 0.5f, this.width, hair,
                    EtherloomTheme.withAlpha(EtherloomTheme.accentPrimary(), Math.round(145.0f * guideYAlpha * eased)));
        }

        // Floating frosted control bar with smooth auto-dodge flip
        buttons.clear();
        List<Component> hoveredTip = null;
        float barW = 372.0f;
        float barH = 54.0f;
        float barX = (this.width - barW) * 0.5f;
        boolean bottomMode = posY < 26;
        float targetBarY = bottomMode ? (this.height - barH - 14.0f) : 14.0f;
        barYAnim = barYAnim < 0.0f ? targetBarY : UiMotion.expLerp(barYAnim, targetBarY, 13.0f, dt);
        float slideSign = bottomMode ? 1.0f : -1.0f;
        float barY = barYAnim + (1.0f - eased) * 14.0f * slideSign;

        float barScale = Mth.lerp(eased, 0.96f, 1.0f);
        float barCx = barX + barW * 0.5f;
        float barCy = barY + barH * 0.5f;
        graphics.pose().pushPose();
        graphics.pose().translate(barCx, barCy, 0.0f);
        graphics.pose().scale(barScale, barScale, 1.0f);
        graphics.pose().translate(-barCx, -barCy, 0.0f);

        SmoothVectorGui.drawFrostedGlassPanel(
                graphics, barX, barY, barW, barH, 12.0f,
                EtherloomTheme.glassHeaderTop(), EtherloomTheme.glassHeaderBottom(),
                EtherloomTheme.glassBorder(), EtherloomTheme.shadowRgb(),
                EtherloomTheme.windowShadowAlpha(), EtherloomTheme.glassInnerGlowLeft()
        );

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_editor_hint"),
                barX + 12.0f, barY + 8.5f, 7.8f, true, EtherloomTheme.textPrimary());

        // Theme toggle button on top-right of control bar
        float themeD = 14.5f;
        float themeX = barX + barW - 10.0f - themeD;
        float themeY = barY + 6.5f;
        boolean themeHover = isHover(mouseX, mouseY, themeX, themeY, themeD, themeD);
        EtherloomTheme.drawThemeToggleButton(graphics, themeX, themeY, themeD, themeHover);
        if (themeHover) {
            hoveredTip = EtherloomTheme.themeToggleTooltip();
        }
        buttons.add(new ButtonHit(themeX, themeY, themeD, themeD, () -> {
            EtherloomConfig.cycleGuiThemeMode();
            EtherloomTheme.triggerThemeSwitchAnim();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), 1.14f, 0.42f));
            invalidateGuiCache();
        }));

        String coords = "X: " + posX + "%  Y: " + posY + "%  " + scalePct + "%";
        SmoothTextRenderer.drawRightAlignedString(graphics, coords, themeX - 7.0f, barY + 8.8f, 7.4f, true,
                EtherloomTheme.accentText());

        float py = barY + 26.5f;
        float ph = 19.0f;
        float px = barX + 10.0f;
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 54.0f, ph,
                Component.translatable("gui.etherloom.weaving.preset_crosshair"), false, () -> EtherloomConfig.setWeaveHudPosition(50, 56));
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 44.0f, ph,
                Component.translatable("gui.etherloom.sky.preset_top"), false, () -> EtherloomConfig.setWeaveHudPosition(50, 5));
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 36.0f, ph,
                Component.translatable("gui.etherloom.sky.preset_tl"), false, () -> EtherloomConfig.setWeaveHudPosition(2, 5));
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 36.0f, ph,
                Component.translatable("gui.etherloom.sky.preset_tr"), false, () -> EtherloomConfig.setWeaveHudPosition(98, 5));

        px += 4.0f;
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 19.0f, ph,
                Component.literal("-"), false, () -> EtherloomConfig.setWeaveHudScale(EtherloomConfig.getWeaveHudScale() - 10));
        px = drawPresetBtn(graphics, mouseX, mouseY, px, py, 36.0f, ph,
                Component.literal("100%"), false, () -> EtherloomConfig.setWeaveHudScale(100));
        drawPresetBtn(graphics, mouseX, mouseY, px, py, 19.0f, ph,
                Component.literal("+"), false, () -> EtherloomConfig.setWeaveHudScale(EtherloomConfig.getWeaveHudScale() + 10));

        drawPresetBtn(graphics, mouseX, mouseY, barX + barW - 68.0f, py, 58.0f, ph,
                Component.translatable("gui.etherloom.sky.hud_done"), true, this::onClose);
        graphics.pose().popPose();

        // Draggable live scaled preview card with smooth highlight ring
        boolean hoverHud = isHover(mouseX, mouseY, displayHudX, displayHudY, hudW, hudH);
        hudRingAnim = UiMotion.expLerp(hudRingAnim, (dragging || hoverHud) ? 1.0f : 0.0f, 18.0f, dt);
        LawWeaveHudOverlay.renderPreviewCard(graphics, displayHudX, displayHudY, displayScale);
        if (hudRingAnim > 0.02f) {
            SmoothVectorGui.drawRoundedStroke(
                    graphics, displayHudX - 1.5f, displayHudY - 1.5f,
                    hudW + 3.0f, hudH + 3.0f,
                    9.0f * displayScale + 1.5f, Mth.lerp(hudRingAnim, 0.8f, dragging ? 1.45f : 1.1f),
                    EtherloomTheme.withAlpha(EtherloomTheme.accentPrimary(), Math.round(255.0f * hudRingAnim))
            );
        }

        if (hoveredTip != null && !closing) {
            SmoothVectorGui.drawSmoothTooltip(graphics, hoveredTip, mouseX, mouseY, this.width, this.height, dt);
        } else {
            SmoothVectorGui.decayTooltipAnim(dt);
        }
    }

    private float drawPresetBtn(
            GuiGraphics graphics, int mouseX, int mouseY,
            float x, float y, float w, float h,
            Component label, boolean primary, Runnable action
    ) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int bg = primary
                ? (hover ? EtherloomTheme.accentPrimaryHover() : EtherloomTheme.accentPrimary())
                : (hover ? EtherloomTheme.accentSoftFill() : EtherloomTheme.softBtnFill());
        int border = primary ? bg : (hover ? EtherloomTheme.accentSoftBorder() : EtherloomTheme.cardBorder());
        int fg = primary ? 0xFFFFFFFF : (hover ? EtherloomTheme.accentText() : EtherloomTheme.textSecondary());
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, 7.0f, bg, border);
        SmoothTextRenderer.drawCenteredString(graphics, label, x + w * 0.5f,
                y + (h - SmoothTextRenderer.lineHeight(7.2f)) * 0.5f, 7.2f, primary, fg);
        buttons.add(new ButtonHit(x, y, w, h, action));
        return x + w + 4.0f;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0) {
            int delta = scrollY > 0.0 ? 5 : -5;
            EtherloomConfig.setWeaveHudScale(EtherloomConfig.getWeaveHudScale() + delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (ButtonHit btn : buttons) {
            if (mouseX >= btn.x && mouseX < btn.x + btn.w && mouseY >= btn.y && mouseY < btn.y + btn.h) {
                btn.action.run();
                return true;
            }
        }
        float scale = EtherloomConfig.getWeaveHudScaleFactor();
        float hudW = LawWeaveHudOverlay.scaledRefWidth(scale);
        float hudH = LawWeaveHudOverlay.scaledRefHeight(scale);
        float hudX = LawWeaveHudOverlay.computeX(this.width, EtherloomConfig.getWeaveHudX(), scale);
        float hudY = LawWeaveHudOverlay.computeY(this.height, EtherloomConfig.getWeaveHudY(), scale);
        if (mouseX >= hudX - 4 && mouseX <= hudX + hudW + 4
                && mouseY >= hudY - 4 && mouseY <= hudY + hudH + 4) {
            dragging = true;
            dragOffsetX = (float) mouseX - hudX;
            dragOffsetY = (float) mouseY - hudY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && dragging) {
            float scale = EtherloomConfig.getWeaveHudScaleFactor();
            float availW = Math.max(1.0f, this.width - LawWeaveHudOverlay.scaledRefWidth(scale));
            float availH = Math.max(1.0f, this.height - LawWeaveHudOverlay.scaledRefHeight(scale));
            int pctX = Mth.clamp(Math.round(((float) mouseX - dragOffsetX) / availW * 100.0f), 0, 100);
            int pctY = Mth.clamp(Math.round(((float) mouseY - dragOffsetY) / availH * 100.0f), 0, 100);
            if (Math.abs(pctX - 50) <= 1) {
                pctX = 50;
            }
            EtherloomConfig.setWeaveHudPosition(pctX, pctY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private static boolean isHover(int mx, int my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private record ButtonHit(float x, float y, float w, float h, Runnable action) {
    }
}
