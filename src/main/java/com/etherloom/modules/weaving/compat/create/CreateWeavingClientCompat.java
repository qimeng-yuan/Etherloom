package com.etherloom.modules.weaving.compat.create;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Client-only soft-compatibility facade for rendering live woven overlays on Create contraptions.
 * Contains ZERO direct Create class references so it is safe to reference from client renderers
 * whether or not Create is installed.
 */
public final class CreateWeavingClientCompat {

    private CreateWeavingClientCompat() {
    }

    public static boolean hasVisibleContraptionOverlays(Level level, Vec3 camPos, double maxDistSq) {
        if (!CreateWeavingCompat.isLoaded() || level == null) {
            return false;
        }
        return CreateWeavingClientBridge.hasVisibleContraptionOverlays(level, camPos, maxDistSq);
    }

    public static boolean emitContraptionOverlayFaces(
            Level level,
            BufferBuilder faceBuf,
            Vec3 camPos,
            float partialTicks,
            double maxDistSq
    ) {
        if (!CreateWeavingCompat.isLoaded() || level == null) {
            return false;
        }
        return CreateWeavingClientBridge.emitContraptionOverlayFaces(level, faceBuf, camPos, partialTicks, maxDistSq);
    }

    public static void emitContraptionOverlayLines(
            Level level,
            BufferBuilder lineBuf,
            Vec3 camPos,
            float partialTicks,
            double maxDistSq
    ) {
        if (!CreateWeavingCompat.isLoaded() || level == null) {
            return;
        }
        CreateWeavingClientBridge.emitContraptionOverlayLines(level, lineBuf, camPos, partialTicks, maxDistSq);
    }
}
