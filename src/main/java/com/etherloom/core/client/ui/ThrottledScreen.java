package com.etherloom.core.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base {@link Screen} for all current and future Etherloom GUIs.
 * <p>
 * Renders an optional native Minecraft live frosted backdrop blur behind a strictly
 * {@value ThrottledGuiLayer#TARGET_FPS} FPS offscreen {@link ThrottledGuiLayer} FBO so
 * translucent acrylic glass panels stay silky-smooth without penalizing world frame rates,
 * and guarantees clean GPU buffer disposal on close.
 */
public abstract class ThrottledScreen extends Screen {

    private final ThrottledGuiLayer throttledLayer = new ThrottledGuiLayer();

    protected ThrottledScreen(Component title) {
        super(title);
    }

    /**
     * Enables the native frosted backdrop blur behind translucent acrylic glass windows.
     * Override to return {@code false} for transparent HUD drag-position editors.
     */
    protected boolean useFrostedBackdrop() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        throttledLayer.invalidate();
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (useFrostedBackdrop() && this.minecraft != null && this.minecraft.level != null) {
            try {
                this.renderBlurredBackground(partialTick);
            } catch (Throwable ignored) {
            }
        }
        throttledLayer.renderFullScreen(
                graphics,
                this.width,
                this.height,
                (g, dt) -> renderThrottled(g, mouseX, mouseY, dt)
        );
    }

    /**
     * Renders the screen contents at up to {@value ThrottledGuiLayer#TARGET_FPS} FPS.
     *
     * @param dt elapsed time in seconds since the previous throttled GUI frame
     */
    protected abstract void renderThrottled(GuiGraphics graphics, int mouseX, int mouseY, float dt);

    protected void invalidateGuiCache() {
        throttledLayer.invalidate();
    }

    @Override
    public void removed() {
        throttledLayer.dispose();
        super.removed();
    }
}
