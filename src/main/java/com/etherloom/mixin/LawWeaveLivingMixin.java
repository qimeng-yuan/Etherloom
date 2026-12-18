package com.etherloom.mixin;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Enables Spider-Man style wall climbing on any solid or non-solid block woven with {@link LawTrait#CLIMBABLE}.
 */
@Mixin(LivingEntity.class)
public abstract class LawWeaveLivingMixin {

    @Shadow
    private Optional<BlockPos> lastClimbablePos;

    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void etherloom$climbableWallCheck(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.isSpectator()) {
            return;
        }
        Level level = self.level();
        AABB box = self.getBoundingBox().inflate(0.12, 0.0, 0.12);
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY);
        int maxY = Mth.floor(box.maxY - 0.15);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (LawWeaveManager.hasTrait(level, cursor, LawTrait.CLIMBABLE)) {
                        this.lastClimbablePos = Optional.of(cursor.immutable());
                        cir.setReturnValue(true);
                        return;
                    }
                }
            }
        }
        if (CreateWeavingCompat.isLoaded()
                && CreateWeavingCompat.isTouchingContraptionTrait(self, LawTrait.CLIMBABLE, 0.16, -0.05)) {
            this.lastClimbablePos = Optional.of(self.blockPosition());
            cir.setReturnValue(true);
        }
    }
}
