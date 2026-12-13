package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledScreen;
import com.etherloom.core.config.EtherloomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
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

    public WeaveHudPositionScreen(Screen parent) {
        super(Component.translatable("gui.etherloom.weaving.hud_editor_title"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    protected void renderThrottled(GuiGraphics graphics, int mouseX, int mouseY, float dt) {
        SmoothVectorGui.fillRect(graphics, 0, 0, this.width, this.height, 0x380F172A);

        int posX = EtherloomConfig.getWeaveHudX();
        int posY = EtherloomConfig.getWeaveHudY();
        int scalePct = EtherloomConfig.getWeaveHudScale();
        float scale = scalePct / 100.0f;
        float hudW = LawWeaveHudOverlay.scaledRefWidth(scale);
        float hudH = LawWeaveHudOverlay.scaledRefHeight(scale);
        float hudX = LawWeaveHudOverlay.computeX(this.width, posX, scale);
        float hudY = LawWeaveHudOverlay.computeY(this.height, posY, scale);

        // Center alignment guides
        float hair = Math.max(0.55f, SmoothVectorGui.pixelUnit());
        if (Math.abs(posX - 50) <= 2) {
            SmoothVectorGui.fillRect(graphics, this.width * 0.5f, 0, hair, this.height, 0x883478F6);
        }
        if (Math.abs(posY - 50) <= 2) {
            SmoothVectorGui.fillRect(graphics, 0, this.height * 0.5f, this.width, hair, 0x883478F6);
        }

        // Floating control bar
        buttons.clear();
        float barW = 368.0f;
        float barH = 54.0f;
        float barX = (this.width - barW) * 0.5f;
        float barY = posY < 26 ? (this.height - barH - 14.0f) : 14.0f;

        SmoothVectorGui.drawSoftShadow(graphics, barX, barY, barW, barH, 10.0f, 6.0f, 2.0f, 0x0F172A, 32);
        SmoothVectorGui.drawRoundedCard(graphics, barX, barY, barW, barH, 10.0f, 0xF8FFFFFF, 0xFFDCE3EE);

        SmoothTextRenderer.drawString(graphics, Component.translatable("gui.etherloom.sky.hud_editor_hint"),
                barX + 12.0f, barY + 8.5f, 7.8f, true, 0xFF1E293B);
        String coords = "X: " + posX + "%  Y: " + posY + "%  " + scalePct + "%";
        SmoothTextRenderer.drawRightAlignedString(graphics, coords, barX + barW - 12.0f, barY + 8.8f, 7.4f, true, 0xFF2563EB);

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

        // Draggable live scaled preview card
        boolean hoverHud = isHover(mouseX, mouseY, hudX, hudY, hudW, hudH);
        LawWeaveHudOverlay.renderPreviewCard(graphics, hudX, hudY, scale);
        if (dragging || hoverHud) {
            SmoothVectorGui.drawRoundedStroke(
                    graphics, hudX - 1.5f, hudY - 1.5f,
                    hudW + 3.0f, hudH + 3.0f,
                    8.0f * scale + 1.5f, dragging ? 1.4f : 1.0f, 0xFF3478F6
            );
        }
    }

    private float drawPresetBtn(
            GuiGraphics graphics, int mouseX, int mouseY,
            float x, float y, float w, float h,
            Component label, boolean primary, Runnable action
    ) {
        boolean hover = isHover(mouseX, mouseY, x, y, w, h);
        int bg = primary ? (hover ? 0xFF2563EB : 0xFF3478F6) : (hover ? 0xFFEAF2FF : 0xFFF2F5FA);
        int border = primary ? bg : (hover ? 0xFFB5D1FC : 0xFFE5EAF2);
        int fg = primary ? 0xFFFFFFFF : (hover ? 0xFF2563EB : 0xFF334155);
        SmoothVectorGui.drawRoundedCard(graphics, x, y, w, h, 6.0f, bg, border);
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
