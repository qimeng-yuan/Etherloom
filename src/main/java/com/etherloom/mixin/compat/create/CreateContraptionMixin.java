package com.etherloom.mixin.compat.create;

import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.compat.create.ContraptionLawCarrier;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Binds woven Block Laws to Create {@link Contraption} blocks across assembly, NBT save/load,
 * client spawn sync (including wrenched Minecart Contraptions), and disassembly with full
 * translation/rotation/mirror transforms.
 */
@Mixin(value = Contraption.class, remap = false)
public abstract class CreateContraptionMixin implements ContraptionLawCarrier {

    @Unique
    private static final String ETHERLOOM$NBT_LAWS_KEY = "EtherloomLaws";

    @Shadow
    public BlockPos anchor;

    @Shadow
    protected Map<BlockPos, StructureBlockInfo> blocks;

    @Shadow
    public abstract void resetClientContraption();

    @Unique
    private final Map<BlockPos, Integer> etherloom$wovenMasks = new HashMap<>();

    @Unique
    private final Map<BlockPos, UUID> etherloom$veilOwners = new HashMap<>();

    @Unique
    private int etherloom$aggregateMask = 0;

    @Unique
    private boolean etherloom$lawsRestored = false;

    @Override
    public int etherloom$getLawMask(BlockPos localPos) {
        if (localPos == null || this.etherloom$wovenMasks.isEmpty()) {
            return 0;
        }
        return this.etherloom$wovenMasks.getOrDefault(localPos, 0);
    }

    @Override
    public void etherloom$setLawMask(BlockPos localPos, int mask) {
        if (localPos == null) {
            return;
        }
        BlockPos key = localPos.immutable();
        if (mask == 0) {
            this.etherloom$veilOwners.remove(key);
            if (this.etherloom$wovenMasks.remove(key) != null) {
                etherloom$recomputeAggregate();
            }
        } else {
            this.etherloom$wovenMasks.put(key, mask);
            this.etherloom$aggregateMask |= mask;
        }
    }

    @Override
    @Nullable
    public UUID etherloom$getVeilOwner(BlockPos localPos) {
        if (localPos == null || this.etherloom$veilOwners.isEmpty()) {
            return null;
        }
        return this.etherloom$veilOwners.get(localPos);
    }

    @Override
    public void etherloom$setVeilOwner(BlockPos localPos, @Nullable UUID veilOwner) {
        if (localPos == null) {
            return;
        }
        BlockPos key = localPos.immutable();
        if (veilOwner == null || !this.etherloom$wovenMasks.containsKey(key)) {
            this.etherloom$veilOwners.remove(key);
        } else {
            this.etherloom$veilOwners.put(key, veilOwner);
        }
    }

    @Override
    public Map<BlockPos, Integer> etherloom$getLawMasks() {
        return Collections.unmodifiableMap(this.etherloom$wovenMasks);
    }

    @Override
    public boolean etherloom$hasAnyLaws() {
        return !this.etherloom$wovenMasks.isEmpty();
    }

    @Override
    public boolean etherloom$hasAnyTrait(LawTrait trait) {
        return (this.etherloom$aggregateMask & trait.bitMask()) != 0;
    }

    @Unique
    private void etherloom$recomputeAggregate() {
        int agg = 0;
        for (int m : this.etherloom$wovenMasks.values()) {
            agg |= m;
        }
        this.etherloom$aggregateMask = agg;
    }

    @Redirect(
            method = "removeBlocksFromWorld",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;removeBlockEntity(Lnet/minecraft/core/BlockPos;)V"
            ),
            remap = false
    )
    private void etherloom$detachLawIntoContraption(Level world, BlockPos worldPos, Level outerWorld, BlockPos offset) {
        if (world instanceof ServerLevel serverLevel && this.anchor != null) {
            BlockPos localPos = worldPos.subtract(offset).subtract(this.anchor);
            if (this.blocks.containsKey(localPos)) {
                LawWeaveManager.DetachedLaw detached = LawWeaveManager.detachLaw(serverLevel, worldPos);
                if (!detached.isEmpty()) {
                    this.etherloom$setLawMask(localPos, detached.mask());
                    if (detached.veilOwner() != null) {
                        this.etherloom$setVeilOwner(localPos, detached.veilOwner());
                    }
                }
            }
        }
        world.removeBlockEntity(worldPos);
    }

    @Inject(method = "addBlocksToWorld", at = @At("TAIL"), remap = false)
    private void etherloom$restoreLawsAfterDisassembly(Level world, StructureTransform transform, CallbackInfo ci) {
        if (this.etherloom$lawsRestored || !(world instanceof ServerLevel serverLevel) || this.etherloom$wovenMasks.isEmpty()) {
            return;
        }
        this.etherloom$lawsRestored = true;
        for (Map.Entry<BlockPos, Integer> entry : this.etherloom$wovenMasks.entrySet()) {
            int mask = entry.getValue();
            if (mask == 0) {
                continue;
            }
            BlockPos localPos = entry.getKey();
            StructureBlockInfo info = this.blocks.get(localPos);
            if (info == null) {
                continue;
            }
            BlockPos targetPos = transform.apply(localPos);
            BlockState placed = serverLevel.getBlockState(targetPos);
            BlockState expected = transform.apply(info.state());
            boolean placedMatches = !placed.isAir()
                    && (placed.is(expected.getBlock()) || expected.getBlock() instanceof ShaftBlock);
            UUID veilOwner = this.etherloom$veilOwners.get(localPos);
            if (placedMatches) {
                LawWeaveManager.attachLaw(serverLevel, targetPos, mask, veilOwner);
            } else {
                LawWeaveManager.popDetachedResources(serverLevel, targetPos, mask, veilOwner);
            }
        }
    }

    @Inject(method = "writeNBT", at = @At("RETURN"), remap = false)
    private void etherloom$writeLawsToNBT(
            HolderLookup.Provider registries,
            boolean spawnPacket,
            CallbackInfoReturnable<CompoundTag> cir
    ) {
        if (this.etherloom$wovenMasks.isEmpty()) {
            return;
        }
        CompoundTag nbt = cir.getReturnValue();
        if (nbt == null) {
            return;
        }
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Integer> entry : this.etherloom$wovenMasks.entrySet()) {
            int mask = entry.getValue();
            if (mask == 0) {
                continue;
            }
            CompoundTag item = new CompoundTag();
            item.putLong("P", entry.getKey().asLong());
            item.putInt("M", mask);
            UUID veil = this.etherloom$veilOwners.get(entry.getKey());
            if (veil != null) {
                item.putUUID("V", veil);
            }
            list.add(item);
        }
        if (!list.isEmpty()) {
            nbt.put(ETHERLOOM$NBT_LAWS_KEY, list);
        }
    }

    @Inject(method = "readNBT", at = @At("TAIL"), remap = false)
    private void etherloom$readLawsFromNBT(Level world, CompoundTag nbt, boolean spawnData, CallbackInfo ci) {
        this.etherloom$wovenMasks.clear();
        this.etherloom$veilOwners.clear();
        this.etherloom$aggregateMask = 0;
        this.etherloom$lawsRestored = false;
        if (nbt == null || !nbt.contains(ETHERLOOM$NBT_LAWS_KEY, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = nbt.getList(ETHERLOOM$NBT_LAWS_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            int mask = item.getInt("M");
            if (mask != 0) {
                BlockPos pos = BlockPos.of(item.getLong("P"));
                this.etherloom$wovenMasks.put(pos, mask);
                this.etherloom$aggregateMask |= mask;
                if (item.hasUUID("V")) {
                    this.etherloom$veilOwners.put(pos, item.getUUID("V"));
                }
            }
        }
        if (!this.etherloom$wovenMasks.isEmpty()) {
            this.resetClientContraption();
        }
    }
}
