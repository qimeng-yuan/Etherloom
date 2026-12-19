package com.etherloom.core.client.ui;

import com.etherloom.core.ModConstants;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraftforge.client.ForgeHooksClient;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.function.Consumer;

/**
 * Reusable 60 FPS offscreen FBO render cache for all Etherloom GUIs and HUD overlays.
 * <p>
 * Decouples GUI redraw rate (strictly capped at {@value #TARGET_FPS} FPS) from the game's
 * uncapped world frame rate: intermediate frames composite the cached FBO in a single GPU quad blit
 * with premultiplied Porter-Duff alpha, eliminating high-FPS CPU/GPU overhead.
 */
public final class ThrottledGuiLayer {

    public static final int TARGET_FPS = 60;
    public static final long FRAME_INTERVAL_NANOS = 1_000_000_000L / TARGET_FPS;

    private TextureTarget target;
    private long lastCaptureNanos = 0L;
    private boolean hasValidFrame = false;
    private boolean fboUnavailable = false;
    private boolean warnedFailure = false;

    @FunctionalInterface
    public interface FullScreenPainter {
        void paint(GuiGraphics graphics, float dtSeconds);
    }

    /**
     * Renders a full-screen GUI into an offscreen FBO at most {@value #TARGET_FPS} times per second,
     * and composites the cached texture onto the active framebuffer in one quad draw call.
     */
    public void renderFullScreen(
            GuiGraphics graphics,
            float logicalWidth,
            float logicalHeight,
            FullScreenPainter painter
    ) {
        Minecraft mc = Minecraft.getInstance();
        int physW = mc.getWindow().getWidth();
        int physH = mc.getWindow().getHeight();
        long now = System.nanoTime();

        if (fboUnavailable || physW <= 0 || physH <= 0) {
            float dt = computeDt(now);
            lastCaptureNanos = now;
            painter.paint(graphics, dt);
            return;
        }

        boolean resized = ensureTarget(physW, physH, GL11.GL_NEAREST);
        if (target == null) {
            float dt = computeDt(now);
            lastCaptureNanos = now;
            painter.paint(graphics, dt);
            return;
        }

        boolean due = !hasValidFrame || resized || (now - lastCaptureNanos >= FRAME_INTERVAL_NANOS);
        if (due) {
            float dt = hasValidFrame ? computeDt(now) : 0.016f;
            lastCaptureNanos = now;
            captureFullScreen(graphics, dt, painter);
        }

        if (target != null && hasValidFrame) {
            blitTarget(graphics, 0.0f, 0.0f, logicalWidth, logicalHeight);
        }
    }

    /**
     * Renders a compact HUD widget into a tightly-cropped offscreen FBO.
     * Re-renders only when {@code contentDirty} is true (and never faster than {@value #TARGET_FPS} FPS)
     * or when the physical target size changes; all other frames execute a single textured quad blit.
     */
    public void renderRegion(
            GuiGraphics graphics,
            float drawX,
            float drawY,
            float logicalWidth,
            float logicalHeight,
            float renderScale,
            boolean contentDirty,
            Consumer<GuiGraphics> painter
    ) {
        Minecraft mc = Minecraft.getInstance();
        double guiScale = mc.getWindow().getGuiScale();
        float clampedScale = Mth.clamp(renderScale, 0.5f, 2.0f);
        float scaledW = logicalWidth * clampedScale;
        float scaledH = logicalHeight * clampedScale;

        int maxTex = Math.max(256, RenderSystem.maxSupportedTextureSize());
        int physW = Mth.clamp(Mth.ceil(scaledW * guiScale), 1, maxTex);
        int physH = Mth.clamp(Mth.ceil(scaledH * guiScale), 1, maxTex);
        float orthoW = guiScale > 0.0 ? (float) (physW / guiScale) : scaledW;
        float orthoH = guiScale > 0.0 ? (float) (physH / guiScale) : scaledH;
        long now = System.nanoTime();

        if (fboUnavailable || mc.getWindow().getWidth() <= 0 || mc.getWindow().getHeight() <= 0) {
            graphics.pose().pushPose();
            graphics.pose().translate(drawX, drawY, 0.0f);
            painter.accept(graphics);
            graphics.pose().popPose();
            return;
        }

        boolean resized = ensureTarget(physW, physH, GL11.GL_LINEAR);
        if (target == null) {
            graphics.pose().pushPose();
            graphics.pose().translate(drawX, drawY, 0.0f);
            painter.accept(graphics);
            graphics.pose().popPose();
            return;
        }

        boolean due = !hasValidFrame || resized || (contentDirty && (now - lastCaptureNanos >= FRAME_INTERVAL_NANOS));
        if (due) {
            lastCaptureNanos = now;
            captureRegion(graphics, orthoW, orthoH, painter);
        }

        if (target != null && hasValidFrame) {
            blitTarget(graphics, drawX, drawY, orthoW, orthoH);
        }
    }

    public boolean isFrameDue(long nowNanos) {
        return !hasValidFrame || (nowNanos - lastCaptureNanos >= FRAME_INTERVAL_NANOS);
    }

    public void invalidate() {
        this.hasValidFrame = false;
    }

    public void dispose() {
        this.hasValidFrame = false;
        this.lastCaptureNanos = 0L;
        if (this.target != null) {
            TextureTarget toDestroy = this.target;
            this.target = null;
            try {
                if (RenderSystem.isOnRenderThread()) {
                    toDestroy.destroyBuffers();
                } else {
                    RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private float computeDt(long nowNanos) {
        if (lastCaptureNanos == 0L) {
            return 0.016f;
        }
        return Mth.clamp((nowNanos - lastCaptureNanos) / 1_000_000_000.0f, 0.001f, 0.08f);
    }

    private boolean ensureTarget(int physW, int physH, int filterMode) {
        if (target != null && target.width == physW && target.height == physH) {
            return false;
        }
        try {
            if (target == null) {
                target = new TextureTarget(physW, physH, true, Minecraft.ON_OSX);
            } else {
                target.resize(physW, physH, Minecraft.ON_OSX);
            }
            target.setFilterMode(filterMode);
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            hasValidFrame = false;
            return true;
        } catch (Throwable throwable) {
            fboUnavailable = true;
            dispose();
            if (!warnedFailure) {
                warnedFailure = true;
                ModConstants.LOGGER.warn("[Etherloom] Offscreen GUI FBO unavailable, falling back to direct rendering: {}", throwable.getMessage());
            }
            return false;
        }
    }

    private void captureFullScreen(GuiGraphics graphics, float dt, FullScreenPainter painter) {
        graphics.flush();
        int prevFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] prevViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);

        try {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);

            painter.paint(graphics, dt);
            graphics.flush();

            if (target != null) {
                hasValidFrame = true;
            }
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GlStateManager._viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
        }
    }

    private void captureRegion(GuiGraphics graphics, float orthoW, float orthoH, Consumer<GuiGraphics> painter) {
        graphics.flush();
        int prevFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] prevViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);

        RenderSystem.backupProjectionMatrix();
        Matrix4f ortho = new Matrix4f().setOrtho(
                0.0f,
                orthoW,
                orthoH,
                0.0f,
                1000.0f,
                ForgeHooksClient.getGuiFarPlane()
        );
        RenderSystem.setProjectionMatrix(ortho, VertexSorting.ORTHOGRAPHIC_Z);

        graphics.pose().pushPose();
        graphics.pose().last().pose().identity();
        graphics.pose().last().normal().identity();

        try {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);

            painter.accept(graphics);
            graphics.flush();

            if (target != null) {
                hasValidFrame = true;
            }
        } finally {
            graphics.pose().popPose();
            RenderSystem.restoreProjectionMatrix();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GlStateManager._viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
        }
    }

    private void blitTarget(GuiGraphics graphics, float x, float y, float w, float h) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
        );
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());

        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        buf.vertex(mat, x, y + h, 0.0f).uv(0.0f, 0.0f).color(255, 255, 255, 255).endVertex();
        buf.vertex(mat, x + w, y + h, 0.0f).uv(1.0f, 0.0f).color(255, 255, 255, 255).endVertex();
        buf.vertex(mat, x + w, y, 0.0f).uv(1.0f, 1.0f).color(255, 255, 255, 255).endVertex();
        buf.vertex(mat, x, y, 0.0f).uv(0.0f, 1.0f).color(255, 255, 255, 255).endVertex();

        BufferBuilder.RenderedBuffer mesh = buf.endOrDiscardIfEmpty();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
    }
}
