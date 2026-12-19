package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.OreTrackingHelper;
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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-side ore resonance visuals for Amethyst Light Domains:
 * <ul>
 *   <li>Uses fast chunk-section-accelerated exact-radius sphere scans ({@code dx^2 + dy^2 + dz^2 <= R^2})</li>
 *   <li><b>Lv.0–3 (and Normal Amethyst Lantern)</b>: emits continuous, non-blinking colored
 *       {@link DustParticleOptions} particle beam lines from the player to every detected ore vein (NO outlines)</li>
 *   <li><b>Lv.4 (max Omni Amethyst upgrade)</b>: removes all lines and renders continuous 3D ore block outlines
 *       (plus subtle translucent faces) visible through all solid blocks</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AmethystOreOverlayRenderer {

    private static final int DEFAULT_NORMAL_RADIUS = 7;
    private static final int MAX_OUTLINED_BLOCKS = 256;
    private static final int MAX_PARTICLE_VEINS = 16;
    private static final int RESCAN_INTERVAL_TICKS = 5;
    private static final int PARTICLE_EMIT_INTERVAL_TICKS = 6; // Continuous stream without blinking gaps
    private static final double LINE_START_OFFSET = 0.75;
    private static final double LINE_STEP_BLOCKS = 0.48;

    private static List<OutlinedOre> cachedOres = List.of();
    private static List<ParticleTarget> cachedParticleTargets = List.of();
    private static boolean cachedThroughWalls = false;

    private static ClientLevel lastLevel = null;
    private static BlockPos lastOrigin = null;
    private static long lastScanTick = Long.MIN_VALUE;
    private static long lastParticleEmitTick = Long.MIN_VALUE;
    private static ActiveAmethystConfig lastConfig = null;

    private AmethystOreOverlayRenderer() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return;
        }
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
            rescanOres(level, origin, config);
            lastLevel = level;
            lastOrigin = origin.immutable();
            lastScanTick = gameTick;
            lastConfig = config;
        }

        // Lv.0-3: continuously emit colored DustParticle lines from player to each detected ore vein
        if (!cachedThroughWalls && !cachedParticleTargets.isEmpty()
                && Math.abs(gameTick - lastParticleEmitTick) >= PARTICLE_EMIT_INTERVAL_TICKS) {
            lastParticleEmitTick = gameTick;
            emitParticleLines(level, player, cachedParticleTargets);
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        if (!cachedThroughWalls || cachedOres.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        renderXrayOutlines(event, mc.level, cachedOres);
    }

    private static void clearCache() {
        if (!cachedOres.isEmpty() || !cachedParticleTargets.isEmpty() || lastConfig != null) {
            cachedOres = List.of();
            cachedParticleTargets = List.of();
            cachedThroughWalls = false;
            lastConfig = null;
            lastOrigin = null;
            lastParticleEmitTick = Long.MIN_VALUE;
        }
    }

    /**
     * Finds the highest-priority active Amethyst Light Domain on the player across
     * Curios, Accessories, Offhand, and Mainhand (preferring Omni Lantern when both are equipped).
     */
    private static ActiveAmethystConfig resolveActiveAmethyst(LocalPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanternsInternal(player);
        ActiveAmethystConfig fallbackNormal = null;
        boolean devDetectUpgradeOres = EtherloomConfig.isAmethystDetectUpgradeOres();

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
                    if (u.isEffectEnabled("amethyst")) {
                        return new ActiveAmethystConfig(
                                u.amethystRadius(),
                                u.trackedOres(),
                                u.customParticleColor(),
                                u.oreColors(),
                                u.hasAmethystXray(),
                                devDetectUpgradeOres
                        );
                    }
                }
            } else if ("amethyst".equals(lantern.getBoundFuelId()) && fallbackNormal == null) {
                fallbackNormal = new ActiveAmethystConfig(
                        DEFAULT_NORMAL_RADIUS,
                        List.of(),
                        LanternUpgradeComponent.AUTO_PARTICLE_COLOR,
                        Map.of(),
                        false,
                        devDetectUpgradeOres
                );
            }
        }
        return fallbackNormal;
    }

    /**
     * Exact-radius sphere scan accelerated via direct {@link LevelChunkSection} palette access
     * (skips air-only 16x16x16 sections instantly) and 26-neighbor vein clustering.
     */
    private static void rescanOres(ClientLevel level, BlockPos origin, ActiveAmethystConfig config) {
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
                                    // Lv.4 outlines only mark buried ores; hide once exposed to air/non-solid blocks
                                    if (config.throughWalls() && isOreExposed(level, mutable)) {
                                        continue;
                                    }
                                    int rgb = resolveBeamRgb(level, mutable, state, config);
                                    detected.add(new DetectedOre(mutable.immutable(), rgb, distSq));
                                }
                            }
                        }
                    }
                }
            }
        }

        boolean throughWalls = config.throughWalls();
        if (detected.isEmpty()) {
            cachedOres = List.of();
            cachedParticleTargets = List.of();
            cachedThroughWalls = throughWalls;
            return;
        }

        detected.sort(Comparator.comparingInt(DetectedOre::distSq));

        Map<BlockPos, DetectedOre> posMap = new HashMap<>(detected.size() * 2);
        for (DetectedOre ore : detected) {
            posMap.put(ore.pos(), ore);
        }

        List<OutlinedOre> outlines = throughWalls
                ? new ArrayList<>(Math.min(MAX_OUTLINED_BLOCKS, detected.size()))
                : List.of();
        List<ParticleTarget> particleTargets = throughWalls
                ? List.of()
                : new ArrayList<>(MAX_PARTICLE_VEINS);
        ArrayDeque<DetectedOre> queue = new ArrayDeque<>();

        for (DetectedOre seed : detected) {
            if (!posMap.containsKey(seed.pos())) {
                continue;
            }
            if (throughWalls && outlines.size() >= MAX_OUTLINED_BLOCKS) {
                break;
            }
            if (!throughWalls && particleTargets.size() >= MAX_PARTICLE_VEINS) {
                break;
            }

            queue.clear();
            posMap.remove(seed.pos());
            queue.add(seed);

            // Lv.0-3: record closest block of each distinct vein for particle beam emission
            if (!throughWalls && particleTargets.size() < MAX_PARTICLE_VEINS) {
                particleTargets.add(new ParticleTarget(
                        seed.pos().getX() + 0.5,
                        seed.pos().getY() + 0.5,
                        seed.pos().getZ() + 0.5,
                        seed.rgb()
                ));
            }

            while (!queue.isEmpty()) {
                DetectedOre cur = queue.poll();
                // Lv.4 (max): collect all blocks of the vein for through-blocks 3D outlines
                if (throughWalls && outlines.size() < MAX_OUTLINED_BLOCKS) {
                    outlines.add(new OutlinedOre(cur.pos(), cur.rgb()));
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
        }

        cachedOres = outlines;
        cachedParticleTargets = particleTargets;
        cachedThroughWalls = throughWalls;
    }

    /**
     * Emits smooth colored {@link DustParticleOptions} lines from the player straight to each
     * detected ore vein (Lv.0–3 classic particle beam style, refreshed continuously so it never blinks).
     */
    private static void emitParticleLines(ClientLevel level, LocalPlayer player, List<ParticleTarget> targets) {
        Vec3 playerOrigin = player.position().add(0.0, 1.05, 0.0);

        for (ParticleTarget target : targets) {
            Vector3f colorVec = rgbToVector(target.rgb());
            DustParticleOptions lineDust = new DustParticleOptions(colorVec, 0.85f);
            DustParticleOptions anchorDust = new DustParticleOptions(colorVec, 1.3f);

            Vec3 oreCenter = new Vec3(target.x(), target.y(), target.z());
            Vec3 delta = oreCenter.subtract(playerOrigin);
            double distance = delta.length();
            if (distance > LINE_START_OFFSET) {
                Vec3 dir = delta.scale(1.0 / distance);
                int maxPoints = 44;
                double step = Math.max(LINE_STEP_BLOCKS, (distance - LINE_START_OFFSET) / maxPoints);
                for (double d = LINE_START_OFFSET; d <= distance; d += step) {
                    Vec3 pt = playerOrigin.add(dir.scale(d));
                    level.addParticle(lineDust, true, pt.x, pt.y, pt.z, 0.0, 0.0, 0.0);
                }
            }
            level.addParticle(anchorDust, true, oreCenter.x, oreCenter.y, oreCenter.z, 0.0, 0.0, 0.0);
        }
    }

    /**
     * Renders through-blocks glowing 3D ore outlines + subtle translucent ore highlight faces (Lv.4 only).
     * Automatically skips any ore that just became exposed or mined so outlines vanish with zero delay.
     */
    private static void renderXrayOutlines(RenderLevelStageEvent event, ClientLevel level, List<OutlinedOre> ores) {
        List<OutlinedOre> buriedOres = new ArrayList<>(ores.size());
        for (OutlinedOre ore : ores) {
            if (!level.getBlockState(ore.pos()).isAir() && !isOreExposed(level, ore.pos())) {
                buriedOres.add(ore);
            }
        }
        if (buriedOres.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();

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
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

            // Subtle translucent ore faces so buried ores read cleanly through solid blocks
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder faceBuf = Tesselator.getInstance().getBuilder();
            faceBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (OutlinedOre ore : buriedOres) {
                emitBoxFaces(faceBuf, ore.pos(), camPos, ore.rgb(), 42);
            }
            BufferBuilder.RenderedBuffer faceMesh = faceBuf.endOrDiscardIfEmpty();
            if (faceMesh != null) {
                BufferUploader.drawWithShader(faceMesh);
            }
            RenderSystem.enableCull();

            // Crisp glowing 3D wireframe outlines
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.lineWidth(2.4f);
            BufferBuilder outlineBuf = Tesselator.getInstance().getBuilder();
            outlineBuf.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            for (OutlinedOre ore : buriedOres) {
                emitBoxEdges(outlineBuf, ore.pos(), camPos, ore.rgb(), 245);
            }
            BufferBuilder.RenderedBuffer outlineMesh = outlineBuf.endOrDiscardIfEmpty();
            if (outlineMesh != null) {
                BufferUploader.drawWithShader(outlineMesh);
            }
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);

            mvStack.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /**
     * Returns true if any of the 6 cardinal neighbors around {@code pos} is non-solid-occluding
     * (air, water, glass, torches, etc.), indicating the ore is visually exposed.
     */
    private static boolean isOreExposed(ClientLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        return isExposingFace(level, neighbor.set(x + 1, y, z))
                || isExposingFace(level, neighbor.set(x - 1, y, z))
                || isExposingFace(level, neighbor.set(x, y + 1, z))
                || isExposingFace(level, neighbor.set(x, y - 1, z))
                || isExposingFace(level, neighbor.set(x, y, z + 1))
                || isExposingFace(level, neighbor.set(x, y, z - 1));
    }

    private static boolean isExposingFace(ClientLevel level, BlockPos neighborPos) {
        if (!level.isLoaded(neighborPos)) {
            return false;
        }
        BlockState state = level.getBlockState(neighborPos);
        return state.isAir() || !state.isSolidRender(level, neighborPos);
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

    private static Vector3f rgbToVector(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        return new Vector3f(r, g, b);
    }

    private static void emitBoxEdges(BufferBuilder buf, BlockPos pos, Vec3 camPos, int rgb, int alpha) {
        float eps = 0.004f;
        float x0 = (float) (pos.getX() - camPos.x) - eps;
        float y0 = (float) (pos.getY() - camPos.y) - eps;
        float z0 = (float) (pos.getZ() - camPos.z) - eps;
        float x1 = x0 + 1.0f + eps * 2.0f;
        float y1 = y0 + 1.0f + eps * 2.0f;
        float z1 = z0 + 1.0f + eps * 2.0f;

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

    private record ActiveAmethystConfig(
            int radius,
            List<String> trackedOres,
            int globalCustomColor,
            Map<String, Integer> oreColors,
            boolean throughWalls,
            boolean devDetectUpgradeOres
    ) {
    }

    private record DetectedOre(BlockPos pos, int rgb, int distSq) {
    }

    private record OutlinedOre(BlockPos pos, int rgb) {
    }

    private record ParticleTarget(double x, double y, double z, int rgb) {
    }
}
