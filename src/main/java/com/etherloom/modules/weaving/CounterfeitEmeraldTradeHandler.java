package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Handles counterfeit emerald trade detection (3% chance per completed trade) and persistent
 * price doubling (×2 per discovery, capped at max stack size) for Villagers and other Merchants.
 */
public final class CounterfeitEmeraldTradeHandler {

    public static final float DETECTION_CHANCE = 0.03F;
    private static final String CAUGHT_MAP_TAG = "EtherloomFakeEmeraldCaught";

    private CounterfeitEmeraldTradeHandler() {
    }

    public static void onTradeCompletedWithFakeEmerald(
            Player player,
            Merchant merchant,
            MerchantOffer completedOffer,
            MerchantContainer slots
    ) {
        if (!(player instanceof ServerPlayer serverPlayer) || merchant.isClientSide()) {
            return;
        }
        if (serverPlayer.getRandom().nextFloat() >= DETECTION_CHANCE) {
            return;
        }

        if (merchant instanceof Villager villager) {
            incrementCaughtCount(villager, serverPlayer);
            if (villager instanceof VillagerPriceRefreshBridge bridge) {
                bridge.etherloom$refreshPricesAndSync(serverPlayer);
            }
        } else {
            if (merchant instanceof AbstractVillager abstractVillager) {
                incrementCaughtCount(abstractVillager, serverPlayer);
            }
            for (MerchantOffer offer : merchant.getOffers()) {
                applyMultiplierToOffer(offer, 1);
            }
            if (!merchant.getOffers().isEmpty()) {
                serverPlayer.sendMerchantOffers(
                        serverPlayer.containerMenu.containerId,
                        merchant.getOffers(),
                        1,
                        merchant.getVillagerXp(),
                        merchant.showProgressBar(),
                        merchant.canRestock()
                );
            }
        }

        // Re-evaluate output slot immediately against the updated doubled price (handles Shift-click cleanly)
        slots.updateSellItem();

        if (merchant instanceof Entity entity && entity.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(
                    null,
                    entity.getX(),
                    entity.getY(),
                    entity.getZ(),
                    SoundEvents.VILLAGER_NO,
                    SoundSource.NEUTRAL,
                    1.0F,
                    1.0F
            );
            // EntityEvent 13 spawns vanilla angry villager storm particles
            serverLevel.broadcastEntityEvent(entity, (byte) 13);
        } else {
            serverPlayer.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
        }

        serverPlayer.displayClientMessage(
                Component.translatable("message.etherloom.weaving.fake_emerald_caught")
                        .withStyle(ChatFormatting.RED),
                true
        );
    }

    /**
     * Called at the tail of {@link Villager#updateSpecialPrices(Player)} so counterfeit penalties
     * persist cleanly across closing/reopening the trading screen and world reloads.
     */
    public static void applyPersistentPricePenalty(Villager villager, Player player) {
        if (player == null) {
            return;
        }
        int caughtCount = getCaughtCount(villager, player);
        if (caughtCount <= 0) {
            return;
        }
        for (MerchantOffer offer : villager.getOffers()) {
            applyMultiplierToOffer(offer, caughtCount);
        }
    }

    private static void applyMultiplierToOffer(MerchantOffer offer, int caughtCount) {
        ItemCost baseCostA = offer.getItemCostA();
        int baseCount = baseCostA.count();
        int maxStack = Math.max(1, baseCostA.itemStack().getMaxStackSize());
        int demandBonus = Math.max(0, Mth.floor((float) (baseCount * offer.getDemand()) * offer.getPriceMultiplier()));
        int currentEffective = Math.max(1, offer.getCostA().getCount());
        int multiplier = 1 << Math.min(caughtCount, 6);
        int targetCost = Math.min(maxStack, currentEffective * multiplier);
        int newSpecialDiff = targetCost - (baseCount + demandBonus);
        offer.setSpecialPriceDiff(newSpecialDiff);
    }

    private static int getCaughtCount(AbstractVillager villager, Player player) {
        CompoundTag data = villager.getPersistentData();
        if (!data.contains(CAUGHT_MAP_TAG, CompoundTag.TAG_COMPOUND)) {
            return 0;
        }
        return data.getCompound(CAUGHT_MAP_TAG).getInt(player.getStringUUID());
    }

    private static void incrementCaughtCount(AbstractVillager villager, Player player) {
        CompoundTag data = villager.getPersistentData();
        CompoundTag map = data.contains(CAUGHT_MAP_TAG, CompoundTag.TAG_COMPOUND)
                ? data.getCompound(CAUGHT_MAP_TAG)
                : new CompoundTag();
        String uuid = player.getStringUUID();
        int next = Math.min(6, map.getInt(uuid) + 1);
        map.putInt(uuid, next);
        data.put(CAUGHT_MAP_TAG, map);
    }
}
