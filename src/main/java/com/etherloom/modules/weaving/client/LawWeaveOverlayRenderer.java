package com.etherloom.modules.weaving.client;

import com.etherloom.core.ModConstants;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.WeaveGogglesItem;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.compat.create.CreateWeavingClientCompat;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Batched 3D world-space visualizer for Law Weaving.
 * <p>
 * Highlights all woven blocks within 24 blocks whenever EITHER:
 * <ul>
 *   <li>The player holds a {@link LawShuttleItem} with Weave Vision enabled, OR</li>
 *   <li>The player wears {@link WeaveGogglesItem} (Helmet or Curios/Accessories head slot) with vision toggled ON.</li>
 * </ul>
 * Also renders an exact 1x1 / 3x3 brush footprint preview or source-block extraction frame while holding the Law Shuttle.
 */
@Mod.EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LawWeaveOverlayRenderer {

    private static final double MAX_OVERLAY_DIST_SQ = 24.0 * 24.0;
    private static final int STRIP_PREVIEW_RGB = 0xF43F5E;
    private static final int VEIL_FRAME_RGB = 0xA855F7;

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
        ShuttleConfig cfg = shuttleStack.isEmpty() ? null : LawShuttleItem.getConfig(shuttleStack);

        boolean gogglesVision = WeaveGogglesItem.isWornBy(player) && EtherloomConfig.isWeaveVisionEnabled();
        boolean shuttleVision = cfg != null && cfg.showOverlay();
        boolean showNearbyWoven = gogglesVision || shuttleVision;

        if (!showNearbyWoven && cfg == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();

        int visibleMask = EtherloomConfig.getWeaveVisionMask() & LawTrait.allTraitsBitMask();

        // Collect nearby woven blocks within 24 blocks matching selected vision types
        List<WovenVisual> wovenVisuals = new ArrayList<>();
        if (showNearbyWoven && visibleMask != 0) {
            Map<Long, Integer> snapshot = LawWeaveManager.getClientCacheSnapshot();
            if (!snapshot.isEmpty()) {
                for (Map.Entry<Long, Integer> entry : snapshot.entrySet()) {
                    int mask = entry.getValue();
                    if (mask == 0 || LawWeaveManager.isClientHidden(entry.getKey())) {
                        continue;
                    }
                    int filteredMask = mask & visibleMask;
                    if (filteredMask == 0) {
                        continue;
                    }
                    BlockPos pos = BlockPos.of(entry.getKey());
                    if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > MAX_OVERLAY_DIST_SQ) {
                        continue;
                    }
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    List<LawTrait> traits = LawTrait.fromMask(filteredMask);
                    if (!traits.isEmpty()) {
                        boolean veiledVisible = LawWeaveManager.isClientVeiledVisible(entry.getKey());
                        wovenVisuals.add(new WovenVisual(pos, traits, veiledVisible));
                    }
                }
            }
        }

        // Collect brush / extraction preview boxes on aimed block when holding Law Shuttle
        List<BlockPos> previewTargets = List.of();
        int previewRgb = 0;
        if (cfg != null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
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
        }

        boolean hasContraptionVisuals = showNearbyWoven
                && visibleMask != 0
                && CreateWeavingCompat.isLoaded()
                && CreateWeavingClientCompat.hasVisibleContraptionOverlays(level, camPos, MAX_OVERLAY_DIST_SQ, visibleMask);

        if (wovenVisuals.isEmpty() && previewTargets.isEmpty() && !hasContraptionVisuals) {
            return;
        }

        renderBatched(event, level, camPos, wovenVisuals, previewTargets, previewRgb, hasContraptionVisuals, visibleMask);
    }

    private static void renderBatched(
            RenderLevelStageEvent event,
            ClientLevel level,
            Vec3 camPos,
            List<WovenVisual> wovenVisuals,
            List<BlockPos> previewTargets,
            int previewRgb,
            boolean hasContraptionVisuals,
            int visibleMask
    ) {
        float partialTicks = event.getPartialTick();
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

            // Pass 1: Subtle translucent face tints on nearby woven blocks & target brush cells
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder faceBuf = Tesselator.getInstance().getBuilder();
            faceBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            for (WovenVisual wv : wovenVisuals) {
                int primaryRgb = wv.traits.get(0).colorRgb();
                emitAabbFaces(faceBuf, new AABB(wv.pos).inflate(0.004), camPos, primaryRgb, 24);
            }
            for (BlockPos target : previewTargets) {
                emitAabbFaces(faceBuf, new AABB(target).inflate(0.008), camPos, previewRgb, 36);
            }
            if (hasContraptionVisuals) {
                CreateWeavingClientCompat.emitContraptionOverlayFaces(
                        level, faceBuf, camPos, partialTicks, MAX_OVERLAY_DIST_SQ, visibleMask
                );
            }

            BufferBuilder.RenderedBuffer faceMesh = faceBuf.endOrDiscardIfEmpty();
            if (faceMesh != null) {
                BufferUploader.drawWithShader(faceMesh);
            }

            // Pass 2: Crisp color-coded 3D wireframes
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.lineWidth(2.0f);
            BufferBuilder lineBuf = Tesselator.getInstance().getBuilder();
            lineBuf.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);

            for (WovenVisual wv : wovenVisuals) {
                for (int i = 0; i < wv.traits.size(); i++) {
                    double inflate = 0.004 + i * 0.007;
                    emitAabbEdges(lineBuf, new AABB(wv.pos).inflate(inflate), camPos, wv.traits.get(i).colorRgb(), 215);
                }
                if (wv.veiledVisible) {
                    emitAabbEdges(lineBuf, new AABB(wv.pos).inflate(0.001), camPos, VEIL_FRAME_RGB, 195);
                }
            }
            for (BlockPos target : previewTargets) {
                emitAabbEdges(lineBuf, new AABB(target).inflate(0.012), camPos, previewRgb, 245);
            }
            if (hasContraptionVisuals) {
                CreateWeavingClientCompat.emitContraptionOverlayLines(
                        level, lineBuf, camPos, partialTicks, MAX_OVERLAY_DIST_SQ, visibleMask
                );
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

        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();

        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();

        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();

        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y1, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();

        buf.vertex(x0, y0, z1).color(r, g, b, alpha).endVertex();
        buf.vertex(x0, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z0).color(r, g, b, alpha).endVertex();
        buf.vertex(x1, y0, z1).color(r, g, b, alpha).endVertex();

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

    private record WovenVisual(BlockPos pos, List<LawTrait> traits, boolean veiledVisible) {
    }
}
