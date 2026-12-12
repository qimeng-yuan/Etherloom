package com.etherloom.core.client.ui;

import com.etherloom.core.ModConstants;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * High-DPI anti-aliased TrueType text renderer powered by Java2D + linear-filtered GPU
 * {@link DynamicTexture} caching. Renders silky-smooth non-pixelated CJK &amp; Latin typography
 * at native physical monitor resolution, with automatic fallback to vanilla font if unavailable.
 */
public final class SmoothTextRenderer {

    private static final int MAX_CACHE_ENTRIES = 320;
    private static final int PAD_PX = 2;

    private static boolean initialized = false;
    private static boolean available = false;
    private static String selectedFamily = Font.SANS_SERIF;
    private static BufferedImage scratchImage;
    private static Graphics2D scratchG2;
    private static int cachedDpiBucket = -1;

    private static final Map<FontKey, Font> FONT_CACHE = new HashMap<>();
    private static final LinkedHashMap<RunKey, CachedRun> RUN_CACHE = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<RunKey, CachedRun> eldest) {
            if (size() > MAX_CACHE_ENTRIES) {
                releaseRun(eldest.getValue());
                return true;
            }
            return false;
        }
    };

    private SmoothTextRenderer() {
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            String[] families = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
            Set<String> installed = new HashSet<>(Arrays.asList(families));
            String[] preferred = {
                    "Microsoft YaHei UI",
                    "Microsoft YaHei",
                    "PingFang SC",
                    "Hiragino Sans GB",
                    "Noto Sans CJK SC",
                    "Source Han Sans SC",
                    "Segoe UI",
                    Font.SANS_SERIF
            };
            for (String candidate : preferred) {
                if (installed.contains(candidate) || Font.SANS_SERIF.equals(candidate)) {
                    selectedFamily = candidate;
                    break;
                }
            }
            scratchImage = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
            scratchG2 = scratchImage.createGraphics();
            configureHints(scratchG2);
            available = true;
            ModConstants.LOGGER.info("[Etherloom] SmoothTextRenderer initialized with font family '{}'.", selectedFamily);
        } catch (Throwable throwable) {
            available = false;
            ModConstants.LOGGER.warn("[Etherloom] SmoothTextRenderer unavailable, falling back to vanilla font: {}", throwable.getMessage());
        }
    }

    private static float currentDpiScale() {
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        return Math.max(2.0f, Math.min(4.0f, (float) guiScale));
    }

    private static int currentDpiBucket() {
        int bucket = Math.round(currentDpiScale() * 10.0f);
        if (cachedDpiBucket != -1 && cachedDpiBucket != bucket) {
            clearCache();
        }
        cachedDpiBucket = bucket;
        return bucket;
    }

    public static void clearCache() {
        for (CachedRun run : RUN_CACHE.values()) {
            releaseRun(run);
        }
        RUN_CACHE.clear();
        FONT_CACHE.clear();
    }

    private static void releaseRun(CachedRun run) {
        if (run == null || run.texId == null) {
            return;
        }
        try {
            Minecraft.getInstance().getTextureManager().release(run.texId);
        } catch (Throwable ignored) {
            // Safe cleanup
        }
    }

    private static Font resolveFont(float sizeGui, boolean bold, float dpiScale) {
        int pxTenths = Math.max(60, Math.round(sizeGui * dpiScale * 10.0f));
        FontKey key = new FontKey(pxTenths, bold);
        return FONT_CACHE.computeIfAbsent(key, k -> {
            float px = k.pxTenths / 10.0f;
            Map<TextAttribute, Object> attrs = new HashMap<>();
            attrs.put(TextAttribute.FAMILY, selectedFamily);
            attrs.put(TextAttribute.SIZE, px);
            attrs.put(TextAttribute.WEIGHT, k.bold ? TextAttribute.WEIGHT_SEMIBOLD : TextAttribute.WEIGHT_REGULAR);
            attrs.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
            return new Font(attrs);
        });
    }

    public static float measureWidth(String text, float sizeGui, boolean bold) {
        if (text == null || text.isEmpty()) {
            return 0.0f;
        }
        ensureInitialized();
        if (!available) {
            return Minecraft.getInstance().font.width(text) * (sizeGui / 9.0f);
        }
        float dpi = currentDpiScale();
        Font font = resolveFont(sizeGui, bold, dpi);
        FontMetrics fm = scratchG2.getFontMetrics(font);
        return (float) fm.getStringBounds(text, scratchG2).getWidth() / dpi;
    }

    public static float measureWidth(Component component, float sizeGui, boolean bold) {
        return measureWidth(component.getString(), sizeGui, bold);
    }

    public static float lineHeight(float sizeGui) {
        return sizeGui * 1.32f;
    }

    public static String trimToWidth(String text, float maxWidth, float sizeGui, boolean bold) {
        if (text == null || text.isEmpty() || maxWidth <= 0.0f) {
            return "";
        }
        if (measureWidth(text, sizeGui, bold) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        float ellW = measureWidth(ellipsis, sizeGui, bold);
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (measureWidth(text.substring(0, mid), sizeGui, bold) + ellW <= maxWidth) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo <= 0 ? "" : text.substring(0, lo) + ellipsis;
    }

    /**
     * Wraps mixed Chinese/English text smoothly to fit inside {@code maxWidth} GUI units.
     */
    public static List<String> wrapLines(String text, float maxWidth, float sizeGui, boolean bold) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return lines;
        }
        if (maxWidth <= 8.0f || measureWidth(text, sizeGui, bold) <= maxWidth) {
            lines.add(text);
            return lines;
        }

        StringBuilder current = new StringBuilder();
        int i = 0;
        int len = text.length();
        while (i < len) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                lines.add(current.toString());
                current.setLength(0);
                i++;
                continue;
            }

            // Group ASCII word tokens so English words wrap cleanly on spaces
            String token;
            if (ch < 128 && !Character.isWhitespace(ch)) {
                int start = i;
                while (i < len && text.charAt(i) < 128 && !Character.isWhitespace(text.charAt(i))) {
                    i++;
                }
                token = text.substring(start, i);
            } else {
                token = String.valueOf(ch);
                i++;
            }

            if (current.isEmpty() && " ".equals(token)) {
                continue;
            }

            String candidate = current + token;
            if (measureWidth(candidate, sizeGui, bold) <= maxWidth) {
                current.append(token);
            } else if (!current.isEmpty()) {
                lines.add(current.toString().stripTrailing());
                current.setLength(0);
                if (!" ".equals(token)) {
                    current.append(token);
                }
            } else {
                // Single token exceeds maxWidth: split character by character
                for (int k = 0; k < token.length(); k++) {
                    char c = token.charAt(k);
                    if (!current.isEmpty() && measureWidth(current.toString() + c, sizeGui, bold) > maxWidth) {
                        lines.add(current.toString());
                        current.setLength(0);
                    }
                    current.append(c);
                }
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString().stripTrailing());
        }
        return lines;
    }

    public static void drawString(GuiGraphics graphics, Component text, float x, float y, float sizeGui, boolean bold, int argb) {
        drawString(graphics, text.getString(), x, y, sizeGui, bold, argb);
    }

    public static void drawString(GuiGraphics graphics, String text, float x, float y, float sizeGui, boolean bold, int argb) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 0) {
            return;
        }
        ensureInitialized();
        if (!available) {
            graphics.drawString(Minecraft.getInstance().font, text, Math.round(x), Math.round(y), argb, false);
            return;
        }

        int dpiBucket = currentDpiBucket();
        float dpi = dpiBucket / 10.0f;
        int sizeBucket = Math.round(sizeGui * 10.0f);
        RunKey key = new RunKey(text, sizeBucket, bold, dpiBucket);

        CachedRun run = RUN_CACHE.get(key);
        if (run == null) {
            run = rasterizeRun(text, sizeBucket / 10.0f, bold, dpi);
            if (run == null) {
                graphics.drawString(Minecraft.getInstance().font, text, Math.round(x), Math.round(y), argb, false);
                return;
            }
            RUN_CACHE.put(key, run);
        }

        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        float drawX = x - run.padGui;
        float drawY = y - run.padGui;
        float drawW = run.drawWidthGui;
        float drawH = run.drawHeightGui;

        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, run.texId);

        Matrix4f mat = graphics.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        buf.addVertex(mat, drawX, drawY + drawH, 0.0f).setUv(0.0f, 1.0f).setColor(r, g, b, alpha);
        buf.addVertex(mat, drawX + drawW, drawY + drawH, 0.0f).setUv(1.0f, 1.0f).setColor(r, g, b, alpha);
        buf.addVertex(mat, drawX + drawW, drawY, 0.0f).setUv(1.0f, 0.0f).setColor(r, g, b, alpha);
        buf.addVertex(mat, drawX, drawY, 0.0f).setUv(0.0f, 0.0f).setColor(r, g, b, alpha);

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
    }

    public static void drawCenteredString(GuiGraphics graphics, Component text, float centerX, float y, float sizeGui, boolean bold, int argb) {
        drawCenteredString(graphics, text.getString(), centerX, y, sizeGui, bold, argb);
    }

    public static void drawCenteredString(GuiGraphics graphics, String text, float centerX, float y, float sizeGui, boolean bold, int argb) {
        float w = measureWidth(text, sizeGui, bold);
        drawString(graphics, text, centerX - w * 0.5f, y, sizeGui, bold, argb);
    }

    public static void drawRightAlignedString(GuiGraphics graphics, Component text, float rightX, float y, float sizeGui, boolean bold, int argb) {
        drawRightAlignedString(graphics, text.getString(), rightX, y, sizeGui, bold, argb);
    }

    public static void drawRightAlignedString(GuiGraphics graphics, String text, float rightX, float y, float sizeGui, boolean bold, int argb) {
        float w = measureWidth(text, sizeGui, bold);
        drawString(graphics, text, rightX - w, y, sizeGui, bold, argb);
    }

    private static CachedRun rasterizeRun(String text, float sizeGui, boolean bold, float dpi) {
        try {
            Font font = resolveFont(sizeGui, bold, dpi);
            FontMetrics fm = scratchG2.getFontMetrics(font);
            int textW = Math.max(1, (int) Math.ceil(fm.getStringBounds(text, scratchG2).getWidth()) + 2);
            int ascent = fm.getAscent();
            int descent = fm.getDescent();
            int textH = Math.max(1, ascent + descent + 1);

            int imgW = Math.min(2048, textW + PAD_PX * 2);
            int imgH = Math.min(256, textH + PAD_PX * 2);

            BufferedImage img = new BufferedImage(imgW, imgH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            configureHints(g2);
            g2.setFont(font);
            g2.setColor(Color.WHITE);
            g2.drawString(text, PAD_PX, PAD_PX + ascent);
            g2.dispose();

            NativeImage nativeImage = new NativeImage(imgW, imgH, false);
            int[] pixels = img.getRGB(0, 0, imgW, imgH, null, 0, imgW);
            for (int py = 0; py < imgH; py++) {
                int rowOffset = py * imgW;
                for (int px = 0; px < imgW; px++) {
                    int alpha = (pixels[rowOffset + px] >>> 24) & 0xFF;
                    // Keep RGB = white even for alpha=0 pixels so GL_LINEAR never interpolates dark halos
                    nativeImage.setPixelRGBA(px, py, (alpha << 24) | 0x00FFFFFF);
                }
            }

            DynamicTexture dynamicTexture = new DynamicTexture(nativeImage);
            dynamicTexture.setFilter(true, false); // Smooth bilinear filtering (zero pixelation!)
            ResourceLocation texId = Minecraft.getInstance().getTextureManager().register("etherloom_st", dynamicTexture);

            return new CachedRun(texId, imgW / dpi, imgH / dpi, PAD_PX / dpi);
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] Smooth text rasterization error: {}", throwable.getMessage());
            return null;
        }
    }

    private static void configureHints(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    private record FontKey(int pxTenths, boolean bold) {
    }

    private record RunKey(String text, int sizeBucket, boolean bold, int dpiBucket) {
    }

    private record CachedRun(ResourceLocation texId, float drawWidthGui, float drawHeightGui, float padGui) {
    }
}
