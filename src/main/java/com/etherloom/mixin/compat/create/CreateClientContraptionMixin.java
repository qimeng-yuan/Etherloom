package com.etherloom.mixin.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.compat.create.ContraptionLawCarrier;
import com.etherloom.modules.weaving.compat.create.VirtualWorldContraptionHolder;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.render.ClientContraption;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Attaches the owning {@link Contraption} to {@link VirtualRenderWorld} before Create populates
 * the render mesh and explicitly queues light checks for woven {@link LawTrait#GLOWING} blocks.
 */
@Mixin(value = ClientContraption.class, remap = false)
public abstract class CreateClientContraptionMixin {

    @Shadow
    @Final
    private VirtualRenderWorld renderLevel;

    @Shadow
    @Final
    private Contraption contraption;

    @Inject(method = "setupRenderLevelAndRenderedBlockEntities", at = @At("HEAD"), remap = false)
    private void etherloom$bindContraptionToRenderWorld(CallbackInfo ci) {
        if ((Object) this.renderLevel instanceof VirtualWorldContraptionHolder holder) {
            holder.etherloom$setContraption(this.contraption);
        }
    }

    @Inject(
            method = "setupRenderLevelAndRenderedBlockEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/foundation/virtualWorld/VirtualRenderWorld;runLightEngine()V",
                    shift = At.Shift.BEFORE
            ),
            remap = false
    )
    private void etherloom$queueGlowingContraptionLights(CallbackInfo ci) {
        if (!(this.contraption instanceof ContraptionLawCarrier carrier) || !carrier.etherloom$hasAnyTrait(LawTrait.GLOWING)) {
            return;
        }
        int glowBit = LawTrait.GLOWING.bitMask();
        for (Map.Entry<BlockPos, Integer> entry : carrier.etherloom$getLawMasks().entrySet()) {
            if ((entry.getValue() & glowBit) != 0) {
                this.renderLevel.getLightEngine().checkBlock(entry.getKey());
            }
        }
    }
}
