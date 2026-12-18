package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
 *   <li>{@link LawTrait#CUSHION}: Full fall damage absorption without bouncing.</li>
 *   <li>{@link LawTrait#SPEEDY}: +50% block movement speed boost.</li>
 *   <li>{@link LawTrait#STICKY}: Honey-style slowdown underfoot &amp; safe wall-sliding on vertical sides.</li>
 *   <li>{@link LawTrait#THORNS}: Periodic cactus-style contact damage on non-sneaking living entities
 *       (never destroys dropped item entities).</li>
 *   <li>{@link LawTrait#PHANTOM}: Suppresses in-wall suffocation while a player phases inside a woven block.</li>
 *   <li>{@link LawTrait#UPDRAFT}: Seamless rising wind column up to 5 blocks above woven floor blocks.</li>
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
    public abstract boolean onGround();

    @Shadow
    public abstract boolean isShiftKeyDown();

    @Shadow
    public abstract boolean isSuppressingBounce();

    @Shadow
    public abstract BlockPos getOnPosLegacy();

    @Shadow
    public abstract BlockPos getBlockPosBelowThatAffectsMyMovement();

    @Shadow
    public abstract BlockPos blockPosition();

    @Shadow
    public abstract double getX();

    @Shadow
    public abstract double getY();

    @Shadow
    public abstract double getZ();

    @Shadow
    public abstract void resetFallDistance();

    @Shadow
    public abstract boolean causeFallDamage(float fallDistance, float multiplier, net.minecraft.world.damagesource.DamageSource source);

    @Shadow
    public abstract AABB getBoundingBox();

    @Shadow
    public abstract void playSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch);

    @Inject(method = "checkFallDamage", at = @At("HEAD"), cancellable = true)
    private void etherloom$cushionAndBouncyFallDamage(double y, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (!onGround || this.fallDistance <= 0.0F) {
            return;
        }
        int mask = LawWeaveManager.getMask(this.level(), pos);
        if (mask == 0) {
            return;
        }
        boolean cushion = (mask & LawTrait.CUSHION.bitMask()) != 0;
        boolean bouncy = (mask & LawTrait.BOUNCY.bitMask()) != 0 && !this.isSuppressingBounce();
        if (cushion || bouncy) {
            float prevFall = this.fallDistance;
            this.causeFallDamage(prevFall, 0.0F, this.level().damageSources().fall());
            this.resetFallDistance();
            if (cushion && !bouncy && !this.level().isClientSide() && prevFall > 4.0F) {
                this.playSound(SoundEvents.WOOL_FALL, 0.7F, 0.95F);
            }
            ci.cancel();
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

    @Inject(method = "getBlockSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void etherloom$applySpeedyAndStickyFactor(CallbackInfoReturnable<Float> cir) {
        BlockPos pos = this.getBlockPosBelowThatAffectsMyMovement();
        int mask = LawWeaveManager.getMask(this.level(), pos);
        if (CreateWeavingCompat.isLoaded()) {
            mask |= CreateWeavingCompat.getUnderfootTraitMask((Entity) (Object) this);
        }
        if (mask == 0) {
            return;
        }
        if ((mask & LawTrait.SPEEDY.bitMask()) != 0) {
            cir.setReturnValue(Math.max(cir.getReturnValueF(), 1.38F));
        } else if ((mask & LawTrait.STICKY.bitMask()) != 0) {
            cir.setReturnValue(Math.min(cir.getReturnValueF(), 0.45F));
        }
    }

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void etherloom$phantomNoSuffocation(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player) {
            BlockPos eyePos = BlockPos.containing(player.getEyePosition());
            if (LawWeaveManager.hasTrait(player.level(), eyePos, LawTrait.PHANTOM)
                    || (CreateWeavingCompat.isLoaded() && CreateWeavingCompat.isEyeInPhantomContraption(player))) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "baseTick", at = @At("TAIL"))
    private void etherloom$wovenEntityTick(CallbackInfo ci) {
        if (!((Object) this instanceof LivingEntity living) || !living.isAlive()) {
            return;
        }
        Level lvl = this.level();

        // 1. STICKY wall-slide (both client & server for smooth player motion)
        if (!this.onGround() && this.getDeltaMovement().y < -0.08 && etherloom$isTouchingSideTrait(lvl, LawTrait.STICKY)) {
            Vec3 vel = this.getDeltaMovement();
            double nextY = Math.max(vel.y, -0.06);
            this.setDeltaMovement(vel.x * 0.85, nextY, vel.z * 0.85);
            this.resetFallDistance();
            if (!lvl.isClientSide() && (this.tickCount % 12) == 0) {
                this.playSound(SoundEvents.HONEY_BLOCK_SLIDE, 0.4F, 1.05F);
            }
        }

        // 2. UPDRAFT invisible wind elevator (up to 4 blocks above a woven floor block)
        if (!this.isShiftKeyDown() && !(living instanceof Player p && (p.isSpectator() || p.getAbilities().flying))) {
            if (etherloom$isInUpdraftColumn(lvl)) {
                Vec3 vel = this.getDeltaMovement();
                double targetVy = Math.min(0.32, Math.max(vel.y + 0.075, 0.20));
                this.setDeltaMovement(vel.x, targetVy, vel.z);
                this.resetFallDistance();
                if (lvl.isClientSide() && (this.tickCount % 4) == 0) {
                    lvl.addParticle(
                            ParticleTypes.CLOUD,
                            this.getX() + (lvl.random.nextDouble() - 0.5) * 0.6,
                            this.getY() + 0.1,
                            this.getZ() + (lvl.random.nextDouble() - 0.5) * 0.6,
                            0.0, 0.14, 0.0
                    );
                }
            }
        }

        // 3. THORNS server-side contact damage every 10 ticks
        if (lvl.isClientSide() || (this.tickCount % 10) != 0) {
            return;
        }
        if (living instanceof Player player) {
            if (player.isCreative() || player.isSpectator() || player.isShiftKeyDown()) {
                return;
            }
        }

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
                        living.hurt(lvl.damageSources().cactus(), 1.5F);
                        return;
                    }
                }
            }
        }
        if (CreateWeavingCompat.isLoaded()
                && CreateWeavingCompat.isTouchingContraptionTrait(living, LawTrait.THORNS, 0.12, 0.05)) {
            living.hurt(lvl.damageSources().cactus(), 1.5F);
        }
    }

    @Unique
    private boolean etherloom$isTouchingSideTrait(Level lvl, LawTrait trait) {
        AABB box = this.getBoundingBox().inflate(0.08, 0.0, 0.08);
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY + 0.1);
        int maxY = Mth.floor(box.maxY - 0.1);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (LawWeaveManager.hasTrait(lvl, cursor, trait)) {
                        return true;
                    }
                }
            }
        }
        return CreateWeavingCompat.isLoaded()
                && CreateWeavingCompat.isTouchingContraptionTrait((Entity) (Object) this, trait, 0.14, -0.05);
    }

    @Unique
    private boolean etherloom$isInUpdraftColumn(Level lvl) {
        BlockPos feet = this.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= 4; dy++) {
            cursor.set(feet.getX(), feet.getY() - dy, feet.getZ());
            if (LawWeaveManager.hasTrait(lvl, cursor, LawTrait.UPDRAFT)) {
                return true;
            }
            BlockState state = lvl.getBlockState(cursor);
            if (!state.getCollisionShape(lvl, cursor).isEmpty()) {
                break; // Blocked for world column; still allow elevated contraption updrafts above solid ground
            }
        }
        return CreateWeavingCompat.isLoaded()
                && CreateWeavingCompat.isInContraptionUpdraftColumn((Entity) (Object) this);
    }
}
