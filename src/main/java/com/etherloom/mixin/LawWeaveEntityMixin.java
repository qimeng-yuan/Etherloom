package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Handles entity-side woven Block Laws:
 * <ul>
 *   <li>{@link LawTrait#BOUNCY}: Fall damage negation and elastic upward rebound on landing.</li>
 *   <li>{@link LawTrait#THORNS}: Periodic cactus-style contact damage on non-sneaking living entities
 *       (never destroys dropped item entities).</li>
 *   <li>{@link LawTrait#PHANTOM}: Suppresses in-wall suffocation while a player phases inside a woven block.</li>
 * </ul>
 */
@Mixin(Entity.class)
public abstract class LawWeaveEntityMixin {

    @Unique
    private double etherloom$preBounceVy;

    @Shadow
    public float fallDistance;

    @Shadow
    public int tickCount;

    @Shadow
    public abstract Level level();

    @Shadow
    public abstract Vec3 getDeltaMovement();

    @Shadow
    public abstract void setDeltaMovement(double x, double y, double z);

    @Shadow
    public abstract boolean isSuppressingBounce();

    @Shadow
    public abstract BlockPos getOnPosLegacy();

    @Shadow
    public abstract void resetFallDistance();

    @Shadow
    public abstract boolean causeFallDamage(float fallDistance, float multiplier, net.minecraft.world.damagesource.DamageSource source);

    @Shadow
    public abstract AABB getBoundingBox();

    @Shadow
    public abstract void playSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch);

    @Inject(method = "checkFallDamage", at = @At("HEAD"), cancellable = true)
    private void etherloom$bouncyNegateFallDamage(double y, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (onGround && this.fallDistance > 0.0F && !this.isSuppressingBounce()) {
            if (LawWeaveManager.hasTrait(this.level(), pos, LawTrait.BOUNCY)) {
                this.causeFallDamage(this.fallDistance, 0.0F, this.level().damageSources().fall());
                this.resetFallDistance();
                ci.cancel();
            }
        }
    }

    @Inject(
            method = "move",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;updateEntityAfterFallOn(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void etherloom$capturePreBounceVy(MoverType type, Vec3 movement, CallbackInfo ci) {
        this.etherloom$preBounceVy = this.getDeltaMovement().y;
    }

    @Inject(
            method = "move",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;updateEntityAfterFallOn(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void etherloom$applyBouncyRebound(MoverType type, Vec3 movement, CallbackInfo ci) {
        if (this.isSuppressingBounce() || this.etherloom$preBounceVy >= -0.08) {
            return;
        }
        Level lvl = this.level();
        BlockPos onPos = this.getOnPosLegacy();
        BlockState state = lvl.getBlockState(onPos);
        if (state.getBlock() instanceof SlimeBlock) {
            return;
        }
        if (LawWeaveManager.hasTrait(lvl, onPos, LawTrait.BOUNCY)) {
            Vec3 cur = this.getDeltaMovement();
            double mult = ((Object) this instanceof LivingEntity) ? 1.0 : 0.8;
            this.setDeltaMovement(cur.x, -this.etherloom$preBounceVy * mult, cur.z);
            if (!lvl.isClientSide() && this.etherloom$preBounceVy < -0.32) {
                this.playSound(SoundEvents.SLIME_BLOCK_FALL, 0.5F, 1.15F);
            }
        }
    }

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void etherloom$phantomNoSuffocation(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player) {
            BlockPos eyePos = BlockPos.containing(player.getEyePosition());
            if (LawWeaveManager.hasTrait(player.level(), eyePos, LawTrait.PHANTOM)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "baseTick", at = @At("TAIL"))
    private void etherloom$thornsContactTick(CallbackInfo ci) {
        if ((this.tickCount % 10) != 0) {
            return;
        }
        if (!((Object) this instanceof LivingEntity living)) {
            return;
        }
        Level lvl = this.level();
        if (lvl.isClientSide() || !living.isAlive()) {
            return;
        }
        if (living instanceof Player player) {
            if (player.isCreative() || player.isSpectator() || player.isShiftKeyDown()) {
                return;
            }
        }

        // Check block underfoot and blocks brushing the entity's bounding box
        AABB box = this.getBoundingBox().inflate(0.05, 0.03, 0.05);
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY);
        int maxY = Mth.floor(box.maxY);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (LawWeaveManager.hasTrait(lvl, cursor, LawTrait.THORNS)) {
                        living.hurt(lvl.damageSources().cactus(), 2.0F);
                        return;
                    }
                }
            }
        }
    }
}
