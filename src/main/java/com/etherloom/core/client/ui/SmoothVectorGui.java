package com.etherloom.core.client.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolution-independent smooth vector 2D renderer built directly on Blaze3D floating-point
 * triangle meshes with 1-physical-pixel sub-pixel anti-aliasing.
 * <p>
 * Uses precomputed trigonometric lookup tables, zero-allocation scratch perimeter buffers,
 * single-draw-call batched cards/icons, and premultiplied-safe Porter-Duff alpha blending.
 */
public final class SmoothVectorGui {

    private static final int CORNER_SEGMENTS = 8;
    private static final int CIRCLE_SEGMENTS = 24;
    private static final int MAX_PERIMETER_PTS = (CORNER_SEGMENTS + 1) * 4;

    // Precomputed corner unit vectors [4 corners][CORNER_SEGMENTS + 1]
    private static final float[][] CORNER_COS = new float[4][CORNER_SEGMENTS + 1];
    private static final float[][] CORNER_SIN = new float[4][CORNER_SEGMENTS + 1];

    // Precomputed full-circle unit vectors [CIRCLE_SEGMENTS + 1]
    private static final float[] CIRCLE_COS = new float[CIRCLE_SEGMENTS + 1];
    private static final float[] CIRCLE_SIN = new float[CIRCLE_SEGMENTS + 1];

    // Zero-allocation render-thread scratch buffers
    private static final float[] SCRATCH_PX = new float[MAX_PERIMETER_PTS];
    private static final float[] SCRATCH_PY = new float[MAX_PERIMETER_PTS];
    private static final float[] SCRATCH_NX = new float[MAX_PERIMETER_PTS];
    private static final float[] SCRATCH_NY = new float[MAX_PERIMETER_PTS];

    // Smooth animated tooltip state (shared across screens, resets cleanly when idle)
    private static float tooltipVisAnim = 0.0f;
    private static float tooltipCurX = 0.0f;
    private static float tooltipCurY = 0.0f;
    private static boolean tooltipPositioned = false;
    private static long tooltipLastFrameMs = 0L;

    static {
        double[] starts = {-Math.PI * 0.5, 0.0, Math.PI * 0.5, Math.PI};
        for (int c = 0; c < 4; c++) {
            double start = starts[c];
            for (int s = 0; s <= CORNER_SEGMENTS; s++) {
                double ang = start + (Math.PI * 0.5) * (s / (double) CORNER_SEGMENTS);
                CORNER_COS[c][s] = (float) Math.cos(ang);
                CORNER_SIN[c][s] = (float) Math.sin(ang);
            }
        }
        for (int i = 0; i <= CIRCLE_SEGMENTS; i++) {
            double ang = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            CIRCLE_COS[i] = (float) Math.cos(ang);
            CIRCLE_SIN[i] = (float) Math.sin(ang);
        }
    }

    private SmoothVectorGui() {
    }

    /**
     * Size of 1 physical monitor pixel expressed in Minecraft GUI coordinate units.
     */
    public static float pixelUnit() {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        return scale > 0.0 ? (float) (1.0 / scale) : 0.5f;
    }

    public static void fillRoundedRect(GuiGraphics graphics, float x, float y, float w, float h, float radius, int argb) {
        fillRoundedRect(graphics, x, y, w, h, radius, radius, radius, radius, argb);
    }

    public static void fillRoundedRect(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendRoundedFill(buf, mat, x, y, w, h, rTL, rTR, rBR, rBL, argb);
        endColorMesh(buf);
    }

    public static void drawRoundedStroke(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            float thickness,
            int argb
    ) {
        drawRoundedStroke(graphics, x, y, w, h, radius, radius, radius, radius, thickness, argb);
    }

    public static void drawRoundedStroke(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            float thickness,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0.0f || h <= 0.0f || thickness <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendRoundedStroke(buf, mat, x, y, w, h, rTL, rTR, rBR, rBL, thickness, argb);
        endColorMesh(buf);
    }

    public static void drawSoftShadow(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            float spread,
            float offsetY,
            int shadowRgb,
            int maxAlpha
    ) {
        if (maxAlpha <= 0 || spread <= 0.0f || w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendSoftShadow(buf, mat, x, y, w, h, radius, spread, offsetY, shadowRgb, maxAlpha);
        endColorMesh(buf);
    }

    /**
     * Crisp rounded card with fill and hairline vector border emitted in a SINGLE draw call.
     */
    public static void drawRoundedCard(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int fillArgb,
            int borderArgb
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendRoundedFill(buf, mat, x, y, w, h, radius, radius, radius, radius, fillArgb);
        appendRoundedStroke(buf, mat, x, y, w, h, radius, radius, radius, radius, Math.max(0.55f, pixelUnit()), borderArgb);
        endColorMesh(buf);
    }

    /**
     * Floating card with ambient shadow, fill, and hairline border emitted in a SINGLE draw call.
     */
    public static void drawFloatingCard(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int fillArgb,
            int borderArgb
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendSoftShadow(buf, mat, x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, radius, 2.8f, 1.0f,
                EtherloomTheme.shadowRgb(), EtherloomTheme.cardShadowAlpha());
        appendRoundedFill(buf, mat, x, y, w, h, radius, radius, radius, radius, fillArgb);
        appendRoundedStroke(buf, mat, x, y, w, h, radius, radius, radius, radius, Math.max(0.55f, pixelUnit()), borderArgb);
        endColorMesh(buf);
    }

    public static void fillCircle(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || radius <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendFillCircle(buf, mat, cx, cy, radius, argb);
        endColorMesh(buf);
    }

    public static void strokeCircle(GuiGraphics graphics, float cx, float cy, float radius, float thickness, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || radius <= 0.0f || thickness <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendStrokeCircle(buf, mat, cx, cy, radius, thickness, argb);
        endColorMesh(buf);
    }

    public static void drawLine(GuiGraphics graphics, float x1, float y1, float x2, float y2, float thickness, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendLine(buf, mat, x1, y1, x2, y2, thickness, argb);
        endColorMesh(buf);
    }

    public static void fillRect(GuiGraphics graphics, float x, float y, float w, float h, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0.0f || h <= 0.0f) {
            return;
        }
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        emitQuad(buf, mat,
                x, y, r, g, b, a,
                x + w, y, r, g, b, a,
                x + w, y + h, r, g, b, a,
                x, y + h, r, g, b, a);
        endColorMesh(buf);
    }

    // ==================== SINGLE-DRAW-CALL VECTOR ICONS ====================

    public static void drawCloseIcon(GuiGraphics graphics, float cx, float cy, float halfSize, float thickness, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendLine(buf, mat, cx - halfSize, cy - halfSize, cx + halfSize, cy + halfSize, thickness, argb);
        appendLine(buf, mat, cx + halfSize, cy - halfSize, cx - halfSize, cy + halfSize, thickness, argb);
        endColorMesh(buf);
    }

    public static void drawSearchIcon(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float t = Math.max(0.75f, pixelUnit() * 1.4f);
        float d = radius * 0.72f;
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendStrokeCircle(buf, mat, cx - 0.6f, cy - 0.6f, radius, t, argb);
        appendLine(buf, mat, cx - 0.6f + d, cy - 0.6f + d, cx + radius + 1.6f, cy + radius + 1.6f, t * 1.1f, argb);
        endColorMesh(buf);
    }

    public static void drawPlusIcon(GuiGraphics graphics, float cx, float cy, float halfSize, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float t = Math.max(0.85f, pixelUnit() * 1.6f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendLine(buf, mat, cx - halfSize, cy, cx + halfSize, cy, t, argb);
        appendLine(buf, mat, cx, cy - halfSize, cx, cy + halfSize, t, argb);
        endColorMesh(buf);
    }

    public static void drawMinusIcon(GuiGraphics graphics, float cx, float cy, float halfSize, int argb) {
        float t = Math.max(0.85f, pixelUnit() * 1.6f);
        drawLine(graphics, cx - halfSize, cy, cx + halfSize, cy, t, argb);
    }

    public static void drawInfoIcon(GuiGraphics graphics, float cx, float cy, float radius, int bgArgb, int fgArgb) {
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendFillCircle(buf, mat, cx, cy, radius, bgArgb);
        appendFillCircle(buf, mat, cx, cy - radius * 0.42f, Math.max(0.65f, radius * 0.16f), fgArgb);
        float stemW = Math.max(0.9f, radius * 0.24f);
        appendRoundedFill(buf, mat, cx - stemW * 0.5f, cy - radius * 0.12f, stemW, radius * 0.62f,
                stemW * 0.45f, stemW * 0.45f, stemW * 0.45f, stemW * 0.45f, fgArgb);
        endColorMesh(buf);
    }

    public static void drawCheckIcon(GuiGraphics graphics, float cx, float cy, float size, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float t = Math.max(0.85f, pixelUnit() * 1.7f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendLine(buf, mat, cx - size * 0.52f, cy + size * 0.05f, cx - size * 0.12f, cy + size * 0.45f, t, argb);
        appendLine(buf, mat, cx - size * 0.14f, cy + size * 0.44f, cx + size * 0.56f, cy - size * 0.42f, t, argb);
        endColorMesh(buf);
    }

    /**
     * Crisp anti-aliased vector Eye icon for Weave Vision visibility toggles (open eye or slashed hidden eye).
     */
    public static void drawEyeIcon(GuiGraphics graphics, float cx, float cy, float halfWidth, boolean open, int argb) {
        if (((argb >>> 24) & 0xFF) == 0 || halfWidth <= 0.5f) {
            return;
        }
        float t = Math.max(0.75f, pixelUnit() * 1.35f);
        float halfH = halfWidth * 0.56f;
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        // Smooth almond eye contour (8 segments top + 8 segments bottom)
        int segs = 8;
        float prevTx = cx - halfWidth, prevTy = cy;
        float prevBx = cx - halfWidth, prevBy = cy;
        for (int i = 1; i <= segs; i++) {
            float u = i / (float) segs;
            float px = Mth.lerp(u, cx - halfWidth, cx + halfWidth);
            float arch = (float) Math.sin(Math.PI * u) * halfH;
            float ty = cy - arch;
            float by = cy + arch;
            appendLine(buf, mat, prevTx, prevTy, px, ty, t, argb);
            appendLine(buf, mat, prevBx, prevBy, px, by, t, argb);
            prevTx = px;
            prevTy = ty;
            prevBx = px;
            prevBy = by;
        }

        // Pupil dot (filled when open, smaller muted center + diagonal slash when closed)
        appendFillCircle(buf, mat, cx, cy, Math.max(0.95f, halfWidth * (open ? 0.34f : 0.24f)), argb);
        if (!open) {
            appendLine(buf, mat,
                    cx - halfWidth * 0.82f, cy + halfH * 1.05f,
                    cx + halfWidth * 0.82f, cy - halfH * 1.05f,
                    t * 1.15f, argb);
        }
        endColorMesh(buf);
    }

    // ==================== FROSTED ACRYLIC GLASS & BENTO PRIMITIVES ====================

    /**
     * Smooth anti-aliased gradient fill inside a rounded rectangle (horizontal or vertical).
     */
    public static void fillGradientRoundedRect(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int startArgb,
            int endArgb,
            boolean horizontal
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        if (((startArgb >>> 24) & 0xFF) == 0 && ((endArgb >>> 24) & 0xFF) == 0) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendGradientRoundedFill(buf, mat, x, y, w, h, radius, radius, radius, radius, startArgb, endArgb, horizontal);
        endColorMesh(buf);
    }

    /**
     * Style-3 translucent frosted acrylic glass shell with ambient elevation shadow, vertical
     * frosted mist gradient, delicate top-edge glass reflection, and luminous hairline rim.
     */
    public static void drawFrostedGlassPanel(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int topFillArgb,
            int bottomFillArgb,
            int rimArgb,
            int shadowRgb,
            int shadowAlpha,
            int topSheenArgb
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendSoftShadow(buf, mat, x, y, w, h, radius, 10.5f, 3.2f, shadowRgb, shadowAlpha);
        appendGradientRoundedFill(buf, mat, x, y, w, h, radius, radius, radius, radius, topFillArgb, bottomFillArgb, false);
        // Subtle specular frosted sheen along top strip
        if (((topSheenArgb >>> 24) & 0xFF) > 0 && h > 16.0f) {
            float sheenH = Math.min(h * 0.34f, 34.0f);
            appendGradientRoundedFill(buf, mat, x + 0.8f, y + 0.8f, w - 1.6f, sheenH,
                    Math.max(0.0f, radius - 0.8f), Math.max(0.0f, radius - 0.8f), 0.0f, 0.0f,
                    topSheenArgb, topSheenArgb & 0x00FFFFFF, false);
        }
        appendRoundedStroke(buf, mat, x, y, w, h, radius, radius, radius, radius, Math.max(0.65f, pixelUnit() * 1.15f), rimArgb);
        endColorMesh(buf);
    }

    /**
     * Theme-aware Bento floating card emitted in a single batched draw call.
     */
    public static void drawBentoCard(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int fillArgb,
            int borderArgb
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendSoftShadow(buf, mat, x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, radius, 3.0f, 1.1f,
                EtherloomTheme.shadowRgb(), EtherloomTheme.cardShadowAlpha());
        appendRoundedFill(buf, mat, x, y, w, h, radius, radius, radius, radius, fillArgb);
        appendRoundedStroke(buf, mat, x, y, w, h, radius, radius, radius, radius, Math.max(0.6f, pixelUnit()), borderArgb);
        endColorMesh(buf);
    }

    /**
     * Signature Style-4 radial circular arc gauge sweeping clockwise from 12 o'clock with
     * smooth dual-tone RGB gradient, anti-aliased edges, and rounded endcaps.
     */
    public static void drawRadialArcGauge(
            GuiGraphics graphics,
            float cx, float cy,
            float radius,
            float thickness,
            float progress,
            int trackArgb,
            int startRgb,
            int endRgb
    ) {
        if (radius <= 0.5f || thickness <= 0.5f) {
            return;
        }
        float clamped = Mth.clamp(progress, 0.0f, 1.0f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        // Background full ring track
        appendStrokeCircle(buf, mat, cx, cy, radius, thickness, trackArgb);

        // Active gradient arc sweep starting at -90 deg (12 o'clock)
        if (clamped > 0.004f) {
            int segs = Math.max(8, Math.round(48.0f * clamped));
            float px = pixelUnit();
            float halfT = Math.max(thickness, px * 0.9f) * 0.5f;
            float feather = px * 0.7f;
            float r0 = Math.max(0.0f, radius - halfT - feather);
            float r1 = Math.max(0.0f, radius - halfT);
            float r2 = radius + halfT;
            float r3 = radius + halfT + feather;

            double startAng = -Math.PI * 0.5;
            double sweep = Math.PI * 2.0 * clamped;

            int sr = (startRgb >>> 16) & 0xFF, sg = (startRgb >>> 8) & 0xFF, sb = startRgb & 0xFF;
            int er = (endRgb >>> 16) & 0xFF, eg = (endRgb >>> 8) & 0xFF, eb = endRgb & 0xFF;

            for (int i = 0; i < segs; i++) {
                float t0 = i / (float) segs;
                float t1 = (i + 1) / (float) segs;
                double a0 = startAng + sweep * t0;
                double a1 = startAng + sweep * t1;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                int cr0 = Math.round(Mth.lerp(t0, sr, er));
                int cg0 = Math.round(Mth.lerp(t0, sg, eg));
                int cb0 = Math.round(Mth.lerp(t0, sb, eb));
                int cr1 = Math.round(Mth.lerp(t1, sr, er));
                int cg1 = Math.round(Mth.lerp(t1, sg, eg));
                int cb1 = Math.round(Mth.lerp(t1, sb, eb));

                emitQuad(buf, mat,
                        cx + c0 * r0, cy + s0 * r0, cr0, cg0, cb0, 0,
                        cx + c1 * r0, cy + s1 * r0, cr1, cg1, cb1, 0,
                        cx + c1 * r1, cy + s1 * r1, cr1, cg1, cb1, 255,
                        cx + c0 * r1, cy + s0 * r1, cr0, cg0, cb0, 255);
                emitQuad(buf, mat,
                        cx + c0 * r1, cy + s0 * r1, cr0, cg0, cb0, 255,
                        cx + c1 * r1, cy + s1 * r1, cr1, cg1, cb1, 255,
                        cx + c1 * r2, cy + s1 * r2, cr1, cg1, cb1, 255,
                        cx + c0 * r2, cy + s0 * r2, cr0, cg0, cb0, 255);
                emitQuad(buf, mat,
                        cx + c0 * r2, cy + s0 * r2, cr0, cg0, cb0, 255,
                        cx + c1 * r2, cy + s1 * r2, cr1, cg1, cb1, 255,
                        cx + c1 * r3, cy + s1 * r3, cr1, cg1, cb1, 0,
                        cx + c0 * r3, cy + s0 * r3, cr0, cg0, cb0, 0);
            }

            // Rounded endcaps when arc is partial
            if (clamped < 0.992f) {
                float sx = cx + (float) Math.cos(startAng) * radius;
                float sy = cy + (float) Math.sin(startAng) * radius;
                float ex = cx + (float) Math.cos(startAng + sweep) * radius;
                float ey = cy + (float) Math.sin(startAng + sweep) * radius;
                appendFillCircle(buf, mat, sx, sy, halfT, 0xFF000000 | (startRgb & 0xFFFFFF));
                appendFillCircle(buf, mat, ex, ey, halfT, 0xFF000000 | (endRgb & 0xFFFFFF));
            }
        }

        endColorMesh(buf);
    }

    /**
     * Crisp vector Sun icon for Day theme mode.
     */
    public static void drawSunIcon(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float rayT = Math.max(0.75f, pixelUnit() * 1.35f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendFillCircle(buf, mat, cx, cy, radius * 0.56f, argb);
        float inner = radius * 0.85f;
        float outer = radius * 1.28f;
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * 0.25) * i;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            appendLine(buf, mat, cx + cos * inner, cy + sin * inner, cx + cos * outer, cy + sin * outer, rayT, argb);
        }
        endColorMesh(buf);
    }

    /**
     * Crisp vector Crescent Moon icon for Night theme mode.
     */
    public static void drawMoonIcon(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float t = Math.max(0.95f, radius * 0.36f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int segs = 16;
        double start = Math.PI * 0.28;
        double end = Math.PI * 1.72;
        float prevX = 0.0f, prevY = 0.0f;
        for (int i = 0; i <= segs; i++) {
            double ang = start + (end - start) * (i / (double) segs);
            float px = cx + (float) Math.cos(ang) * radius * 0.92f;
            float py = cy + (float) Math.sin(ang) * radius * 0.92f;
            if (i > 0) {
                float taper = (float) Math.sin(Math.PI * (i / (double) segs));
                appendLine(buf, mat, prevX, prevY, px, py, Math.max(0.65f, t * (0.45f + 0.55f * taper)), argb);
            }
            prevX = px;
            prevY = py;
        }
        // Tiny companion star dot
        appendFillCircle(buf, mat, cx + radius * 0.45f, cy - radius * 0.45f, Math.max(0.75f, radius * 0.18f), argb);
        endColorMesh(buf);
    }

    /**
     * Crisp vector Auto Day/Night contrast ring icon (left half filled, right half outlined).
     */
    public static void drawAutoThemeIcon(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        if (((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        float stroke = Math.max(0.8f, pixelUnit() * 1.45f);
        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        appendStrokeCircle(buf, mat, cx, cy, radius, stroke, argb);

        // Filled left semicircle
        int r = (argb >>> 16) & 0xFF, g = (argb >>> 8) & 0xFF, b = argb & 0xFF, a = (argb >>> 24) & 0xFF;
        float innerR = Math.max(0.5f, radius - stroke * 0.3f);
        int halfSegs = 12;
        for (int i = 0; i < halfSegs; i++) {
            double a0 = Math.PI * 0.5 + Math.PI * (i / (double) halfSegs);
            double a1 = Math.PI * 0.5 + Math.PI * ((i + 1) / (double) halfSegs);
            buf.addVertex(mat, cx, cy, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, cx + (float) Math.cos(a0) * innerR, cy + (float) Math.sin(a0) * innerR, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, cx + (float) Math.cos(a1) * innerR, cy + (float) Math.sin(a1) * innerR, 0.0f).setColor(r, g, b, a);
        }
        endColorMesh(buf);
    }

    /**
     * Decays tooltip animation smoothly when no element is hovered.
     */
    public static void decayTooltipAnim(float dt) {
        if (tooltipVisAnim > 0.0f) {
            tooltipVisAnim = Math.max(0.0f, tooltipVisAnim - Mth.clamp(dt, 0.001f, 0.08f) * 14.0f);
            if (tooltipVisAnim <= 0.01f) {
                tooltipVisAnim = 0.0f;
                tooltipPositioned = false;
            }
        }
    }

    /**
     * Shared theme-aware smooth frosted floating tooltip with pop-in scale and position glide.
     */
    public static void drawSmoothTooltip(
            GuiGraphics graphics,
            List<Component> rawLines,
            int mouseX,
            int mouseY,
            int screenW,
            int screenH
    ) {
        drawSmoothTooltip(graphics, rawLines, mouseX, mouseY, screenW, screenH, 0.016f);
    }

    public static void drawSmoothTooltip(
            GuiGraphics graphics,
            List<Component> rawLines,
            int mouseX,
            int mouseY,
            int screenW,
            int screenH,
            float dt
    ) {
        long now = System.currentTimeMillis();
        if (now - tooltipLastFrameMs > 180L) {
            tooltipVisAnim = 0.0f;
            tooltipPositioned = false;
        }
        tooltipLastFrameMs = now;
        tooltipVisAnim = Math.min(1.0f, tooltipVisAnim + Mth.clamp(dt, 0.001f, 0.08f) * 11.5f);
        float eased = UiMotion.easeOutCubic(tooltipVisAnim);

        float fontSize = 7.3f;
        List<String> wrapped = new ArrayList<>();
        List<Boolean> primaryFlags = new ArrayList<>();
        float maxW = 0.0f;
        for (int i = 0; i < rawLines.size(); i++) {
            boolean isFirst = (i == 0);
            List<String> sub = SmoothTextRenderer.wrapLines(rawLines.get(i).getString(), 190.0f, fontSize, isFirst);
            for (String s : sub) {
                wrapped.add(s);
                primaryFlags.add(isFirst);
                maxW = Math.max(maxW, SmoothTextRenderer.measureWidth(s, fontSize, isFirst));
            }
        }
        if (wrapped.isEmpty()) {
            return;
        }
        float lh = SmoothTextRenderer.lineHeight(fontSize);
        float padX = 9.0f;
        float padY = 6.5f;
        float tipW = maxW + padX * 2.0f;
        float tipH = wrapped.size() * lh + padY * 2.0f - 1.5f;

        float targetX = mouseX + 10.0f;
        float targetY = mouseY - tipH * 0.5f;
        if (targetX + tipW > screenW - 6.0f) {
            targetX = mouseX - tipW - 10.0f;
        }
        targetX = Mth.clamp(targetX, 6.0f, Math.max(6.0f, screenW - tipW - 6.0f));
        targetY = Mth.clamp(targetY, 6.0f, Math.max(6.0f, screenH - tipH - 6.0f));

        if (!tooltipPositioned) {
            tooltipCurX = targetX;
            tooltipCurY = targetY;
            tooltipPositioned = true;
        } else {
            tooltipCurX = UiMotion.expLerp(tooltipCurX, targetX, 24.0f, dt);
            tooltipCurY = UiMotion.expLerp(tooltipCurY, targetY, 24.0f, dt);
        }

        float tx = tooltipCurX;
        float ty = tooltipCurY + (1.0f - eased) * 3.5f;
        float popScale = Mth.lerp(eased, 0.94f, 1.0f);
        float pivotX = tx + tipW * 0.5f;
        float pivotY = ty + tipH * 0.5f;

        int fillCol = scaleAlpha(EtherloomTheme.tooltipFill(), eased);
        int borderCol = scaleAlpha(EtherloomTheme.tooltipBorder(), eased);
        int colPrimary = scaleAlpha(EtherloomTheme.textPrimary(), eased);
        int colSecondary = scaleAlpha(EtherloomTheme.textSecondary(), eased);
        int shadowAlpha = Math.round((EtherloomTheme.windowShadowAlpha() * 0.5f) * eased);

        graphics.pose().pushPose();
        graphics.pose().translate(pivotX, pivotY, 400.0f);
        graphics.pose().scale(popScale, popScale, 1.0f);
        graphics.pose().translate(-pivotX, -pivotY, 0.0f);
        RenderSystem.disableDepthTest();
        drawSoftShadow(graphics, tx, ty, tipW, tipH, 7.5f, 4.8f, 1.8f,
                EtherloomTheme.shadowRgb(), shadowAlpha);
        drawRoundedCard(graphics, tx, ty, tipW, tipH, 7.5f, fillCol, borderCol);

        float ly = ty + padY;
        for (int i = 0; i < wrapped.size(); i++) {
            boolean primary = primaryFlags.get(i);
            SmoothTextRenderer.drawString(graphics, wrapped.get(i), tx + padX, ly, fontSize,
                    primary && wrapped.size() > 1, primary ? colPrimary : colSecondary);
            ly += lh;
        }
        RenderSystem.enableDepthTest();
        graphics.pose().popPose();
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Mth.clamp(factor, 0.0f, 1.0f));
        return (Mth.clamp(a, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    // ==================== BATCHABLE GEOMETRY APPENDERS ====================

    private static void appendGradientRoundedFill(
            BufferBuilder buf, Matrix4f mat,
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            int startArgb, int endArgb,
            boolean horizontal
    ) {
        if (w <= 0.0f || h <= 0.0f) {
            return;
        }
        float maxR = Math.min(w, h) * 0.5f;
        rTL = Math.min(Math.max(0.0f, rTL), maxR);
        rTR = Math.min(Math.max(0.0f, rTR), maxR);
        rBR = Math.min(Math.max(0.0f, rBR), maxR);
        rBL = Math.min(Math.max(0.0f, rBL), maxR);

        int n = fillRoundedPerimeter(x, y, w, h, rTL, rTR, rBR, rBL);
        float px = pixelUnit();
        float aaIn = px * 0.45f;
        float aaOut = px * 0.65f;

        int sa = (startArgb >>> 24) & 0xFF, sr = (startArgb >>> 16) & 0xFF, sg = (startArgb >>> 8) & 0xFF, sb = startArgb & 0xFF;
        int ea = (endArgb >>> 24) & 0xFF, er = (endArgb >>> 16) & 0xFF, eg = (endArgb >>> 8) & 0xFF, eb = endArgb & 0xFF;

        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        int ca = Math.round((sa + ea) * 0.5f);
        int cr = Math.round((sr + er) * 0.5f);
        int cg = Math.round((sg + eg) * 0.5f);
        int cb = Math.round((sb + eb) * 0.5f);

        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ix0 = SCRATCH_PX[i] - SCRATCH_NX[i] * aaIn;
            float iy0 = SCRATCH_PY[i] - SCRATCH_NY[i] * aaIn;
            float ix1 = SCRATCH_PX[j] - SCRATCH_NX[j] * aaIn;
            float iy1 = SCRATCH_PY[j] - SCRATCH_NY[j] * aaIn;

            float t0 = Mth.clamp(horizontal ? ((ix0 - x) / w) : ((iy0 - y) / h), 0.0f, 1.0f);
            float t1 = Mth.clamp(horizontal ? ((ix1 - x) / w) : ((iy1 - y) / h), 0.0f, 1.0f);

            int r0 = Math.round(Mth.lerp(t0, sr, er)), g0 = Math.round(Mth.lerp(t0, sg, eg)),
                    b0 = Math.round(Mth.lerp(t0, sb, eb)), a0 = Math.round(Mth.lerp(t0, sa, ea));
            int r1 = Math.round(Mth.lerp(t1, sr, er)), g1 = Math.round(Mth.lerp(t1, sg, eg)),
                    b1 = Math.round(Mth.lerp(t1, sb, eb)), a1 = Math.round(Mth.lerp(t1, sa, ea));

            buf.addVertex(mat, cx, cy, 0.0f).setColor(cr, cg, cb, ca);
            buf.addVertex(mat, ix0, iy0, 0.0f).setColor(r0, g0, b0, a0);
            buf.addVertex(mat, ix1, iy1, 0.0f).setColor(r1, g1, b1, a1);

            float ox0 = SCRATCH_PX[i] + SCRATCH_NX[i] * aaOut;
            float oy0 = SCRATCH_PY[i] + SCRATCH_NY[i] * aaOut;
            float ox1 = SCRATCH_PX[j] + SCRATCH_NX[j] * aaOut;
            float oy1 = SCRATCH_PY[j] + SCRATCH_NY[j] * aaOut;

            emitQuad(buf, mat,
                    ix0, iy0, r0, g0, b0, a0,
                    ix1, iy1, r1, g1, b1, a1,
                    ox1, oy1, r1, g1, b1, 0,
                    ox0, oy0, r0, g0, b0, 0);
        }
    }

    private static void appendRoundedFill(
            BufferBuilder buf, Matrix4f mat,
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0.0f || h <= 0.0f) {
            return;
        }
        float maxR = Math.min(w, h) * 0.5f;
        rTL = Math.min(Math.max(0.0f, rTL), maxR);
        rTR = Math.min(Math.max(0.0f, rTR), maxR);
        rBR = Math.min(Math.max(0.0f, rBR), maxR);
        rBL = Math.min(Math.max(0.0f, rBL), maxR);

        int n = fillRoundedPerimeter(x, y, w, h, rTL, rTR, rBR, rBL);
        float px = pixelUnit();
        float aaIn = px * 0.45f;
        float aaOut = px * 0.65f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;

        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ix0 = SCRATCH_PX[i] - SCRATCH_NX[i] * aaIn;
            float iy0 = SCRATCH_PY[i] - SCRATCH_NY[i] * aaIn;
            float ix1 = SCRATCH_PX[j] - SCRATCH_NX[j] * aaIn;
            float iy1 = SCRATCH_PY[j] - SCRATCH_NY[j] * aaIn;

            buf.addVertex(mat, cx, cy, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix0, iy0, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix1, iy1, 0.0f).setColor(r, g, b, a);

            float ox0 = SCRATCH_PX[i] + SCRATCH_NX[i] * aaOut;
            float oy0 = SCRATCH_PY[i] + SCRATCH_NY[i] * aaOut;
            float ox1 = SCRATCH_PX[j] + SCRATCH_NX[j] * aaOut;
            float oy1 = SCRATCH_PY[j] + SCRATCH_NY[j] * aaOut;

            emitQuad(buf, mat,
                    ix0, iy0, r, g, b, a,
                    ix1, iy1, r, g, b, a,
                    ox1, oy1, r, g, b, 0,
                    ox0, oy0, r, g, b, 0);
        }
    }

    private static void appendRoundedStroke(
            BufferBuilder buf, Matrix4f mat,
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            float thickness,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0.0f || h <= 0.0f || thickness <= 0.0f) {
            return;
        }
        float maxR = Math.min(w, h) * 0.5f;
        rTL = Math.min(Math.max(0.0f, rTL), maxR);
        rTR = Math.min(Math.max(0.0f, rTR), maxR);
        rBR = Math.min(Math.max(0.0f, rBR), maxR);
        rBL = Math.min(Math.max(0.0f, rBL), maxR);

        int n = fillRoundedPerimeter(x, y, w, h, rTL, rTR, rBR, rBL);
        float px = pixelUnit();
        float halfT = Math.max(thickness, px * 0.85f) * 0.5f;
        float feather = px * 0.75f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float nx0 = SCRATCH_NX[i], ny0 = SCRATCH_NY[i];
            float nx1 = SCRATCH_NX[j], ny1 = SCRATCH_NY[j];
            float x0 = SCRATCH_PX[i], y0 = SCRATCH_PY[i];
            float x1 = SCRATCH_PX[j], y1 = SCRATCH_PY[j];

            float fi0x = x0 - nx0 * (halfT + feather), fi0y = y0 - ny0 * (halfT + feather);
            float fi1x = x1 - nx1 * (halfT + feather), fi1y = y1 - ny1 * (halfT + feather);
            float ci0x = x0 - nx0 * halfT, ci0y = y0 - ny0 * halfT;
            float ci1x = x1 - nx1 * halfT, ci1y = y1 - ny1 * halfT;
            float co0x = x0 + nx0 * halfT, co0y = y0 + ny0 * halfT;
            float co1x = x1 + nx1 * halfT, co1y = y1 + ny1 * halfT;
            float fo0x = x0 + nx0 * (halfT + feather), fo0y = y0 + ny0 * (halfT + feather);
            float fo1x = x1 + nx1 * (halfT + feather), fo1y = y1 + ny1 * (halfT + feather);

            emitQuad(buf, mat, fi0x, fi0y, r, g, b, 0, fi1x, fi1y, r, g, b, 0, ci1x, ci1y, r, g, b, a, ci0x, ci0y, r, g, b, a);
            emitQuad(buf, mat, ci0x, ci0y, r, g, b, a, ci1x, ci1y, r, g, b, a, co1x, co1y, r, g, b, a, co0x, co0y, r, g, b, a);
            emitQuad(buf, mat, co0x, co0y, r, g, b, a, co1x, co1y, r, g, b, a, fo1x, fo1y, r, g, b, 0, fo0x, fo0y, r, g, b, 0);
        }
    }

    private static void appendSoftShadow(
            BufferBuilder buf, Matrix4f mat,
            float x, float y, float w, float h,
            float radius,
            float spread,
            float offsetY,
            int shadowRgb,
            int maxAlpha
    ) {
        if (maxAlpha <= 0 || spread <= 0.0f || w <= 0.0f || h <= 0.0f) {
            return;
        }
        float maxR = Math.min(w, h) * 0.5f;
        float r = Math.min(Math.max(0.0f, radius), maxR);
        int n = fillRoundedPerimeter(x, y + offsetY, w, h, r, r, r, r);

        int sr = (shadowRgb >>> 16) & 0xFF;
        int sg = (shadowRgb >>> 8) & 0xFF;
        int sb = shadowRgb & 0xFF;

        float midSpread = spread * 0.42f;
        int midAlpha = Math.round(maxAlpha * 0.36f);

        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = SCRATCH_PX[i], y0 = SCRATCH_PY[i];
            float x1 = SCRATCH_PX[j], y1 = SCRATCH_PY[j];
            float nx0 = SCRATCH_NX[i], ny0 = SCRATCH_NY[i];
            float nx1 = SCRATCH_NX[j], ny1 = SCRATCH_NY[j];

            float m0x = x0 + nx0 * midSpread, m0y = y0 + ny0 * midSpread;
            float m1x = x1 + nx1 * midSpread, m1y = y1 + ny1 * midSpread;
            float o0x = x0 + nx0 * spread, o0y = y0 + ny0 * spread;
            float o1x = x1 + nx1 * spread, o1y = y1 + ny1 * spread;

            emitQuad(buf, mat,
                    x0, y0, sr, sg, sb, maxAlpha,
                    x1, y1, sr, sg, sb, maxAlpha,
                    m1x, m1y, sr, sg, sb, midAlpha,
                    m0x, m0y, sr, sg, sb, midAlpha);
            emitQuad(buf, mat,
                    m0x, m0y, sr, sg, sb, midAlpha,
                    m1x, m1y, sr, sg, sb, midAlpha,
                    o1x, o1y, sr, sg, sb, 0,
                    o0x, o0y, sr, sg, sb, 0);
        }
    }

    private static void appendFillCircle(BufferBuilder buf, Matrix4f mat, float cx, float cy, float radius, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || radius <= 0.0f) {
            return;
        }
        float px = pixelUnit();
        float rIn = Math.max(0.0f, radius - px * 0.45f);
        float rOut = radius + px * 0.65f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            float c0 = CIRCLE_COS[i], s0 = CIRCLE_SIN[i];
            float c1 = CIRCLE_COS[i + 1], s1 = CIRCLE_SIN[i + 1];

            float ix0 = cx + c0 * rIn, iy0 = cy + s0 * rIn;
            float ix1 = cx + c1 * rIn, iy1 = cy + s1 * rIn;
            float ox0 = cx + c0 * rOut, oy0 = cy + s0 * rOut;
            float ox1 = cx + c1 * rOut, oy1 = cy + s1 * rOut;

            buf.addVertex(mat, cx, cy, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix0, iy0, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix1, iy1, 0.0f).setColor(r, g, b, a);

            emitQuad(buf, mat,
                    ix0, iy0, r, g, b, a,
                    ix1, iy1, r, g, b, a,
                    ox1, oy1, r, g, b, 0,
                    ox0, oy0, r, g, b, 0);
        }
    }

    private static void appendStrokeCircle(BufferBuilder buf, Matrix4f mat, float cx, float cy, float radius, float thickness, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || radius <= 0.0f || thickness <= 0.0f) {
            return;
        }
        float px = pixelUnit();
        float halfT = Math.max(thickness, px * 0.8f) * 0.5f;
        float feather = px * 0.7f;

        float r0 = Math.max(0.0f, radius - halfT - feather);
        float r1 = Math.max(0.0f, radius - halfT);
        float r2 = radius + halfT;
        float r3 = radius + halfT + feather;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            float c0 = CIRCLE_COS[i], s0 = CIRCLE_SIN[i];
            float c1 = CIRCLE_COS[i + 1], s1 = CIRCLE_SIN[i + 1];

            emitQuad(buf, mat,
                    cx + c0 * r0, cy + s0 * r0, r, g, b, 0,
                    cx + c1 * r0, cy + s1 * r0, r, g, b, 0,
                    cx + c1 * r1, cy + s1 * r1, r, g, b, a,
                    cx + c0 * r1, cy + s0 * r1, r, g, b, a);
            emitQuad(buf, mat,
                    cx + c0 * r1, cy + s0 * r1, r, g, b, a,
                    cx + c1 * r1, cy + s1 * r1, r, g, b, a,
                    cx + c1 * r2, cy + s1 * r2, r, g, b, a,
                    cx + c0 * r2, cy + s0 * r2, r, g, b, a);
            emitQuad(buf, mat,
                    cx + c0 * r2, cy + s0 * r2, r, g, b, a,
                    cx + c1 * r2, cy + s1 * r2, r, g, b, a,
                    cx + c1 * r3, cy + s1 * r3, r, g, b, 0,
                    cx + c0 * r3, cy + s0 * r3, r, g, b, 0);
        }
    }

    private static void appendLine(BufferBuilder buf, Matrix4f mat, float x1, float y1, float x2, float y2, float thickness, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1.0e-4f) {
            return;
        }
        float nx = -dy / len;
        float ny = dx / len;
        float px = pixelUnit();
        float halfT = Math.max(thickness, px * 0.8f) * 0.5f;
        float feather = px * 0.7f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        emitQuad(buf, mat,
                x1 - nx * (halfT + feather), y1 - ny * (halfT + feather), r, g, b, 0,
                x2 - nx * (halfT + feather), y2 - ny * (halfT + feather), r, g, b, 0,
                x2 - nx * halfT, y2 - ny * halfT, r, g, b, a,
                x1 - nx * halfT, y1 - ny * halfT, r, g, b, a);
        emitQuad(buf, mat,
                x1 - nx * halfT, y1 - ny * halfT, r, g, b, a,
                x2 - nx * halfT, y2 - ny * halfT, r, g, b, a,
                x2 + nx * halfT, y2 + ny * halfT, r, g, b, a,
                x1 + nx * halfT, y1 + ny * halfT, r, g, b, a);
        emitQuad(buf, mat,
                x1 + nx * halfT, y1 + ny * halfT, r, g, b, a,
                x2 + nx * halfT, y2 + ny * halfT, r, g, b, a,
                x2 + nx * (halfT + feather), y2 + ny * (halfT + feather), r, g, b, 0,
                x1 + nx * (halfT + feather), y1 + ny * (halfT + feather), r, g, b, 0);
    }

    // ==================== INTERNAL MESH HELPERS ====================

    private static void beginColorMesh(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
        );
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }

    private static void endColorMesh(BufferBuilder buf) {
        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    private static void emitQuad(
            BufferBuilder buf, Matrix4f mat,
            float x0, float y0, int r0, int g0, int b0, int a0,
            float x1, float y1, int r1, int g1, int b1, int a1,
            float x2, float y2, int r2, int g2, int b2, int a2,
            float x3, float y3, int r3, int g3, int b3, int a3
    ) {
        buf.addVertex(mat, x0, y0, 0.0f).setColor(r0, g0, b0, a0);
        buf.addVertex(mat, x1, y1, 0.0f).setColor(r1, g1, b1, a1);
        buf.addVertex(mat, x2, y2, 0.0f).setColor(r2, g2, b2, a2);

        buf.addVertex(mat, x0, y0, 0.0f).setColor(r0, g0, b0, a0);
        buf.addVertex(mat, x2, y2, 0.0f).setColor(r2, g2, b2, a2);
        buf.addVertex(mat, x3, y3, 0.0f).setColor(r3, g3, b3, a3);
    }

    private static int fillRoundedPerimeter(
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL
    ) {
        int idx = 0;
        idx = appendCorner(idx, x + w - rTR, y + rTR, rTR, 0, 0.7071f, -0.7071f);
        idx = appendCorner(idx, x + w - rBR, y + h - rBR, rBR, 1, 0.7071f, 0.7071f);
        idx = appendCorner(idx, x + rBL, y + h - rBL, rBL, 2, -0.7071f, 0.7071f);
        idx = appendCorner(idx, x + rTL, y + rTL, rTL, 3, -0.7071f, -0.7071f);
        return idx;
    }

    private static int appendCorner(
            int idx,
            float cx, float cy, float r,
            int cornerIdx,
            float sharpNx, float sharpNy
    ) {
        if (r <= 0.01f) {
            SCRATCH_PX[idx] = cx;
            SCRATCH_PY[idx] = cy;
            SCRATCH_NX[idx] = sharpNx;
            SCRATCH_NY[idx] = sharpNy;
            return idx + 1;
        }
        float[] cos = CORNER_COS[cornerIdx];
        float[] sin = CORNER_SIN[cornerIdx];
        for (int s = 0; s <= CORNER_SEGMENTS; s++) {
            float c = cos[s];
            float sn = sin[s];
            SCRATCH_PX[idx] = cx + c * r;
            SCRATCH_PY[idx] = cy + sn * r;
            SCRATCH_NX[idx] = c;
            SCRATCH_NY[idx] = sn;
            idx++;
        }
        return idx;
    }
}
