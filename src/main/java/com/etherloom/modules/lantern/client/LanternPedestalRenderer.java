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
 * renders the socketed Pedestal Power Core hovering &amp; gently spinning inside the central
 * carved chamber. Mounted lanterns themselves are rendered as true static 3D block models
 * via the pedestal's {@code multipart} blockstate.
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
        ItemStack core = be.getCore();
        if (core.isEmpty()) {
            return;
        }
        Level level = be.getLevel();
        float time = level != null ? (level.getGameTime() + partialTick) : 0.0f;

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
}
