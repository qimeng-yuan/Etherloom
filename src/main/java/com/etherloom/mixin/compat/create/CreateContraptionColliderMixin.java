package com.etherloom.mixin.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.compat.create.ContraptionLawCarrier;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionCollider;
import com.simibubi.create.foundation.collision.CollisionList;
import com.simibubi.create.foundation.collision.Matrix3d;
import com.simibubi.create.foundation.utility.BlockHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Integrates live woven Block Laws directly into Create's OBB {@link ContraptionCollider}:
 * <ul>
 *   <li>{@link LawTrait#PHANTOM}: Sneaking players phase cleanly through phantom-woven contraption blocks
 *       while colliding solidly with all other blocks on the same contraption.</li>
 *   <li>{@link LawTrait#BOUNCY}: 3D oriented-normal elastic rebound &amp; fall-damage negation.</li>
 *   <li>{@link LawTrait#CUSHION}: Zero fall damage with wool-cushion sound on landing.</li>
 *   <li>{@link LawTrait#CLIMBABLE}: Native contraption climb response on woven blocks.</li>
 * </ul>
 */
@Mixin(value = ContraptionCollider.class, remap = false)
public abstract class CreateContraptionColliderMixin {

    @Unique
    private static final ThreadLocal<Contraption> ETHERLOOM$CONTRAPTION = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<Entity> ETHERLOOM$ENTITY = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<BlockPos> ETHERLOOM$ENTITY_LOCAL_POS = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<BlockPos> ETHERLOOM$COLLISION_LOCAL_POS = new ThreadLocal<>();

    @Inject(method = "collideEntities", at = @At("HEAD"), remap = false)
    private static void etherloom$beginCollideEntities(AbstractContraptionEntity contraptionEntity, CallbackInfo ci) {
        ETHERLOOM$CONTRAPTION.set(contraptionEntity.getContraption());
    }

    @Inject(method = "collideEntities", at = @At("RETURN"), remap = false)
    private static void etherloom$endCollideEntities(AbstractContraptionEntity contraptionEntity, CallbackInfo ci) {
        ETHERLOOM$CONTRAPTION.remove();
        ETHERLOOM$ENTITY.remove();
        ETHERLOOM$ENTITY_LOCAL_POS.remove();
        ETHERLOOM$COLLISION_LOCAL_POS.remove();
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/content/contraptions/ContraptionCollider;getWorldToLocalTranslation(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lcom/simibubi/create/foundation/collision/Matrix3d;F)Lnet/minecraft/world/phys/Vec3;"
            ),
            remap = false
    )
    private static Vec3 etherloom$captureCurrentEntity(
            Entity entity,
            Vec3 anchorVec,
            Matrix3d rotationMatrix,
            float yawOffset
    ) {
        ETHERLOOM$ENTITY.set(entity);
        ETHERLOOM$ENTITY_LOCAL_POS.set(null);
        ETHERLOOM$COLLISION_LOCAL_POS.set(null);
        return ContraptionCollider.getWorldToLocalTranslation(entity, anchorVec, rotationMatrix, yawOffset);
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/content/contraptions/Contraption;getSimplifiedEntityColliders()Lcom/simibubi/create/foundation/collision/CollisionList;"
            ),
            remap = false
    )
    private static CollisionList etherloom$bypassCacheForSneakingPhantom(Contraption contraption) {
        Entity entity = ETHERLOOM$ENTITY.get();
        if (entity instanceof Player player
                && player.isShiftKeyDown()
                && contraption instanceof ContraptionLawCarrier carrier
                && carrier.etherloom$hasAnyTrait(LawTrait.PHANTOM)) {
            return null;
        }
        return contraption.getSimplifiedEntityColliders();
    }

    @Redirect(
            method = "getPotentiallyCollidedShapes",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
            ),
            remap = false
    )
    private static VoxelShape etherloom$skipPhantomBlockCollision(
            BlockState state,
            BlockGetter world,
            BlockPos localPos,
            Level outerWorld,
            Contraption contraption,
            AABB localBB,
            net.minecraft.world.phys.shapes.Shapes.DoubleLineConsumer out
    ) {
        Entity entity = ETHERLOOM$ENTITY.get();
        if (entity instanceof Player player
                && player.isShiftKeyDown()
                && contraption instanceof ContraptionLawCarrier carrier
                && (carrier.etherloom$getLawMask(localPos) & LawTrait.PHANTOM.bitMask()) != 0) {
            return Shapes.empty();
        }
        return state.getCollisionShape(world, localPos);
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;toLocalVector(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0
            ),
            remap = false
    )
    private static Vec3 etherloom$captureEntityLocalPos(
            AbstractContraptionEntity entity,
            Vec3 worldVec,
            float partialTicks
    ) {
        Vec3 local = entity.toLocalVector(worldVec, partialTicks);
        ETHERLOOM$ENTITY_LOCAL_POS.set(BlockPos.containing(local));
        return local;
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;toLocalVector(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 1
            ),
            remap = false
    )
    private static Vec3 etherloom$captureCollisionLocalPos(
            AbstractContraptionEntity entity,
            Vec3 worldVec,
            float partialTicks
    ) {
        Vec3 local = entity.toLocalVector(worldVec, partialTicks);
        ETHERLOOM$COLLISION_LOCAL_POS.set(BlockPos.containing(local));
        return local;
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"
            ),
            remap = false
    )
    private static boolean etherloom$wovenClimbableOnContraption(BlockState state, TagKey<Block> tag) {
        if (state.is(tag)) {
            return true;
        }
        if (tag == BlockTags.CLIMBABLE) {
            Contraption contraption = ETHERLOOM$CONTRAPTION.get();
            BlockPos localPos = ETHERLOOM$ENTITY_LOCAL_POS.get();
            if (contraption instanceof ContraptionLawCarrier carrier && localPos != null) {
                return (carrier.etherloom$getLawMask(localPos) & LawTrait.CLIMBABLE.bitMask()) != 0;
            }
        }
        return false;
    }

    @Redirect(
            method = "collideEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/foundation/utility/BlockHelper;getBounceMultiplier(Lnet/minecraft/world/level/block/Block;)D"
            ),
            remap = false
    )
    private static double etherloom$wovenBouncyAndCushionOnContraption(Block block) {
        double base = BlockHelper.getBounceMultiplier(block);
        Contraption contraption = ETHERLOOM$CONTRAPTION.get();
        BlockPos localPos = ETHERLOOM$COLLISION_LOCAL_POS.get();
        if (contraption instanceof ContraptionLawCarrier carrier && localPos != null) {
            int mask = carrier.etherloom$getLawMask(localPos);
            if ((mask & LawTrait.BOUNCY.bitMask()) != 0) {
                Entity entity = ETHERLOOM$ENTITY.get();
                if (entity != null && !entity.isSuppressingBounce()) {
                    entity.fallDistance = 0.0F;
                }
                return Math.max(base, 0.9D);
            }
            if ((mask & LawTrait.CUSHION.bitMask()) != 0) {
                Entity entity = ETHERLOOM$ENTITY.get();
                if (entity != null && entity.fallDistance > 0.0F) {
                    float prevFall = entity.fallDistance;
                    entity.fallDistance = 0.0F;
                    if (!entity.level().isClientSide() && prevFall > 4.0F) {
                        entity.playSound(SoundEvents.WOOL_FALL, 0.7F, 0.95F);
                    }
                }
            }
        }
        return base;
    }
}
