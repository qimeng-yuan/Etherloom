package com.etherloom.modules.weaving.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;

/**
 * Safe common (client + dedicated server) soft-compatibility facade for Create 6.0.x.
 * Contains ZERO direct Create or client-only class references.
 */
public final class CreateWeavingCompat {

    private static volatile Boolean loaded;

    private CreateWeavingCompat() {
    }

    public static boolean isLoaded() {
        Boolean cached = loaded;
        if (cached == null) {
            cached = ModList.get().isLoaded("create");
            loaded = cached;
        }
        return cached;
    }

    /**
     * Resolves woven trait bitmask when {@code getter} is a Create {@code ContraptionWorld},
     * {@code VirtualRenderWorld}, or {@code VirtualChunk}.
     *
     * @return non-negative mask if {@code getter} belongs to a Create contraption, or {@code -1} otherwise.
     */
    public static int tryGetContraptionWorldMask(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        if (!isLoaded() || getter == null || pos == null) {
            return -1;
        }
        return CreateWeavingBridge.tryGetContraptionWorldMask(getter, pos);
    }

    /**
     * Returns combined woven trait bitmask of Create contraption block(s) directly underfoot of {@code entity}.
     */
    public static int getUnderfootTraitMask(Entity entity) {
        if (!isLoaded() || entity == null) {
            return 0;
        }
        return CreateWeavingBridge.getUnderfootTraitMask(entity);
    }

    /**
     * Returns true if {@code entity}'s inflated bounding box touches any Create contraption block
     * woven with {@code trait}.
     */
    public static boolean isTouchingContraptionTrait(Entity entity, LawTrait trait, double inflateH, double inflateY) {
        if (!isLoaded() || entity == null) {
            return false;
        }
        return CreateWeavingBridge.isTouchingContraptionTrait(entity, trait, inflateH, inflateY);
    }

    /**
     * Returns true if {@code entity} stands inside an unobstructed 4-block updraft column above
     * an {@link LawTrait#UPDRAFT}-woven block on a live Create contraption.
     */
    public static boolean isInContraptionUpdraftColumn(Entity entity) {
        if (!isLoaded() || entity == null) {
            return false;
        }
        return CreateWeavingBridge.isInContraptionUpdraftColumn(entity);
    }

    /**
     * Returns true if {@code player}'s eye position is currently inside a {@link LawTrait#PHANTOM}-woven
     * block on a live Create contraption.
     */
    public static boolean isEyeInPhantomContraption(Player player) {
        if (!isLoaded() || player == null) {
            return false;
        }
        return CreateWeavingBridge.isEyeInPhantomContraption(player);
    }
}
