package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity.EffectRangeSpec;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Lightweight, batched 3D world-space visualizer for {@link LanternPedestalBlockEntity} effect ranges.
 * <p>
 * Renders ONLY for pedestals whose {@code showRange} toggle is enabled, drawing each active domain's
 * exact color-coded volume (boxes with pedestal-level perimeter rings, smooth spherical meridian orbs
 * for Elixir enemy aura, and Verdant bound-chest link highlights) in two batched GPU draw calls.
 * Because it renders in {@link RenderLevelStageEvent.Stage#AFTER_TRANSLUCENT_BLOCKS}, large ranges
 * (such as the 40-block Elixir area) never disappear when the pedestal block itself goes off-screen.
 */
@Mod.EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PedestalRangeOverlayRenderer {

    private static final double MAX_RENDER_DIST_SQ = 128.0 * 128.0;
    private static final int SPHERE_SEGMENTS = 64;
    private static final float[] COS_TABLE = new float[SPHERE_SEGMENTS + 1];
    private static final float[] SIN_TABLE = new float[SPHERE_SEGMENTS + 1];

    static {
        for (int i = 0; i <= SPHERE_SEGMENTS; i++) {
            double ang = (Math.PI * 2.0 * i) / SPHERE_SEGMENTS;
            COS_TABLE[i] = (float) Math.cos(ang);
            SIN_TABLE[i] = (float) Math.sin(ang);
        }
    }

    private PedestalRangeOverlayRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        Set<BlockPos> tracked = LanternPedestalBlockEntity.getClientRangePreviewPedestals(level.dimension());
        if (tracked.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();

        List<ActivePreview> previews = new ArrayList<>();
        String currentDimStr = level.dimension().location().toString();

        for (BlockPos pos : tracked) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > MAX_RENDER_DIST_SQ) {
                continue;
            }
            if (!(level.getBlockEntity(pos) instanceof LanternPedestalBlockEntity be) || !be.isShowRange()) {
                continue;
            }
            ItemStack lantern = be.getLantern();
            if (lantern.isEmpty()) {
                continue;
            }
            List<EffectRangeSpec> ranges = LanternPedestalBlockEntity.collectEffectRanges(pos, lantern);
            if (ranges.isEmpty()) {
                continue;
            }
            BlockPos boundChestPos = null;
            for (EffectRangeSpec r : ranges) {
                if ("verdant".equals(r.id())) {
                    LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lantern);
                    if (verdant.hasBoundChest() && currentDimStr.equals(verdant.boundDim())) {
                        boundChestPos = verdant.boundPos();
                    }
                    break;
                }
            }
            previews.add(new ActivePreview(pos, be.isCurrentlyRunning(), ranges, boundChestPos));
        }

        if (previews.isEmpty()) {
            return;
        }

        renderPreviews(event, camPos, previews);
    }

    private static void renderPreviews(RenderLevelStageEvent event, Vec3 camPos, List<ActivePreview> previews) {
        PoseStack mvStack = RenderSystem.getModelViewStack();
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();

        mvStack.pushPose();
        mvStack.setIdentity();
        mvStack.mulPoseMatrix(event.getPoseStack().last().pose());
        RenderSystem.applyModelViewMatrix();

        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

            // Pass 1: Subtle translucent walls for all box domains + Verdant bound chest highlight
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder faceBuf = Tesselator.getInstance().getBuilder();
            faceBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            for (ActivePreview preview : previews) {
                float dim = preview.running ? 1.0f : 0.55f;
                int boxIdx = 0;
                for (EffectRangeSpec spec : preview.ranges) {
                    if (spec.spherical()) {
                        continue;
                    }
                    // Tiny per-domain offset prevents z-fighting when multiple Omni domains share boundaries
                    double inset = boxIdx * 0.006;
                    boxIdx++;
                    int faceAlpha = Math.round(("verdant".equals(spec.id()) ? 28.0f : 20.0f) * dim);
                    emitAabbFaces(faceBuf, spec.box().inflate(-inset), camPos, spec.colorRgb(), faceAlpha);
                }
                if (preview.boundChestPos != null) {
                    emitAabbFaces(faceBuf, new AABB(preview.boundChestPos).inflate(0.005), camPos, 0x22C55E, 52);
                }
            }

            BufferBuilder.RenderedBuffer faceMesh = faceBuf.endOrDiscardIfEmpty();
            if (faceMesh != null) {
                BufferUploader.drawWithShader(faceMesh);
            }

            // Pass 2: Crisp glowing 3D wireframes, pedestal-level horizon rings, spherical orbs & chest link
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.lineWidth(2.0f);
            BufferBuilder lineBuf = Tesselator.getInstance().getBuilder();
            lineBuf.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);

            for (ActivePreview preview : previews) {
                float dim = preview.running ? 1.0f : 0.58f;
                int edgeAlpha = Math.round(220.0f * dim);
                int ringAlpha = Math.round(242.0f * dim);
                int subRingAlpha = Math.round(145.0f * dim);

                double pedY = preview.pos.getY();
                double pedCenterX = preview.pos.getX() + 0.5;
                double pedCenterY = preview.pos.getY() + 0.5;
                double pedCenterZ = preview.pos.getZ() + 0.5;

                int boxIdx = 0;
                for (EffectRangeSpec spec : preview.ranges) {
                    if (spec.spherical()) {
                        emitWireframeSphere(
                                lineBuf,
                                pedCenterX, pedCenterY, pedCenterZ,
                                spec.sphereRadius(),
                                camPos,
                                spec.colorRgb(),
                                ringAlpha,
                                subRingAlpha
                        );
                    } else {
                        double inset = boxIdx * 0.006;
                        boxIdx++;
                        AABB box = spec.box().inflate(-inset);
                        emitAabbEdges(lineBuf, box, camPos, spec.colorRgb(), edgeAlpha);

                        // Horizontal ground/pedestal-level perimeter ring so wide cubic ranges remain effortless to read
                        double ringY = pedY + 0.05 + boxIdx * 0.004;
                        if (ringY > box.minY + 0.2 && ringY < box.maxY - 0.2) {
                            emitHorizontalRect(lineBuf, box.minX, box.maxX, ringY, box.minZ, box.maxZ,
                                    camPos, spec.colorRgb(), ringAlpha);
                        }
                        // For Verdant, also highlight the exact underlying farmland surface ring (pedestal Y - 1)
                        if ("verdant".equals(spec.id())) {
                            double farmSurfaceY = pedY - 0.96;
                            emitHorizontalRect(lineBuf, box.minX, box.maxX, farmSurfaceY, box.minZ, box.maxZ,
                                    camPos, 0x4ADE80, ringAlpha);
                        }
                    }
                }

                // Highlight Verdant bound container + link beam from pedestal
                if (preview.boundChestPos != null) {
                    AABB chestBox = new AABB(preview.boundChestPos).inflate(0.01);
                    emitAabbEdges(lineBuf, chestBox, camPos, 0x4ADE80, 248);
                    emitLine(
                            lineBuf,
                            (float) (pedCenterX - camPos.x),
                            (float) (pedY + 0.95 - camPos.y),
                            (float) (pedCenterZ - camPos.z),
                            (float) (preview.boundChestPos.getX() + 0.5 - camPos.x),
                            (float) (preview.boundChestPos.getY() + 0.5 - camPos.y),
                            (float) (preview.boundChestPos.getZ() + 0.5 - camPos.z),
                            0x4ADE80,
                            195
                    );
                }
            }

            BufferBuilder.RenderedBuffer lineMesh = lineBuf.endOrDiscardIfEmpty();
            if (lineMesh != null) {
                BufferUploader.drawWithShader(lineMesh);
            }
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);

            mvStack.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void emitWireframeSphere(
            BufferBuilder buf,
            double cx, double cy, double cz,
            double radius,
            Vec3 camPos,
            int rgb,
            int primaryAlpha,
            int secondaryAlpha
    ) {
        float rx = (float) (cx - camPos.x);
        float ry = (float) (cy - camPos.y);
        float rz = (float) (cz - camPos.z);
        float r = (float) radius;

        // 3 orthogonal great circles: XZ equator, XY meridian, YZ meridian
        for (int i = 0; i < SPHERE_SEGMENTS; i++) {
            float c0 = COS_TABLE[i], s0 = SIN_TABLE[i];
            float c1 = COS_TABLE[i + 1], s1 = SIN_TABLE[i + 1];

            // XZ equator
            emitLine(buf, rx + c0 * r, ry, rz + s0 * r, rx + c1 * r, ry, rz + s1 * r, rgb, primaryAlpha);
            // XY meridian
            emitLine(buf, rx + c0 * r, ry + s0 * r, rz, rx + c1 * r, ry + s1 * r, rz, rgb, secondaryAlpha);
            // YZ meridian
            emitLine(buf, rx, ry + s0 * r, rz + c0 * r, rx, ry + s1 * r, rz + c1 * r, rgb, secondaryAlpha);
        }

        // Two ±45° latitude rings for unmistakable 3D curvature
        float latR = r * 0.70710678f;
        float latOffset = r * 0.70710678f;
        for (int i = 0; i < SPHERE_SEGMENTS; i++) {
            float c0 = COS_TABLE[i], s0 = SIN_TABLE[i];
            float c1 = COS_TABLE[i + 1], s1 = SIN_TABLE[i + 1];

            emitLine(buf, rx + c0 * latR, ry + latOffset, rz + s0 * latR,
                    rx + c1 * latR, ry + latOffset, rz + s1 * latR, rgb, secondaryAlpha);
            emitLine(buf, rx + c0 * latR, ry - latOffset, rz + s0 * latR,
                    rx + c1 * latR, ry - latOffset, rz + s1 * latR, rgb, secondaryAlpha);
        }
    }

    private static void emitHorizontalRect(
            BufferBuilder buf,
            double minX, double maxX, double y, double minZ, double maxZ,
            Vec3 camPos, int rgb, int alpha
    ) {
        float x0 = (float) (minX - camPos.x);
        float x1 = (float) (maxX - camPos.x);
        float fy = (float) (y - camPos.y);
        float z0 = (float) (minZ - camPos.z);
        float z1 = (float) (maxZ - camPos.z);

        emitLine(buf, x0, fy, z0, x1, fy, z0, rgb, alpha);
        emitLine(buf, x1, fy, z0, x1, fy, z1, rgb, alpha);
        emitLine(buf, x1, fy, z1, x0, fy, z1, rgb, alpha);
        emitLine(buf, x0, fy, z1, x0, fy, z0, rgb, alpha);
    }

    private static void emitAabbEdges(BufferBuilder buf, AABB box, Vec3 camPos, int rgb, int alpha) {
        float x0 = (float) (box.minX - camPos.x);
        float y0 = (float) (box.minY - camPos.y);
        float z0 = (float) (box.minZ - camPos.z);
        float x1 = (float) (box.maxX - camPos.x);
        float y1 = (float) (box.maxY - camPos.y);
        float z1 = (float) (box.maxZ - camPos.z);

        emitLine(buf, x0, y0, z0, x1, y0, z0, rgb, alpha);
        emitLine(buf, x1, y0, z0, x1, y0, z1, rgb, alpha);
        emitLine(buf, x1, y0, z1, x0, y0, z1, rgb, alpha);
        emitLine(buf, x0, y0, z1, x0, y0, z0, rgb, alpha);

        emitLine(buf, x0, y1, z0, x1, y1, z0, rgb, alpha);
        emitLine(buf, x1, y1, z0, x1, y1, z1, rgb, alpha);
        emitLine(buf, x1, y1, z1, x0, y1, z1, rgb, alpha);
        emitLine(buf, x0, y1, z1, x0, y1, z0, rgb, alpha);

        emitLine(buf, x0, y0, z0, x0, y1, z0, rgb, alpha);
        emitLine(buf, x1, y0, z0, x1, y1, z0, rgb, alpha);
        emitLine(buf, x1, y0, z1, x1, y1, z1, rgb, alpha);
        emitLine(buf, x0, y0, z1, x0, y1, z1, rgb, alpha);
    }

    private static void emitAabbFaces(BufferBuilder buf, AABB box, Vec3 camPos, int rgb, int alpha) {
        float x0 = (float) (box.minX - camPos.x);
        float y0 = (float) (box.minY - camPos.y);
        float z0 = (float) (box.minZ - camPos.z);
        float x1 = (float) (box.maxX - camPos.x);
        float y1 = (float) (box.maxY - camPos.y);
        float z1 = (float) (box.maxZ - camPos.z);

        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;

        // North (-Z)
        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();

        // South (+Z)
        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();

        // West (-X)
        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();

        // East (+X)
        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();

        // Bottom (-Y)
        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();

        // Top (+Y)
        buf.vertex(x0, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z0).color(r, g, b, alpha).endVertex();
    }

    private static void emitLine(
            BufferBuilder buf,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int rgb, int alpha
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0e-5f) {
            return;
        }
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;

        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;

        buf.vertex(x0, y0, z0).color(r, g, b, alpha).normal(nx, ny, nz).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).normal(nx, ny, nz).endVertex();
    }

    private record ActivePreview(
            BlockPos pos,
            boolean running,
            List<EffectRangeSpec> ranges,
            BlockPos boundChestPos
    ) {
    }
}
