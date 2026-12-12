package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
import com.etherloom.modules.lantern.item.DomainLanternItem;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Continuous, flicker-free 3D world overlay renderer for Amethyst Light Domains.
 * <ul>
 *   <li>Performs fast chunk-section-accelerated exact-radius sphere scans ({@code dx^2 + dy^2 + dz^2 <= R^2})</li>
 *   <li>Renders continuous smooth lines from the player's crosshair/pointer straight to every detected ore vein</li>
 *   <li>Renders crisp glowing 3D wireframe outlines around every detected ore block</li>
 *   <li>At Lv.4 (max Amethyst upgrade on Omni Lantern), disables depth test so both lines and outlines
 *       (plus subtle translucent ore faces) remain visible through all solid blocks</li>
 * </ul>
 */
@EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT)
public final class AmethystOreOverlayRenderer {

    private static final int DEFAULT_NORMAL_RADIUS = 7;
    private static final int MAX_OUTLINED_BLOCKS = 256;
    private static final int MAX_TRACER_VEINS = 32;
    private static final int RESCAN_INTERVAL_TICKS = 5;

    private static List<OutlinedOre> cachedOres = List.of();
    private static List<TracerTarget> cachedTracers = List.of();
    private static boolean cachedThroughWalls = false;

    private static ClientLevel lastLevel = null;
    private static BlockPos lastOrigin = null;
    private static long lastScanTick = Long.MIN_VALUE;
    private static ActiveAmethystConfig lastConfig = null;

    private AmethystOreOverlayRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            clearCache();
            return;
        }

        ActiveAmethystConfig config = resolveActiveAmethyst(player);
        if (config == null) {
            clearCache();
            return;
        }

        BlockPos origin = player.blockPosition();
        long gameTick = level.getGameTime();
        boolean needsScan = level != lastLevel
                || !origin.equals(lastOrigin)
                || !config.equals(lastConfig)
                || Math.abs(gameTick - lastScanTick) >= RESCAN_INTERVAL_TICKS;

        if (needsScan) {
            rescanOres(level, player, origin, config);
            lastLevel = level;
            lastOrigin = origin.immutable();
            lastScanTick = gameTick;
            lastConfig = config;
        }

        if (cachedOres.isEmpty() && cachedTracers.isEmpty()) {
            return;
        }

        renderOverlay(event, cachedOres, cachedTracers, cachedThroughWalls);
    }

    private static void clearCache() {
        if (!cachedOres.isEmpty() || !cachedTracers.isEmpty()) {
            cachedOres = List.of();
            cachedTracers = List.of();
            cachedThroughWalls = false;
            lastConfig = null;
            lastOrigin = null;
        }
    }

    /**
     * Finds the highest-priority active Amethyst Light Domain on the player across
     * Curios, Accessories, Offhand, and Mainhand (preferring Omni Lantern when both are equipped).
     */
    private static ActiveAmethystConfig resolveActiveAmethyst(LocalPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanternsInternal(player);
        ActiveAmethystConfig fallbackNormal = null;

        for (ItemStack stack : equipped) {
            if (!DomainLanternItem.isActiveLantern(stack)) {
                continue;
            }
            if (!(stack.getItem() instanceof DomainLanternItem lantern)) {
                continue;
            }
            LanternFuelComponent fuelData = DomainLanternItem.getFuelData(stack);
            if (lantern.isOmniLantern()) {
                if (fuelData.activeEffects().contains("amethyst")) {
                    LanternUpgradeComponent u = DomainLanternItem.getUpgradeData(stack);
                    return new ActiveAmethystConfig(
                            u.amethystRadius(),
                            u.trackedOres(),
                            u.customParticleColor(),
                            u.oreColors(),
                            u.hasAmethystXray()
                    );
                }
            } else if ("amethyst".equals(lantern.getBoundFuelId()) && fallbackNormal == null) {
                fallbackNormal = new ActiveAmethystConfig(
                        DEFAULT_NORMAL_RADIUS,
                        List.of(),
                        LanternUpgradeComponent.AUTO_PARTICLE_COLOR,
                        Map.of(),
                        false
                );
            }
        }
        return fallbackNormal;
    }

    /**
     * Exact-radius sphere scan accelerated via direct {@link LevelChunkSection} palette access
     * (skips air-only 16x16x16 sections instantly) and 26-neighbor vein clustering.
     */
    private static void rescanOres(ClientLevel level, LocalPlayer player, BlockPos origin, ActiveAmethystConfig config) {
        int r = config.radius();
        int rSq = r * r;
        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();

        int minX = ox - r, maxX = ox + r;
        int minY = Math.max(level.getMinBuildHeight(), oy - r);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, oy + r);
        int minZ = oz - r, maxZ = oz + r;

        int minChunkX = minX >> 4, maxChunkX = maxX >> 4;
        int minChunkZ = minZ >> 4, maxChunkZ = maxZ >> 4;

        List<DetectedOre> detected = new ArrayList<>();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                int minSectionIdx = chunk.getSectionIndex(minY);
                int maxSectionIdx = chunk.getSectionIndex(maxY);

                int xStart = Math.max(minX, cx << 4);
                int xEnd = Math.min(maxX, (cx << 4) + 15);
                int zStart = Math.max(minZ, cz << 4);
                int zEnd = Math.min(maxZ, (cz << 4) + 15);

                for (int secIdx = minSectionIdx; secIdx <= maxSectionIdx; secIdx++) {
                    if (secIdx < 0 || secIdx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[secIdx];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }

                    int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
                    int yStart = Math.max(minY, secBaseY);
                    int yEnd = Math.min(maxY, secBaseY + 15);

                    for (int y = yStart; y <= yEnd; y++) {
                        int dy = y - oy;
                        int dySq = dy * dy;
                        int ly = y & 15;
                        for (int z = zStart; z <= zEnd; z++) {
                            int dz = z - oz;
                            int dyzSq = dySq + dz * dz;
                            if (dyzSq > rSq) {
                                continue;
                            }
                            int lz = z & 15;
                            for (int x = xStart; x <= xEnd; x++) {
                                int dx = x - ox;
                                int distSq = dx * dx + dyzSq;
                                if (distSq > rSq) {
                                    continue;
                                }
                                BlockState state = section.getBlockState(x & 15, ly, lz);
                                if (state.isAir()) {
                                    continue;
                                }
                                if (OreTrackingHelper.matchesFilter(state, config.trackedOres())) {
                                    mutable.set(x, y, z);
                                    int rgb = resolveBeamRgb(level, mutable, state, config);
                                    detected.add(new DetectedOre(mutable.immutable(), rgb, distSq));
                                }
                            }
                        }
                    }
                }
            }
        }

        if (detected.isEmpty()) {
            cachedOres = List.of();
            cachedTracers = List.of();
            cachedThroughWalls = config.throughWalls();
            return;
        }

        detected.sort(Comparator.comparingInt(DetectedOre::distSq));

        // Build lookup map for fast 26-neighbor vein clustering
        Map<BlockPos, DetectedOre> posMap = new HashMap<>(detected.size() * 2);
        for (DetectedOre ore : detected) {
            posMap.put(ore.pos(), ore);
        }

        List<OutlinedOre> outlines = new ArrayList<>(Math.min(MAX_OUTLINED_BLOCKS, detected.size()));
        List<TracerTarget> tracers = new ArrayList<>(MAX_TRACER_VEINS);
        ArrayDeque<DetectedOre> queue = new ArrayDeque<>();
        Vec3 eyePos = player.getEyePosition();
        boolean throughWalls = config.throughWalls();

        for (DetectedOre seed : detected) {
            if (!posMap.containsKey(seed.pos())) {
                continue; // Already visited as part of an earlier vein
            }
            if (tracers.size() >= MAX_TRACER_VEINS && outlines.size() >= MAX_OUTLINED_BLOCKS) {
                break;
            }

            // BFS flood-fill connected ore vein of matching color
            queue.clear();
            posMap.remove(seed.pos());
            queue.add(seed);

            DetectedOre visibleAnchor = null;

            while (!queue.isEmpty()) {
                DetectedOre cur = queue.poll();
                if (outlines.size() < MAX_OUTLINED_BLOCKS) {
                    outlines.add(new OutlinedOre(cur.pos(), cur.rgb()));
                }
                if (visibleAnchor == null && (throughWalls || hasLineOfSight(level, player, eyePos, cur.pos()))) {
                    visibleAnchor = cur;
                }
                int bx = cur.pos().getX();
                int by = cur.pos().getY();
                int bz = cur.pos().getZ();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) {
                                continue;
                            }
                            mutable.set(bx + dx, by + dy, bz + dz);
                            DetectedOre neighbor = posMap.get(mutable);
                            if (neighbor != null && neighbor.rgb() == seed.rgb()) {
                                posMap.remove(neighbor.pos());
                                queue.add(neighbor);
                            }
                        }
                    }
                }
            }

            if (visibleAnchor != null && tracers.size() < MAX_TRACER_VEINS) {
                tracers.add(new TracerTarget(
                        visibleAnchor.pos().getX() + 0.5,
                        visibleAnchor.pos().getY() + 0.5,
                        visibleAnchor.pos().getZ() + 0.5,
                        visibleAnchor.rgb()
                ));
            }
        }

        cachedOres = outlines;
        cachedTracers = tracers;
        cachedThroughWalls = throughWalls;
    }

    /**
     * Checks whether the player has direct visual line-of-sight to {@code targetPos}
     * (used below Lv.4 so tracer lines do not leak through solid walls).
     */
    private static boolean hasLineOfSight(ClientLevel level, LocalPlayer player, Vec3 eyePos, BlockPos targetPos) {
        Vec3 center = Vec3.atCenterOf(targetPos);
        BlockHitResult hit = level.clip(new ClipContext(
                eyePos,
                center,
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                player
        ));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(targetPos);
    }

    private static int resolveBeamRgb(ClientLevel level, BlockPos pos, BlockState state, ActiveAmethystConfig config) {
        int perOre = OreTrackingHelper.resolveCustomOreColor(state, config.oreColors());
        if (perOre >= 0) {
            return perOre;
        }
        if (config.globalCustomColor() >= 0) {
            return config.globalCustomColor();
        }
        return OreTrackingHelper.resolveDefaultOreColorRgb(level, pos, state);
    }

    private static void renderOverlay(
            RenderLevelStageEvent event,
            List<OutlinedOre> ores,
            List<TracerTarget> tracers,
            boolean throughWalls
    ) {
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Vector3f look = camera.getLookVector();

        // Pointer origin sits strictly on the camera optical axis -> exact screen crosshair center!
        float ptrX = look.x * 0.22f;
        float ptrY = look.y * 0.22f;
        float ptrZ = look.z * 0.22f;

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
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

            if (throughWalls) {
                RenderSystem.disableDepthTest();
            } else {
                RenderSystem.enableDepthTest();
            }

            // Pass 1 (Lv.4 X-ray only): Subtle translucent ore block faces so buried ores stand out crisply
            if (throughWalls && !ores.isEmpty()) {
                RenderSystem.disableCull();
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                BufferBuilder faceBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                for (OutlinedOre ore : ores) {
                    emitBoxFaces(faceBuf, ore.pos(), camPos, ore.rgb(), 42);
                }
                MeshData faceMesh = faceBuf.build();
                if (faceMesh != null) {
                    BufferUploader.drawWithShader(faceMesh);
                }
                RenderSystem.enableCull();
            }

            // Pass 2: Crisp 3D wireframe outlines around every detected ore block
            if (!ores.isEmpty()) {
                RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
                RenderSystem.lineWidth(throughWalls ? 2.4f : 2.1f);
                BufferBuilder outlineBuf = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
                int outlineAlpha = throughWalls ? 245 : 230;
                for (OutlinedOre ore : ores) {
                    emitBoxEdges(outlineBuf, ore.pos(), camPos, ore.rgb(), outlineAlpha);
                }
                MeshData outlineMesh = outlineBuf.build();
                if (outlineMesh != null) {
                    BufferUploader.drawWithShader(outlineMesh);
                }
            }

            // Pass 3: Continuous smooth tracer lines from crosshair/pointer straight to every detected vein
            if (!tracers.isEmpty()) {
                RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
                RenderSystem.lineWidth(throughWalls ? 1.8f : 1.6f);
                BufferBuilder tracerBuf = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
                int tracerAlpha = throughWalls ? 200 : 185;
                for (TracerTarget t : tracers) {
                    float tx = (float) (t.x() - camPos.x);
                    float ty = (float) (t.y() - camPos.y);
                    float tz = (float) (t.z() - camPos.z);
                    emitLine(tracerBuf, ptrX, ptrY, ptrZ, tx, ty, tz, t.rgb(), tracerAlpha);
                }
                MeshData tracerMesh = tracerBuf.build();
                if (tracerMesh != null) {
                    BufferUploader.drawWithShader(tracerMesh);
                }
            }
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);

            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void emitBoxEdges(BufferBuilder buf, BlockPos pos, Vec3 camPos, int rgb, int alpha) {
        float eps = 0.004f;
        float x0 = (float) (pos.getX() - camPos.x) - eps;
        float y0 = (float) (pos.getY() - camPos.y) - eps;
        float z0 = (float) (pos.getZ() - camPos.z) - eps;
        float x1 = x0 + 1.0f + eps * 2.0f;
        float y1 = y0 + 1.0f + eps * 2.0f;
        float z1 = z0 + 1.0f + eps * 2.0f;

        // Bottom 4 edges
        emitLine(buf, x0, y0, z0, x1, y0, z0, rgb, alpha);
        emitLine(buf, x1, y0, z0, x1, y0, z1, rgb, alpha);
        emitLine(buf, x1, y0, z1, x0, y0, z1, rgb, alpha);
        emitLine(buf, x0, y0, z1, x0, y0, z0, rgb, alpha);
        // Top 4 edges
        emitLine(buf, x0, y1, z0, x1, y1, z0, rgb, alpha);
        emitLine(buf, x1, y1, z0, x1, y1, z1, rgb, alpha);
        emitLine(buf, x1, y1, z1, x0, y1, z1, rgb, alpha);
        emitLine(buf, x0, y1, z1, x0, y1, z0, rgb, alpha);
        // Vertical 4 edges
        emitLine(buf, x0, y0, z0, x0, y1, z0, rgb, alpha);
        emitLine(buf, x1, y0, z0, x1, y1, z0, rgb, alpha);
        emitLine(buf, x1, y0, z1, x1, y1, z1, rgb, alpha);
        emitLine(buf, x0, y0, z1, x0, y1, z1, rgb, alpha);
    }

    private static void emitBoxFaces(BufferBuilder buf, BlockPos pos, Vec3 camPos, int rgb, int alpha) {
        float eps = 0.002f;
        float x0 = (float) (pos.getX() - camPos.x) - eps;
        float y0 = (float) (pos.getY() - camPos.y) - eps;
        float z0 = (float) (pos.getZ() - camPos.z) - eps;
        float x1 = x0 + 1.0f + eps * 2.0f;
        float y1 = y0 + 1.0f + eps * 2.0f;
        float z1 = z0 + 1.0f + eps * 2.0f;

        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;

        // North (-Z)
        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);
        // South (+Z)
        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);
        // West (-X)
        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);
        // East (+X)
        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);
        // Down (-Y)
        buf.addVertex(x0, y0, z1).setColor(r, g, b, alpha);
        buf.addVertex(x0, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z0).setColor(r, g, b, alpha);
        buf.addVertex(x1, y0, z1).setColor(r, g, b, alpha);
        // Up (+Y)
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

    private record ActiveAmethystConfig(
            int radius,
            List<String> trackedOres,
            int globalCustomColor,
            Map<String, Integer> oreColors,
            boolean throughWalls
    ) {
    }

    private record DetectedOre(BlockPos pos, int rgb, int distSq) {
    }

    private record OutlinedOre(BlockPos pos, int rgb) {
    }

    private record TracerTarget(double x, double y, double z, int rgb) {
    }
}
