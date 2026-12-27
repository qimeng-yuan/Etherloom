package com.etherloom.mixin;

import com.etherloom.modules.weaving.EmeraldFishingRodItem;
import com.etherloom.modules.weaving.WeavingItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the Emerald Fishing Rod's bonuses to its bobber:
 * <ul>
 *   <li>-20% wait time (both lure countdown and approach countdown)</li>
 *   <li>+20% chance to upgrade non-treasure catches into rare fishing treasure</li>
 * </ul>
 */
@Mixin(FishingHook.class)
public abstract class EmeraldFishingRodHookMixin {

    @Shadow
    private int nibble;

    @Shadow
    private int timeUntilLured;

    @Shadow
    private int timeUntilHooked;

    @Unique
    private boolean etherloom$wasRollingLure;

    @Unique
    private boolean etherloom$wasRollingApproach;

    @Inject(method = "catchingFish", at = @At("HEAD"))
    private void etherloom$captureWaitStateBeforeTick(BlockPos pos, CallbackInfo ci) {
        this.etherloom$wasRollingLure = this.nibble <= 0 && this.timeUntilHooked <= 0 && this.timeUntilLured <= 0;
        this.etherloom$wasRollingApproach = this.nibble <= 0 && this.timeUntilHooked <= 0 && this.timeUntilLured > 0;
    }

    @Inject(method = "catchingFish", at = @At("TAIL"))
    private void etherloom$reduceWaitTimeByTwentyPercent(BlockPos pos, CallbackInfo ci) {
        if (!etherloom$isEmeraldRodHook()) {
            return;
        }
        if (this.etherloom$wasRollingLure && this.timeUntilLured > 1) {
            this.timeUntilLured = Math.max(1, Mth.floor(this.timeUntilLured * 0.8F));
        } else if (this.etherloom$wasRollingApproach && this.timeUntilHooked > 1) {
            this.timeUntilHooked = Math.max(1, Mth.floor(this.timeUntilHooked * 0.8F));
        }
    }

    @Redirect(
            method = "retrieve",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"
            )
    )
    private ObjectArrayList<ItemStack> etherloom$boostRareFishingLoot(
            LootTable lootTable,
            LootParams lootParams,
            ItemStack rodStack
    ) {
        ObjectArrayList<ItemStack> drops = lootTable.getRandomItems(lootParams);
        FishingHook self = (FishingHook) (Object) this;
        boolean isEmeraldRod = rodStack.is(WeavingItems.EMERALD_FISHING_ROD.get()) || etherloom$isEmeraldRodHook();
        if (isEmeraldRod
                && !etherloom$isAlreadyRareCatch(drops)
                && self.level().getRandom().nextFloat() < 0.20F
                && self.level() instanceof ServerLevel serverLevel) {
            LootTable treasureTable = serverLevel.getServer()
                    .reloadableRegistries()
                    .getLootTable(BuiltInLootTables.FISHING_TREASURE);
            ObjectArrayList<ItemStack> treasure = treasureTable.getRandomItems(lootParams);
            if (!treasure.isEmpty()) {
                serverLevel.sendParticles(
                        ParticleTypes.HAPPY_VILLAGER,
                        self.getX(),
                        self.getY() + 0.35,
                        self.getZ(),
                        8,
                        0.25,
                        0.2,
                        0.25,
                        0.04
                );
                return treasure;
            }
        }
        return drops;
    }

    @Unique
    private boolean etherloom$isEmeraldRodHook() {
        FishingHook self = (FishingHook) (Object) this;
        if (self.getPersistentData().getBoolean(EmeraldFishingRodItem.EMERALD_ROD_HOOK_TAG)) {
            return true;
        }
        Player owner = self.getPlayerOwner();
        return owner != null && (owner.getMainHandItem().is(WeavingItems.EMERALD_FISHING_ROD.get())
                || owner.getOffhandItem().is(WeavingItems.EMERALD_FISHING_ROD.get()));
    }

    @Unique
    private static boolean etherloom$isAlreadyRareCatch(ObjectArrayList<ItemStack> drops) {
        for (ItemStack stack : drops) {
            if (stack.is(Items.ENCHANTED_BOOK)
                    || stack.is(Items.NAME_TAG)
                    || stack.is(Items.SADDLE)
                    || stack.is(Items.NAUTILUS_SHELL)
                    || stack.isEnchanted()) {
                return true;
            }
        }
        return false;
    }
}
