package com.etherloom.core.client.ui;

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
import org.joml.Matrix4f;

/**
 * Resolution-independent smooth vector 2D renderer built directly on Blaze3D floating-point
 * triangle meshes with 1-physical-pixel sub-pixel anti-aliasing.
 * <p>
 * Completely eliminates Minecraft's chunky integer GUI-pixel stair-stepping on rounded panels,
 * hairline borders, drop shadows, circular knobs, toggle switches, sliders, and vector icons.
 */
public final class SmoothVectorGui {

    private static final int CORNER_SEGMENTS = 12;
    private static final int CIRCLE_SEGMENTS = 32;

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
        float maxR = Math.min(w, h) * 0.5f;
        rTL = Math.min(Math.max(0.0f, rTL), maxR);
        rTR = Math.min(Math.max(0.0f, rTR), maxR);
        rBR = Math.min(Math.max(0.0f, rBR), maxR);
        rBL = Math.min(Math.max(0.0f, rBL), maxR);

        Perimeter perimeter = buildRoundedPerimeter(x, y, w, h, rTL, rTR, rBR, rBL);
        float px = pixelUnit();
        float aaIn = px * 0.45f;
        float aaOut = px * 0.65f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        int n = perimeter.count;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ix0 = perimeter.px[i] - perimeter.nx[i] * aaIn;
            float iy0 = perimeter.py[i] - perimeter.ny[i] * aaIn;
            float ix1 = perimeter.px[j] - perimeter.nx[j] * aaIn;
            float iy1 = perimeter.py[j] - perimeter.ny[j] * aaIn;

            // Inner solid triangle fan slice
            buf.addVertex(mat, cx, cy, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix0, iy0, 0.0f).setColor(r, g, b, a);
            buf.addVertex(mat, ix1, iy1, 0.0f).setColor(r, g, b, a);

            // Outer 1-physical-pixel smooth anti-aliasing feather strip
            float ox0 = perimeter.px[i] + perimeter.nx[i] * aaOut;
            float oy0 = perimeter.py[i] + perimeter.ny[i] * aaOut;
            float ox1 = perimeter.px[j] + perimeter.nx[j] * aaOut;
            float oy1 = perimeter.py[j] + perimeter.ny[j] * aaOut;

            emitQuad(buf, mat,
                    ix0, iy0, r, g, b, a,
                    ix1, iy1, r, g, b, a,
                    ox1, oy1, r, g, b, 0,
                    ox0, oy0, r, g, b, 0);
        }

        endColorMesh(buf);
    }

    /**
     * Renders an ultra-delicate hairline anti-aliased stroke around a rounded rectangle.
     */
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
        float maxR = Math.min(w, h) * 0.5f;
        rTL = Math.min(Math.max(0.0f, rTL), maxR);
        rTR = Math.min(Math.max(0.0f, rTR), maxR);
        rBR = Math.min(Math.max(0.0f, rBR), maxR);
        rBL = Math.min(Math.max(0.0f, rBL), maxR);

        Perimeter perimeter = buildRoundedPerimeter(x, y, w, h, rTL, rTR, rBR, rBL);
        float px = pixelUnit();
        float halfT = Math.max(thickness, px * 0.85f) * 0.5f;
        float feather = px * 0.75f;

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        int n = perimeter.count;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float nx0 = perimeter.nx[i], ny0 = perimeter.ny[i];
            float nx1 = perimeter.nx[j], ny1 = perimeter.ny[j];
            float x0 = perimeter.px[i], y0 = perimeter.py[i];
            float x1 = perimeter.px[j], y1 = perimeter.py[j];

            // Inner AA fade -> inner core -> outer core -> outer AA fade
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

        endColorMesh(buf);
    }

    /**
     * Smooth diffused multi-stop drop shadow around a rounded rectangle.
     */
    public static void drawSoftShadow(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            float spread,
            float offsetY,
            int shadowRgb,
            int maxAlpha
    ) {
        if (maxAlpha <= 0 || spread <= 0.0f) {
            return;
        }
        float maxR = Math.min(w, h) * 0.5f;
        float r = Math.min(Math.max(0.0f, radius), maxR);
        Perimeter perimeter = buildRoundedPerimeter(x, y + offsetY, w, h, r, r, r, r);

        int sr = (shadowRgb >>> 16) & 0xFF;
        int sg = (shadowRgb >>> 8) & 0xFF;
        int sb = shadowRgb & 0xFF;

        float midSpread = spread * 0.42f;
        int midAlpha = Math.round(maxAlpha * 0.36f);

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        int n = perimeter.count;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = perimeter.px[i], y0 = perimeter.py[i];
            float x1 = perimeter.px[j], y1 = perimeter.py[j];
            float nx0 = perimeter.nx[i], ny0 = perimeter.ny[i];
            float nx1 = perimeter.nx[j], ny1 = perimeter.ny[j];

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

        endColorMesh(buf);
    }

    /**
     * Convenience helper for a crisp rounded card with fill and hairline vector border.
     */
    public static void drawRoundedCard(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int fillArgb,
            int borderArgb
    ) {
        fillRoundedRect(graphics, x, y, w, h, radius, fillArgb);
        drawRoundedStroke(graphics, x, y, w, h, radius, Math.max(0.55f, pixelUnit()), borderArgb);
    }

    /**
     * Floating pure-white card with soft ambient shadow and crisp hairline border (exact reference style).
     */
    public static void drawFloatingCard(
            GuiGraphics graphics,
            float x, float y, float w, float h,
            float radius,
            int fillArgb,
            int borderArgb
    ) {
        drawSoftShadow(graphics, x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, radius, 2.8f, 1.0f, 0x1E293B, 18);
        drawRoundedCard(graphics, x, y, w, h, radius, fillArgb, borderArgb);
    }

    /**
     * Perfectly smooth anti-aliased vector circle (toggle knobs, color dots, info badges, slider thumbs).
     */
    public static void fillCircle(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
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

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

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

        endColorMesh(buf);
    }

    /**
     * Smooth anti-aliased circle ring outline (magnifying glass lens, active color swatch ring).
     */
    public static void strokeCircle(GuiGraphics graphics, float cx, float cy, float radius, float thickness, int argb) {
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

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double ang0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double ang1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            float c0 = (float) Math.cos(ang0), s0 = (float) Math.sin(ang0);
            float c1 = (float) Math.cos(ang1), s1 = (float) Math.sin(ang1);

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

        endColorMesh(buf);
    }

    /**
     * Smooth anti-aliased line segment of arbitrary thickness and angle.
     */
    public static void drawLine(GuiGraphics graphics, float x1, float y1, float x2, float y2, float thickness, int argb) {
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

        beginColorMesh(graphics);
        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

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

        endColorMesh(buf);
    }

    /**
     * Crisp floating-point solid fill (for hairline dividers without integer snapping).
     */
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

    // ==================== CRISP VECTOR ICONS ====================

    public static void drawCloseIcon(GuiGraphics graphics, float cx, float cy, float halfSize, float thickness, int argb) {
        drawLine(graphics, cx - halfSize, cy - halfSize, cx + halfSize, cy + halfSize, thickness, argb);
        drawLine(graphics, cx + halfSize, cy - halfSize, cx - halfSize, cy + halfSize, thickness, argb);
    }

    public static void drawSearchIcon(GuiGraphics graphics, float cx, float cy, float radius, int argb) {
        float t = Math.max(0.75f, pixelUnit() * 1.4f);
        strokeCircle(graphics, cx - 0.6f, cy - 0.6f, radius, t, argb);
        float d = radius * 0.72f;
        drawLine(graphics, cx - 0.6f + d, cy - 0.6f + d, cx + radius + 1.6f, cy + radius + 1.6f, t * 1.1f, argb);
    }

    public static void drawPlusIcon(GuiGraphics graphics, float cx, float cy, float halfSize, int argb) {
        float t = Math.max(0.85f, pixelUnit() * 1.6f);
        drawLine(graphics, cx - halfSize, cy, cx + halfSize, cy, t, argb);
        drawLine(graphics, cx, cy - halfSize, cx, cy + halfSize, t, argb);
    }

    public static void drawMinusIcon(GuiGraphics graphics, float cx, float cy, float halfSize, int argb) {
        float t = Math.max(0.85f, pixelUnit() * 1.6f);
        drawLine(graphics, cx - halfSize, cy, cx + halfSize, cy, t, argb);
    }

    public static void drawInfoIcon(GuiGraphics graphics, float cx, float cy, float radius, int bgArgb, int fgArgb) {
        fillCircle(graphics, cx, cy, radius, bgArgb);
        // Dot of "i"
        fillCircle(graphics, cx, cy - radius * 0.42f, Math.max(0.65f, radius * 0.16f), fgArgb);
        // Stem of "i"
        float stemW = Math.max(0.9f, radius * 0.24f);
        fillRoundedRect(graphics, cx - stemW * 0.5f, cy - radius * 0.12f, stemW, radius * 0.62f, stemW * 0.45f, fgArgb);
    }

    public static void drawCheckIcon(GuiGraphics graphics, float cx, float cy, float size, int argb) {
        float t = Math.max(0.85f, pixelUnit() * 1.7f);
        drawLine(graphics, cx - size * 0.52f, cy + size * 0.05f, cx - size * 0.12f, cy + size * 0.45f, t, argb);
        drawLine(graphics, cx - size * 0.14f, cy + size * 0.44f, cx + size * 0.56f, cy - size * 0.42f, t, argb);
    }

    // ==================== INTERNAL MESH HELPERS ====================

    private static void beginColorMesh(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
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

    private static Perimeter buildRoundedPerimeter(
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL
    ) {
        int maxPts = (CORNER_SEGMENTS + 1) * 4;
        float[] px = new float[maxPts];
        float[] py = new float[maxPts];
        float[] nx = new float[maxPts];
        float[] ny = new float[maxPts];
        int idx = 0;

        // Top-right corner: -PI/2 -> 0
        idx = appendCorner(px, py, nx, ny, idx, x + w - rTR, y + rTR, rTR, -Math.PI * 0.5, 0.0, 0.7071f, -0.7071f);
        // Bottom-right corner: 0 -> PI/2
        idx = appendCorner(px, py, nx, ny, idx, x + w - rBR, y + h - rBR, rBR, 0.0, Math.PI * 0.5, 0.7071f, 0.7071f);
        // Bottom-left corner: PI/2 -> PI
        idx = appendCorner(px, py, nx, ny, idx, x + rBL, y + h - rBL, rBL, Math.PI * 0.5, Math.PI, -0.7071f, 0.7071f);
        // Top-left corner: PI -> 3*PI/2
        idx = appendCorner(px, py, nx, ny, idx, x + rTL, y + rTL, rTL, Math.PI, Math.PI * 1.5, -0.7071f, -0.7071f);

        return new Perimeter(px, py, nx, ny, idx);
    }

    private static int appendCorner(
            float[] px, float[] py, float[] nx, float[] ny,
            int idx,
            float cx, float cy, float r,
            double startAngle, double endAngle,
            float sharpNx, float sharpNy
    ) {
        if (r <= 0.01f) {
            px[idx] = cx;
            py[idx] = cy;
            nx[idx] = sharpNx;
            ny[idx] = sharpNy;
            return idx + 1;
        }
        for (int s = 0; s <= CORNER_SEGMENTS; s++) {
            double ang = startAngle + (endAngle - startAngle) * (s / (double) CORNER_SEGMENTS);
            float c = (float) Math.cos(ang);
            float sn = (float) Math.sin(ang);
            px[idx] = cx + c * r;
            py[idx] = cy + sn * r;
            nx[idx] = c;
            ny[idx] = sn;
            idx++;
        }
        return idx;
    }

    private record Perimeter(float[] px, float[] py, float[] nx, float[] ny, int count) {
    }
}
