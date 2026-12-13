package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Floating 3D renderer for {@link LanternPedestalBlockEntity}:
 * gently hovers and spins the mounted Domain Lantern above the pedestal cradle
 * and illuminates any socketed Pedestal Power Core inside the central chamber.
 */
public class LanternPedestalRenderer implements BlockEntityRenderer<LanternPedestalBlockEntity> {

    private final ItemRenderer itemRenderer;

    public LanternPedestalRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(
            LanternPedestalBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Level level = be.getLevel();
        float time = level != null ? (level.getGameTime() + partialTick) : 0.0f;

        // 1. Socketed Pedestal Power Core floating inside the central stone niche
        ItemStack core = be.getCore();
        if (!core.isEmpty()) {
            poseStack.pushPose();
            float coreBob = (float) Math.sin(time * 0.12f) * 0.025f;
            poseStack.translate(0.5, 0.44 + coreBob, 0.5);
            poseStack.mulPose(Axis.YP.rotationDegrees(-time * 2.4f));
            poseStack.scale(0.42f, 0.42f, 0.42f);
            itemRenderer.renderStatic(
                    core,
                    ItemDisplayContext.FIXED,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    poseStack,
                    bufferSource,
                    level,
                    0
            );
            poseStack.popPose();
        }

        // 2. Mounted Domain Lantern hovering gently above the pedestal cradle
        ItemStack lantern = be.getLantern();
        if (!lantern.isEmpty()) {
            poseStack.pushPose();
            float lanternBob = (float) Math.sin(time * 0.08f) * 0.045f;
            poseStack.translate(0.5, 1.18 + lanternBob, 0.5);
            poseStack.mulPose(Axis.YP.rotationDegrees(time * 1.4f));
            poseStack.scale(0.76f, 0.76f, 0.76f);
            int lanternLight = be.hasMatchingPermanentCore() ? LightTexture.FULL_BRIGHT : packedLight;
            itemRenderer.renderStatic(
                    lantern,
                    ItemDisplayContext.FIXED,
                    lanternLight,
                    OverlayTexture.NO_OVERLAY,
                    poseStack,
                    bufferSource,
                    level,
                    0
            );
            poseStack.popPose();
        }
    }
}
