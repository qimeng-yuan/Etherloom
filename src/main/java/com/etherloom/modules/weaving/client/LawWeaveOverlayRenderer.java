package com.etherloom.modules.weaving.client;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawThreadItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Batched 3D world-space visualizer for Law Weaving.
 * <p>
 * When the player holds a {@link LawShuttleItem} (with overlay enabled) or an infused {@link LawThreadItem},
 * highlights every woven block within 24 blocks with color-coded trait outlines and renders an exact
 * 1x1 / 3x3 brush footprint preview (or source-block extraction frame) on the aimed block.
 */
@EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT)
public final class LawWeaveOverlayRenderer {

    private static final double MAX_OVERLAY_DIST_SQ = 24.0 * 24.0;
    private static final int STRIP_PREVIEW_RGB = 0xF43F5E;

    private LawWeaveOverlayRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }

        ItemStack shuttleStack = findHeldShuttle(player);
        LawTrait heldThreadTrait = shuttleStack.isEmpty() ? findHeldInfusedThread(player) : null;
        if (shuttleStack.isEmpty() && heldThreadTrait == null) {
            return;
        }

        ShuttleConfig cfg = shuttleStack.isEmpty() ? null : LawShuttleItem.getConfig(shuttleStack);
        boolean showNearbyWoven = cfg != null ? cfg.showOverlay() : true;

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();

        // Collect nearby woven blocks within 24 blocks
        List<WovenVisual> wovenVisuals = new ArrayList<>();
        if (showNearbyWoven) {
            Map<Long, Integer> snapshot = LawWeaveManager.getClientCacheSnapshot();
            if (!snapshot.isEmpty()) {
                for (Map.Entry<Long, Integer> entry : snapshot.entrySet()) {
                    int mask = entry.getValue();
                    if (mask == 0) {
                        continue;
                    }
                    BlockPos pos = BlockPos.of(entry.getKey());
                    if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > MAX_OVERLAY_DIST_SQ) {
                        continue;
                    }
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    List<LawTrait> traits = LawTrait.fromMask(mask);
                    if (!traits.isEmpty()) {
                        wovenVisuals.add(new WovenVisual(pos, traits));
                    }
                }
            }
        }

        // Collect brush / extraction preview boxes on aimed block
        List<BlockPos> previewTargets = List.of();
        int previewRgb = 0;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
            if (cfg != null) {
                switch (cfg.mode()) {
                    case ShuttleConfig.MODE_WEAVE -> {
                        previewTargets = LawShuttleItem.collectBrushTargets(level, hitPos, hit.getDirection(), cfg.areaBrush3x3());
                        previewRgb = cfg.selectedTrait().colorRgb();
                    }
                    case ShuttleConfig.MODE_STRIP -> {
                        previewTargets = LawShuttleItem.collectBrushTargets(level, hitPos, hit.getDirection(), cfg.areaBrush3x3());
                        previewRgb = STRIP_PREVIEW_RGB;
                    }
                    case ShuttleConfig.MODE_EXTRACT -> {
                        LawTrait src = LawTrait.fromSourceBlock(level.getBlockState(hitPos));
                        if (src != null) {
                            previewTargets = List.of(hitPos);
                            previewRgb = src.colorRgb();
                        }
                    }
                    default -> {
                    }
                }
            } else if (heldThreadTrait != null) {
                if (!level.getBlockState(hitPos).isAir()) {
                    previewTargets = List.of(hitPos);
                    previewRgb = heldThreadTrait.colorRgb();
                }
            }
        }

        if (wovenVisuals.isEmpty() && previewTargets.isEmpty()) {
            return;
        }

        renderBatched(event, camPos, wovenVisuals, previewTargets, previewRgb);
    }

    private static void renderBatched(
            RenderLevelStageEvent event,
            Vec3 camPos,
            List<WovenVisual> wovenVisuals,
            List<BlockPos> previewTargets,
            int previewRgb
    ) {
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();

        mvStack.pushMatrix();
        mvStack.identity();
        mvStack.mul(event.getModelViewMatrix());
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

            // Pass 1: Subtle translucent face tints on nearby woven blocks & target brush cells
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder faceBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            boolean hasFaces = false;

            for (WovenVisual wv : wovenVisuals) {
                int primaryRgb = wv.traits.getFirst().colorRgb();
                emitAabbFaces(faceBuf, new AABB(wv.pos).inflate(0.004), camPos, primaryRgb, 26);
                hasFaces = true;
            }
            for (BlockPos target : previewTargets) {
                emitAabbFaces(faceBuf, new AABB(target).inflate(0.008), camPos, previewRgb, 36);
                hasFaces = true;
            }

            if (hasFaces) {
                MeshData faceMesh = faceBuf.build();
                if (faceMesh != null) {
                    BufferUploader.drawWithShader(faceMesh);
                }
            }

            // Pass 2: Crisp color-coded 3D wireframes
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.lineWidth(2.0f);
            BufferBuilder lineBuf = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);

            for (WovenVisual wv : wovenVisuals) {
                for (int i = 0; i < wv.traits.size(); i++) {
                    double inflate = 0.004 + i * 0.007;
                    emitAabbEdges(lineBuf, new AABB(wv.pos).inflate(inflate), camPos, wv.traits.get(i).colorRgb(), 215);
                }
            }
            for (BlockPos target : previewTargets) {
                emitAabbEdges(lineBuf, new AABB(target).inflate(0.012), camPos, previewRgb, 245);
            }

            MeshData lineMesh = lineBuf.build();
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

            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static ItemStack findHeldShuttle(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof LawShuttleItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof LawShuttleItem) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private static LawTrait findHeldInfusedThread(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof LawThreadItem lt && lt.trait() != null) {
            return lt.trait();
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof LawThreadItem lt && lt.trait() != null) {
            return lt.trait();
        }
        return null;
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

        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);

        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);

        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);

        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);

        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);

        buf.addVertex(x0, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z0).setColor(r, g, b, alpha);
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

        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha).setNormal(nx, ny, nz);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha).setNormal(nx, ny, nz);
    }

    private record WovenVisual(BlockPos pos, List<LawTrait> traits) {
    }
}
