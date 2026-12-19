package com.etherloom.modules.weaving.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;

/**
 * Client-only Create contraption overlay renderer; only class-loaded on client when Create is installed.
 * Renders smoothly interpolated color-coded 3D Law Wireframes moving and rotating directly with
 * live Create contraptions whenever Weave Vision is active.
 */
final class CreateWeavingClientBridge {

    private CreateWeavingClientBridge() {
    }

    static boolean hasVisibleContraptionOverlays(Level level, Vec3 camPos, double maxDistSq, int visibleMask) {
        if (visibleMask == 0) {
            return false;
        }
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return false;
        }
        double maxDist = Math.sqrt(maxDistSq);
        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale() || !ce.isReadyForRender()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyLaws()) {
                continue;
            }
            AABB bounds = ce.getBoundingBox();
            if (bounds != null && bounds.inflate(maxDist).contains(camPos)) {
                Player viewer = Minecraft.getInstance().player;
                for (Map.Entry<BlockPos, Integer> entry : carrier.etherloom$getLawMasks().entrySet()) {
                    if ((entry.getValue() & visibleMask) != 0
                            && !LawWeaveManager.isClientContraptionHidden(viewer, carrier.etherloom$getVeilOwner(entry.getKey()))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean emitContraptionOverlayFaces(
            Level level,
            BufferBuilder faceBuf,
            Vec3 camPos,
            float partialTicks,
            double maxDistSq,
            int visibleMask
    ) {
        if (visibleMask == 0) {
            return false;
        }
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return false;
        }
        double maxDist = Math.sqrt(maxDistSq);
        boolean emitted = false;
        PoseStack pose = new PoseStack();
        Vector3f tmp = new Vector3f();

        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale() || !ce.isReadyForRender()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyLaws()) {
                continue;
            }
            AABB bounds = ce.getBoundingBox();
            if (bounds == null || !bounds.inflate(maxDist).contains(camPos)) {
                continue;
            }

            Player viewer = Minecraft.getInstance().player;
            Matrix4f mat = buildContraptionCameraMatrix(pose, ce, camPos, partialTicks);
            for (Map.Entry<BlockPos, Integer> entry : carrier.etherloom$getLawMasks().entrySet()) {
                int filteredMask = entry.getValue() & visibleMask;
                if (filteredMask == 0) {
                    continue;
                }
                BlockPos localPos = entry.getKey();
                if (LawWeaveManager.isClientContraptionHidden(viewer, carrier.etherloom$getVeilOwner(localPos))) {
                    continue;
                }
                List<LawTrait> traits = LawTrait.fromMask(filteredMask);
                if (traits.isEmpty()) {
                    continue;
                }
                tmp.set(localPos.getX() + 0.5f, localPos.getY() + 0.5f, localPos.getZ() + 0.5f);
                mat.transformPosition(tmp);
                if ((double) tmp.x * tmp.x + (double) tmp.y * tmp.y + (double) tmp.z * tmp.z > maxDistSq) {
                    continue;
                }
                emitTransformedAabbFaces(faceBuf, mat, new AABB(localPos).inflate(0.004), traits.get(0).colorRgb(), 24);
                emitted = true;
            }
        }
        return emitted;
    }

    static void emitContraptionOverlayLines(
            Level level,
            BufferBuilder lineBuf,
            Vec3 camPos,
            float partialTicks,
            double maxDistSq,
            int visibleMask
    ) {
        if (visibleMask == 0) {
            return;
        }
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return;
        }
        double maxDist = Math.sqrt(maxDistSq);
        PoseStack pose = new PoseStack();
        Vector3f tmp = new Vector3f();

        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale() || !ce.isReadyForRender()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyLaws()) {
                continue;
            }
            AABB bounds = ce.getBoundingBox();
            if (bounds == null || !bounds.inflate(maxDist).contains(camPos)) {
                continue;
            }

            Player viewer = Minecraft.getInstance().player;
            Matrix4f mat = buildContraptionCameraMatrix(pose, ce, camPos, partialTicks);
            for (Map.Entry<BlockPos, Integer> entry : carrier.etherloom$getLawMasks().entrySet()) {
                int filteredMask = entry.getValue() & visibleMask;
                if (filteredMask == 0) {
                    continue;
                }
                BlockPos localPos = entry.getKey();
                java.util.UUID veilOwner = carrier.etherloom$getVeilOwner(localPos);
                if (LawWeaveManager.isClientContraptionHidden(viewer, veilOwner)) {
                    continue;
                }
                List<LawTrait> traits = LawTrait.fromMask(filteredMask);
                if (traits.isEmpty()) {
                    continue;
                }
                tmp.set(localPos.getX() + 0.5f, localPos.getY() + 0.5f, localPos.getZ() + 0.5f);
                mat.transformPosition(tmp);
                if ((double) tmp.x * tmp.x + (double) tmp.y * tmp.y + (double) tmp.z * tmp.z > maxDistSq) {
                    continue;
                }
                for (int i = 0; i < traits.size(); i++) {
                    double inflate = 0.004 + i * 0.007;
                    emitTransformedAabbEdges(lineBuf, mat, new AABB(localPos).inflate(inflate), traits.get(i).colorRgb(), 215);
                }
                if (veilOwner != null) {
                    emitTransformedAabbEdges(lineBuf, mat, new AABB(localPos).inflate(0.001), 0xA855F7, 195);
                }
            }
        }
    }

    private static Matrix4f buildContraptionCameraMatrix(
            PoseStack pose,
            AbstractContraptionEntity ce,
            Vec3 camPos,
            float partialTicks
    ) {
        while (!pose.clear()) {
            pose.popPose();
        }
        pose.pushPose();
        double ex = Mth.lerp(partialTicks, ce.xOld, ce.getX()) - camPos.x;
        double ey = Mth.lerp(partialTicks, ce.yOld, ce.getY()) - camPos.y;
        double ez = Mth.lerp(partialTicks, ce.zOld, ce.getZ()) - camPos.z;
        pose.translate(ex, ey, ez);
        ce.applyLocalTransforms(pose, partialTicks);
        return new Matrix4f(pose.last().pose());
    }

    private static void emitTransformedAabbFaces(BufferBuilder buf, Matrix4f mat, AABB box, int rgb, int alpha) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;

        float x0 = (float) box.minX;
        float y0 = (float) box.minY;
        float z0 = (float) box.minZ;
        float x1 = (float) box.maxX;
        float y1 = (float) box.maxY;
        float z1 = (float) box.maxZ;

        Vector3f c000 = mat.transformPosition(x0, y0, z0, new Vector3f());
        Vector3f c100 = mat.transformPosition(x1, y0, z0, new Vector3f());
        Vector3f c010 = mat.transformPosition(x0, y1, z0, new Vector3f());
        Vector3f c110 = mat.transformPosition(x1, y1, z0, new Vector3f());
        Vector3f c001 = mat.transformPosition(x0, y0, z1, new Vector3f());
        Vector3f c101 = mat.transformPosition(x1, y0, z1, new Vector3f());
        Vector3f c011 = mat.transformPosition(x0, y1, z1, new Vector3f());
        Vector3f c111 = mat.transformPosition(x1, y1, z1, new Vector3f());

        emitQuad(buf, c000, c010, c110, c100, r, g, b, alpha);
        emitQuad(buf, c101, c111, c011, c001, r, g, b, alpha);
        emitQuad(buf, c001, c011, c010, c000, r, g, b, alpha);
        emitQuad(buf, c100, c110, c111, c101, r, g, b, alpha);
        emitQuad(buf, c001, c000, c100, c101, r, g, b, alpha);
        emitQuad(buf, c010, c011, c111, c110, r, g, b, alpha);
    }

    private static void emitQuad(
            BufferBuilder buf,
            Vector3f a, Vector3f b, Vector3f c, Vector3f d,
            int r, int g, int bl, int alpha
    ) {
        buf.vertex(a.x, a.y, a.z).color(r, g, bl, alpha).endVertex();
        buf.vertex(b.x, b.y, b.z).color(r, g, bl, alpha).endVertex();
        buf.vertex(c.x, c.y, c.z).color(r, g, bl, alpha).endVertex();
        buf.vertex(d.x, d.y, d.z).color(r, g, bl, alpha).endVertex();
    }

    private static void emitTransformedAabbEdges(BufferBuilder buf, Matrix4f mat, AABB box, int rgb, int alpha) {
        float x0 = (float) box.minX;
        float y0 = (float) box.minY;
        float z0 = (float) box.minZ;
        float x1 = (float) box.maxX;
        float y1 = (float) box.maxY;
        float z1 = (float) box.maxZ;

        Vector3f c000 = mat.transformPosition(x0, y0, z0, new Vector3f());
        Vector3f c100 = mat.transformPosition(x1, y0, z0, new Vector3f());
        Vector3f c010 = mat.transformPosition(x0, y1, z0, new Vector3f());
        Vector3f c110 = mat.transformPosition(x1, y1, z0, new Vector3f());
        Vector3f c001 = mat.transformPosition(x0, y0, z1, new Vector3f());
        Vector3f c101 = mat.transformPosition(x1, y0, z1, new Vector3f());
        Vector3f c011 = mat.transformPosition(x0, y1, z1, new Vector3f());
        Vector3f c111 = mat.transformPosition(x1, y1, z1, new Vector3f());

        emitLine(buf, c000, c100, rgb, alpha);
        emitLine(buf, c100, c101, rgb, alpha);
        emitLine(buf, c101, c001, rgb, alpha);
        emitLine(buf, c001, c000, rgb, alpha);

        emitLine(buf, c010, c110, rgb, alpha);
        emitLine(buf, c110, c111, rgb, alpha);
        emitLine(buf, c111, c011, rgb, alpha);
        emitLine(buf, c011, c010, rgb, alpha);

        emitLine(buf, c000, c010, rgb, alpha);
        emitLine(buf, c100, c110, rgb, alpha);
        emitLine(buf, c101, c111, rgb, alpha);
        emitLine(buf, c001, c011, rgb, alpha);
    }

    private static void emitLine(BufferBuilder buf, Vector3f p0, Vector3f p1, int rgb, int alpha) {
        float dx = p1.x - p0.x;
        float dy = p1.y - p0.y;
        float dz = p1.z - p0.z;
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

        buf.vertex(p0.x, p0.y, p0.z).color(r, g, b, alpha).normal(nx, ny, nz).endVertex();
        buf.vertex(p1.x, p1.y, p1.z).color(r, g, b, alpha).normal(nx, ny, nz).endVertex();
    }
}
