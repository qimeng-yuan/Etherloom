package com.etherloom.modules.weaving;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.config.EtherloomConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/**
 * Handles counterfeit emerald trade detection (3% chance per completed trade), persistent
 * price doubling (×2 per discovery, capped at max stack size), and the "Money? Money!"
 * critical-hit gamble (50% drop to 50% of original price / 50% extra ×1.5 surge, plus -30%
 * daily trade stock, usable once per merchant).
 */
public final class CounterfeitEmeraldTradeHandler {

    private static final float TRADE_LIMIT_KEEP_RATIO = 0.70F;

    private static final String CAUGHT_MAP_TAG = "EtherloomFakeEmeraldCaught";
    private static final String HAMMER_USED_TAG = "EtherloomMoneyHammerUsed";
    private static final String HAMMER_STOCK_NERFED_TAG = "EtherloomMoneyHammerStockNerfed";
    private static final String HAMMER_LAST_OUTCOME_TAG = "EtherloomMoneyHammerOutcome";
    private static final String HAMMER_PRICE_MODE_MAP_TAG = "EtherloomMoneyHammerPriceMode";
    private static final String HAMMER_SCALED_OFFERS_TAG = "EtherloomMoneyHammerScaledOffers";

    private static final int HAMMER_MODE_NONE = 0;
    private static final int HAMMER_MODE_HALF = 1;
    private static final int HAMMER_MODE_SURGE = 2;

    private CounterfeitEmeraldTradeHandler() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        gameEventBus.addListener(CounterfeitEmeraldTradeHandler::onAttackEntity);
        gameEventBus.addListener(CounterfeitEmeraldTradeHandler::onMerchantDeath);
    }

    private static void onMerchantDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof AbstractVillager merchant)) {
            return;
        }
        if (merchant.level().isClientSide() || !isMoneyHammerUsed(merchant)) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)
                || event.getSource().getDirectEntity() != killer) {
            return;
        }
        if (!killer.getMainHandItem().is(WeavingItems.MONEY_HAMMER.get())) {
            return;
        }

        int outcome = getHammerPriceMode(merchant, killer);
        if (outcome == HAMMER_MODE_NONE) {
            outcome = merchant.getPersistentData().getInt(HAMMER_LAST_OUTCOME_TAG);
        }
        if (outcome == HAMMER_MODE_HALF) {
            EtherloomTriggers.award(killer, EtherloomTriggers.MONEY_HAMMER_KILL_LUCKY);
        } else if (outcome == HAMMER_MODE_SURGE) {
            EtherloomTriggers.award(killer, EtherloomTriggers.MONEY_HAMMER_KILL_SURGE);
        }
    }

    private static void onAttackEntity(AttackEntityEvent event) {
        Player player = event.getEntity();
        Entity target = event.getTarget();
        ItemStack held = player.getMainHandItem();
        if (!held.is(WeavingItems.MONEY_HAMMER.get()) || !(target instanceof AbstractVillager merchant)) {
            return;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        // Once Money? Money! has already been used on this merchant, allow normal lethal attacks with +6 damage
        if (isMoneyHammerUsed(merchant)) {
            return;
        }

        // Prevent harming, killing, angering gossip, or triggering Iron Golems before/during the gamble hit
        event.setCanceled(true);

        int caughtCount = getCaughtCount(merchant, serverPlayer);
        if (caughtCount <= 0) {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.money_hammer_not_doubled")
                            .withStyle(ChatFormatting.GRAY),
                    true
            );
            return;
        }

        if (!isVanillaCriticalHit(serverPlayer)) {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.money_hammer_need_crit")
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
            return;
        }

        executeMoneyHammerCrit(serverPlayer, merchant, held);
    }

    private static boolean isVanillaCriticalHit(ServerPlayer player) {
        return player.getAttackStrengthScale(0.5F) > 0.9F
                && player.fallDistance > 0.0F
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.isPassenger()
                && !player.isSprinting();
    }

    private static void executeMoneyHammerCrit(ServerPlayer player, AbstractVillager merchant, ItemStack hammerStack) {
        player.resetAttackStrengthTicker();
        if (!player.isCreative()) {
            hammerStack.hurtAndBreak(2, player, EquipmentSlot.MAINHAND);
        }

        CompoundTag data = merchant.getPersistentData();
        data.putBoolean(HAMMER_USED_TAG, true);

        float discountChance = EtherloomConfig.getMoneyHammerDiscountChance();
        boolean lucky = discountChance >= 1.0F
                || (discountChance > 0.0F && player.getRandom().nextFloat() < discountChance);
        data.putInt(HAMMER_LAST_OUTCOME_TAG, lucky ? HAMMER_MODE_HALF : HAMMER_MODE_SURGE);

        // -30% daily trade stock penalty applies ONLY on the 1.5x price surge outcome
        if (!lucky) {
            data.putBoolean(HAMMER_STOCK_NERFED_TAG, true);
            applyTradeLimitReduction(merchant);
        }

        if (merchant instanceof Villager villager) {
            if (lucky) {
                setCaughtCount(villager, player, 0);
                setHammerPriceMode(villager, player, HAMMER_MODE_HALF);
            } else {
                setHammerPriceMode(villager, player, HAMMER_MODE_SURGE);
            }
            if (villager.getTradingPlayer() == player && villager instanceof VillagerPriceRefreshBridge bridge) {
                bridge.etherloom$refreshPricesAndSync(player);
            }
        } else {
            if (lucky) {
                setCaughtCount(merchant, player, 0);
                setHammerPriceMode(merchant, player, HAMMER_MODE_HALF);
                for (MerchantOffer offer : merchant.getOffers()) {
                    applyDirectHalfOfOriginal(offer);
                }
            } else {
                setHammerPriceMode(merchant, player, HAMMER_MODE_SURGE);
                for (MerchantOffer offer : merchant.getOffers()) {
                    applyDirectExtraSurge(offer);
                }
            }
            if (merchant.getTradingPlayer() == player && !merchant.getOffers().isEmpty()) {
                player.sendMerchantOffers(
                        player.containerMenu.containerId,
                        merchant.getOffers(),
                        1,
                        merchant.getVillagerXp(),
                        merchant.showProgressBar(),
                        merchant.canRestock()
                );
            }
        }

        if (merchant.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(
                    null,
                    merchant.getX(),
                    merchant.getY(),
                    merchant.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F
            );
            serverLevel.playSound(
                    null,
                    merchant.getX(),
                    merchant.getY(),
                    merchant.getZ(),
                    SoundEvents.ANVIL_LAND,
                    SoundSource.NEUTRAL,
                    0.5F,
                    1.35F
            );
            serverLevel.playSound(
                    null,
                    merchant.getX(),
                    merchant.getY(),
                    merchant.getZ(),
                    lucky ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO,
                    SoundSource.NEUTRAL,
                    1.0F,
                    1.0F
            );
            serverLevel.sendParticles(
                    ParticleTypes.CRIT,
                    merchant.getX(),
                    merchant.getY() + merchant.getBbHeight() * 0.75,
                    merchant.getZ(),
                    18,
                    0.35,
                    0.35,
                    0.35,
                    0.12
            );
            // EntityEvent 14 = happy green sparkles, 13 = angry storm clouds
            serverLevel.broadcastEntityEvent(merchant, lucky ? (byte) 14 : (byte) 13);
        }

        player.displayClientMessage(
                Component.translatable(lucky
                                ? "message.etherloom.weaving.money_hammer_lucky"
                                : "message.etherloom.weaving.money_hammer_unlucky")
                        .withStyle(lucky ? ChatFormatting.GREEN : ChatFormatting.RED),
                true
        );
        EtherloomTriggers.award(
                player,
                lucky ? EtherloomTriggers.MONEY_HAMMER_LUCKY : EtherloomTriggers.MONEY_HAMMER_UNLUCKY
        );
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
        EtherloomTriggers.award(serverPlayer, EtherloomTriggers.FAKE_EMERALD_TRADE);
        float detectionChance = EtherloomConfig.getFakeEmeraldDetectionChance();
        if (detectionChance <= 0.0F
                || (detectionChance < 1.0F && serverPlayer.getRandom().nextFloat() >= detectionChance)) {
            return;
        }
        EtherloomTriggers.award(serverPlayer, EtherloomTriggers.FAKE_EMERALD_CAUGHT);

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
                applyDirectMultiplier(offer, 1);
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
     * Called at the tail of {@link Villager#updateSpecialPrices(Player)} so both counterfeit
     * penalties and "Money? Money!" price outcomes persist cleanly across reopening and reloads.
     */
    public static void applyPersistentPricePenalty(Villager villager, Player player) {
        if (player == null) {
            return;
        }
        int caughtCount = getCaughtCount(villager, player);
        int hammerMode = getHammerPriceMode(villager, player);
        if (caughtCount <= 0 && hammerMode == HAMMER_MODE_NONE) {
            return;
        }
        for (MerchantOffer offer : villager.getOffers()) {
            applyCombinedVillagerPrice(offer, caughtCount, hammerMode);
        }
    }

    /**
     * Called at the tail of {@link Villager#updateTrades()} so newly unlocked offers on a
     * villager already hit by "Money? Money!" also receive the 30% daily stock reduction once.
     */
    public static void onVillagerTradesUpdated(Villager villager) {
        if (villager.getPersistentData().getBoolean(HAMMER_STOCK_NERFED_TAG)) {
            applyTradeLimitReduction(villager);
        }
    }

    private static void applyTradeLimitReduction(AbstractVillager merchant) {
        MerchantOffers offers = merchant.getOffers();
        CompoundTag data = merchant.getPersistentData();
        int alreadyScaled = Math.max(0, data.getInt(HAMMER_SCALED_OFFERS_TAG));
        for (int i = alreadyScaled; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            if (offer instanceof MerchantOfferMaxUsesBridge bridge) {
                int reduced = Math.max(1, Mth.floor(offer.getMaxUses() * TRADE_LIMIT_KEEP_RATIO));
                bridge.etherloom$setMaxUses(reduced);
            }
        }
        data.putInt(HAMMER_SCALED_OFFERS_TAG, offers.size());
    }

    private static void applyCombinedVillagerPrice(MerchantOffer offer, int caughtCount, int hammerMode) {
        ItemCost baseCostA = offer.getItemCostA();
        int baseCount = baseCostA.count();
        int maxStack = Math.max(1, baseCostA.itemStack().getMaxStackSize());
        int demandBonus = Math.max(0, Mth.floor((float) (baseCount * offer.getDemand()) * offer.getPriceMultiplier()));
        int preCost = Math.max(1, offer.getCostA().getCount());

        int targetCost = preCost;
        if (hammerMode == HAMMER_MODE_HALF) {
            targetCost = Math.max(1, Mth.floor(targetCost * 0.5F));
            if (caughtCount > 0) {
                targetCost = Math.min(maxStack, targetCost * (1 << Math.min(caughtCount, 6)));
            }
        } else {
            if (caughtCount > 0) {
                targetCost = Math.min(maxStack, targetCost * (1 << Math.min(caughtCount, 6)));
            }
            if (hammerMode == HAMMER_MODE_SURGE) {
                targetCost = Math.min(maxStack, Mth.ceil(targetCost * 1.5F));
            }
        }

        offer.setSpecialPriceDiff(targetCost - (baseCount + demandBonus));
    }

    private static void applyDirectMultiplier(MerchantOffer offer, int caughtCount) {
        ItemCost baseCostA = offer.getItemCostA();
        int baseCount = baseCostA.count();
        int maxStack = Math.max(1, baseCostA.itemStack().getMaxStackSize());
        int demandBonus = Math.max(0, Mth.floor((float) (baseCount * offer.getDemand()) * offer.getPriceMultiplier()));
        int currentEffective = Math.max(1, offer.getCostA().getCount());
        int multiplier = 1 << Math.min(caughtCount, 6);
        int targetCost = Math.min(maxStack, currentEffective * multiplier);
        offer.setSpecialPriceDiff(targetCost - (baseCount + demandBonus));
    }

    private static void applyDirectHalfOfOriginal(MerchantOffer offer) {
        ItemCost baseCostA = offer.getItemCostA();
        int baseCount = baseCostA.count();
        int demandBonus = Math.max(0, Mth.floor((float) (baseCount * offer.getDemand()) * offer.getPriceMultiplier()));
        int originalCost = Math.max(1, baseCount + demandBonus);
        int targetCost = Math.max(1, Mth.floor(originalCost * 0.5F));
        offer.setSpecialPriceDiff(targetCost - (baseCount + demandBonus));
    }

    private static void applyDirectExtraSurge(MerchantOffer offer) {
        ItemCost baseCostA = offer.getItemCostA();
        int baseCount = baseCostA.count();
        int maxStack = Math.max(1, baseCostA.itemStack().getMaxStackSize());
        int demandBonus = Math.max(0, Mth.floor((float) (baseCount * offer.getDemand()) * offer.getPriceMultiplier()));
        int currentEffective = Math.max(1, offer.getCostA().getCount());
        int targetCost = Math.min(maxStack, Mth.ceil(currentEffective * 1.5F));
        offer.setSpecialPriceDiff(targetCost - (baseCount + demandBonus));
    }

    private static boolean isMoneyHammerUsed(AbstractVillager villager) {
        return villager.getPersistentData().getBoolean(HAMMER_USED_TAG);
    }

    private static int getCaughtCount(AbstractVillager villager, Player player) {
        CompoundTag data = villager.getPersistentData();
        if (!data.contains(CAUGHT_MAP_TAG, CompoundTag.TAG_COMPOUND)) {
            return 0;
        }
        return data.getCompound(CAUGHT_MAP_TAG).getInt(player.getStringUUID());
    }

    private static void setCaughtCount(AbstractVillager villager, Player player, int value) {
        CompoundTag data = villager.getPersistentData();
        CompoundTag map = data.contains(CAUGHT_MAP_TAG, CompoundTag.TAG_COMPOUND)
                ? data.getCompound(CAUGHT_MAP_TAG)
                : new CompoundTag();
        map.putInt(player.getStringUUID(), Math.max(0, Math.min(6, value)));
        data.put(CAUGHT_MAP_TAG, map);
    }

    private static void incrementCaughtCount(AbstractVillager villager, Player player) {
        setCaughtCount(villager, player, getCaughtCount(villager, player) + 1);
    }

    private static int getHammerPriceMode(AbstractVillager villager, Player player) {
        CompoundTag data = villager.getPersistentData();
        if (!data.contains(HAMMER_PRICE_MODE_MAP_TAG, CompoundTag.TAG_COMPOUND)) {
            return HAMMER_MODE_NONE;
        }
        return data.getCompound(HAMMER_PRICE_MODE_MAP_TAG).getInt(player.getStringUUID());
    }

    private static void setHammerPriceMode(AbstractVillager villager, Player player, int mode) {
        CompoundTag data = villager.getPersistentData();
        CompoundTag map = data.contains(HAMMER_PRICE_MODE_MAP_TAG, CompoundTag.TAG_COMPOUND)
                ? data.getCompound(HAMMER_PRICE_MODE_MAP_TAG)
                : new CompoundTag();
        map.putInt(player.getStringUUID(), mode);
        data.put(HAMMER_PRICE_MODE_MAP_TAG, map);
    }
}
