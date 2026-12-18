package com.etherloom.modules.weaving.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionCollider;
import com.simibubi.create.content.contraptions.ContraptionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.Map;

/**
 * Runtime Create integration helper; only class-loaded when Create is present.
 * Resolves contraption virtual worlds and queries live Create contraptions in local space
 * so all woven Block Laws remain active while blocks are part of rotating, translating,
 * or stationary Create contraptions.
 */
final class CreateWeavingBridge {

    private static final double[] UPDRAFT_SAMPLE_DEPTHS = {0.35, 1.0, 1.8, 2.6, 3.4, 4.1};

    private CreateWeavingBridge() {
    }

    static int tryGetContraptionWorldMask(BlockGetter getter, BlockPos pos) {
        if (getter instanceof ContraptionWorldAccessor acc) {
            Contraption contraption = acc.etherloom$getContraption();
            if (contraption instanceof ContraptionLawCarrier carrier) {
                return carrier.etherloom$getLawMask(pos);
            }
            return 0;
        }
        if (getter instanceof VirtualWorldContraptionHolder holder) {
            Contraption contraption = holder.etherloom$getContraption();
            if (contraption instanceof ContraptionLawCarrier carrier) {
                return carrier.etherloom$getLawMask(pos);
            }
            return 0;
        }
        if (getter instanceof LevelChunk chunk && chunk.getLevel() instanceof VirtualWorldContraptionHolder holder) {
            Contraption contraption = holder.etherloom$getContraption();
            if (contraption instanceof ContraptionLawCarrier carrier) {
                return carrier.etherloom$getLawMask(pos);
            }
            return 0;
        }
        return -1;
    }

    static int getUnderfootTraitMask(Entity entity) {
        Level level = entity.level();
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return 0;
        }
        AABB probeBox = entity.getBoundingBox().inflate(0.25, 0.45, 0.25);
        Vec3 basePos = entity.position();
        double halfW = Math.min(0.28, entity.getBbWidth() * 0.35);

        int combined = 0;
        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyLaws()) {
                continue;
            }
            AABB cBounds = ce.getBoundingBox();
            if (cBounds == null || !cBounds.inflate(1.0).intersects(probeBox)) {
                continue;
            }
            int mask = sampleLocalMask(ce, carrier, basePos.x, basePos.y - 0.22, basePos.z);
            if (mask == 0 && halfW > 0.05) {
                mask |= sampleLocalMask(ce, carrier, basePos.x - halfW, basePos.y - 0.22, basePos.z - halfW);
                mask |= sampleLocalMask(ce, carrier, basePos.x + halfW, basePos.y - 0.22, basePos.z - halfW);
                mask |= sampleLocalMask(ce, carrier, basePos.x - halfW, basePos.y - 0.22, basePos.z + halfW);
                mask |= sampleLocalMask(ce, carrier, basePos.x + halfW, basePos.y - 0.22, basePos.z + halfW);
            }
            combined |= mask;
        }
        return combined;
    }

    static boolean isTouchingContraptionTrait(Entity entity, LawTrait trait, double inflateH, double inflateY) {
        Level level = entity.level();
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return false;
        }
        AABB box = entity.getBoundingBox().inflate(inflateH, inflateY, inflateH);
        int bit = trait.bitMask();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyTrait(trait)) {
                continue;
            }
            AABB cBounds = ce.getBoundingBox();
            if (cBounds == null || !cBounds.inflate(1.25).intersects(box)) {
                continue;
            }

            // Transform all 8 AABB corners into contraption local space to cover rotated contraptions accurately
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < 8; i++) {
                double wx = (i & 1) == 0 ? box.minX : box.maxX;
                double wy = (i & 2) == 0 ? box.minY : box.maxY;
                double wz = (i & 4) == 0 ? box.minZ : box.maxZ;
                Vec3 local = ContraptionCollider.worldToLocalPos(new Vec3(wx, wy, wz), ce);
                if (local.x < minX) minX = local.x;
                if (local.y < minY) minY = local.y;
                if (local.z < minZ) minZ = local.z;
                if (local.x > maxX) maxX = local.x;
                if (local.y > maxY) maxY = local.y;
                if (local.z > maxZ) maxZ = local.z;
            }

            int x0 = Mth.floor(minX);
            int y0 = Mth.floor(minY);
            int z0 = Mth.floor(minZ);
            int x1 = Mth.floor(maxX);
            int y1 = Mth.floor(maxY);
            int z1 = Mth.floor(maxZ);

            // Guard against degenerate giant entities
            if ((x1 - x0) > 8 || (y1 - y0) > 8 || (z1 - z0) > 8) {
                continue;
            }

            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        cursor.set(x, y, z);
                        if ((carrier.etherloom$getLawMask(cursor) & bit) != 0) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    static boolean isInContraptionUpdraftColumn(Entity entity) {
        Level level = entity.level();
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return false;
        }
        Vec3 pos = entity.position();
        AABB columnBox = new AABB(pos.x - 0.4, pos.y - 4.5, pos.z - 0.4, pos.x + 0.4, pos.y + 0.2, pos.z + 0.4);
        int bit = LawTrait.UPDRAFT.bitMask();
        BlockPos.MutableBlockPos worldCursor = new BlockPos.MutableBlockPos();

        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyTrait(LawTrait.UPDRAFT)) {
                continue;
            }
            AABB cBounds = ce.getBoundingBox();
            if (cBounds == null || !cBounds.inflate(1.0).intersects(columnBox)) {
                continue;
            }

            for (double dy : UPDRAFT_SAMPLE_DEPTHS) {
                double sy = pos.y - dy;
                worldCursor.set(Mth.floor(pos.x), Mth.floor(sy), Mth.floor(pos.z));
                BlockState worldState = level.getBlockState(worldCursor);
                if (!worldState.getCollisionShape(level, worldCursor).isEmpty()) {
                    break;
                }
                Vec3 local = ContraptionCollider.worldToLocalPos(new Vec3(pos.x, sy, pos.z), ce);
                BlockPos localPos = BlockPos.containing(local);
                if ((carrier.etherloom$getLawMask(localPos) & bit) != 0) {
                    return true;
                }
                StructureBlockInfo info = contraption.getBlocks().get(localPos);
                if (info != null && !info.state().getCollisionShape(contraption.getContraptionWorld(), localPos).isEmpty()) {
                    break;
                }
            }
        }
        return false;
    }

    static boolean isEyeInPhantomContraption(Player player) {
        Level level = player.level();
        Map<Integer, WeakReference<AbstractContraptionEntity>> loaded = ContraptionHandler.loadedContraptions.get(level);
        if (loaded == null || loaded.isEmpty()) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        AABB eyeBox = new AABB(eye, eye).inflate(0.5);
        int bit = LawTrait.PHANTOM.bitMask();

        for (WeakReference<AbstractContraptionEntity> ref : loaded.values()) {
            AbstractContraptionEntity ce = ref.get();
            if (ce == null || !ce.isAliveOrStale()) {
                continue;
            }
            Contraption contraption = ce.getContraption();
            if (!(contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyTrait(LawTrait.PHANTOM)) {
                continue;
            }
            AABB cBounds = ce.getBoundingBox();
            if (cBounds == null || !cBounds.inflate(1.0).intersects(eyeBox)) {
                continue;
            }
            Vec3 local = ContraptionCollider.worldToLocalPos(eye, ce);
            if ((carrier.etherloom$getLawMask(BlockPos.containing(local)) & bit) != 0) {
                return true;
            }
        }
        return false;
    }

    private static int sampleLocalMask(
            AbstractContraptionEntity ce,
            ContraptionLawCarrier carrier,
            double wx,
            double wy,
            double wz
    ) {
        Vec3 local = ContraptionCollider.worldToLocalPos(new Vec3(wx, wy, wz), ce);
        return carrier.etherloom$getLawMask(BlockPos.containing(local));
    }
}
