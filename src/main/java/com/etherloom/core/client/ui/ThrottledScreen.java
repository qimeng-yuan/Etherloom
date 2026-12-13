package com.etherloom.core.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base {@link Screen} for all current and future Etherloom GUIs.
 * <p>
 * Automatically caps GUI redraws to {@value ThrottledGuiLayer#TARGET_FPS} FPS via an offscreen
 * {@link ThrottledGuiLayer} FBO while letting the underlying Minecraft world run at uncapped FPS,
 * and guarantees clean GPU buffer disposal when the screen closes.
 */
public abstract class ThrottledScreen extends Screen {

    private final ThrottledGuiLayer throttledLayer = new ThrottledGuiLayer();

    protected ThrottledScreen(Component title) {
        super(title);
    }

    @Override
    protected void init() {
        super.init();
        throttledLayer.invalidate();
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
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
