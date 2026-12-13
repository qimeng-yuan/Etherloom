package com.etherloom.modules.general;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.core.compat.EquippedSlot;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.domain.EtherloomEffectAuthority;
import com.etherloom.modules.lantern.network.SoulstoneCharmActivatePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Server event handler for {@link SoulstoneCharmItem}:
 * <ul>
 *   <li><b>Kill Charging</b>: slaying hostile enemies grants +1 soul charge (up to 30) to the first
 *       equipped uncharged Soulstone Charm across Curios/Accessories charm slots and hands.</li>
 *   <li><b>Enhanced Totem Rescue</b>: upon fatal damage (excluding {@code BYPASSES_INVULNERABILITY}),
 *       if an equipped Soulstone Charm is fully charged (30/30), cancels death, consumes all 30 charges
 *       without destroying the charm, restores 50% max HP (min 10 HP), cleanses ONLY harmful effects
 *       while preserving buffs, grants Regeneration III, Absorption IV, Resistance II, Fire Resistance,
 *       brief invulnerability, and blasts nearby hostile mobs back with Slowness IV + Weakness II.</li>
 * </ul>
 */
public final class SoulstoneCharmHandler {

    private static final double SHOCKWAVE_RADIUS = 6.5;

    private SoulstoneCharmHandler() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        // High priority for death rescue (outranks standard NORMAL death listeners without overriding HIGHEST admins)
        gameEventBus.addListener(EventPriority.HIGH, LivingDeathEvent.class, SoulstoneCharmHandler::onLivingDeathRescue);
        // Normal priority for kill charging (only charges when the victim's death was NOT canceled)
        gameEventBus.addListener(EventPriority.NORMAL, LivingDeathEvent.class, SoulstoneCharmHandler::onHostileKilledCharge);
    }

    private static void onLivingDeathRescue(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        List<EquippedSlot> charmSlots = AccessoryCompat.findAllEquippedSlots(
                player,
                stack -> stack.getItem() instanceof SoulstoneCharmItem
        );
        if (charmSlots.isEmpty()) {
            return;
        }

        EquippedSlot chargedSlot = null;
        ItemStack chargedStack = ItemStack.EMPTY;
        for (EquippedSlot slot : charmSlots) {
            ItemStack s = slot.get();
            if (!s.isEmpty() && SoulstoneCharmItem.isCharged(s)) {
                chargedSlot = slot;
                chargedStack = s;
                break;
            }
        }
        if (chargedSlot == null) {
            return;
        }

        // Cancel fatal death and consume all 30 charges (charm remains intact and reusable!)
        event.setCanceled(true);
        ItemStack animationDisplay = chargedStack.copy();
        SoulstoneCharmItem.setCharge(chargedStack, 0);
        chargedSlot.set(chargedStack);

        // Enhanced health restoration: 50% max HP (minimum 10 HP = 5 full hearts)
        float restoredHealth = Math.min(player.getMaxHealth(), Math.max(10.0f, player.getMaxHealth() * 0.5f));
        player.setHealth(restoredHealth);
        player.clearFire();
        player.resetFallDistance();
        player.setAirSupply(player.getMaxAirSupply());
        player.invulnerableTime = 40; // 2 seconds grace invulnerability against multi-hit follow-ups

        // Cleanse ONLY harmful effects, preserving beneficial buffs (upgrade over vanilla Totem!)
        List<Holder<MobEffect>> toRemove = new ArrayList<>();
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (!inst.getEffect().value().isBeneficial()) {
                toRemove.add(inst.getEffect());
            }
        }
        for (Holder<MobEffect> harmful : toRemove) {
            EtherloomEffectAuthority.removeEffectInternally(player, harmful);
        }

        // Apply Enhanced Undying buffs with Etherloom authority
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.REGENERATION, 600, 2), player); // Regen III 30s
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.ABSORPTION, 300, 3), player);   // Absorption IV 15s (+8 hearts)
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 160, 1), player); // Resistance II 8s
        EtherloomEffectAuthority.applyEffect(player, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 1200, 0), player);  // Fire Res 60s

        // Soul shockwave: push nearby hostiles away and inflict Slowness IV + Weakness II
        ServerLevel level = player.serverLevel();
        AABB waveBox = player.getBoundingBox().inflate(SHOCKWAVE_RADIUS);
        Vec3 center = player.position();
        List<LivingEntity> nearbyHostiles = level.getEntitiesOfClass(
                LivingEntity.class,
                waveBox,
                e -> e != player && e.isAlive() && isHostileEntity(player, e)
        );
        for (LivingEntity hostile : nearbyHostiles) {
            Vec3 away = hostile.position().subtract(center);
            double horizLen = Math.hypot(away.x, away.z);
            double pushX = horizLen > 1.0e-4 ? (away.x / horizLen) * 1.15 : 0.0;
            double pushZ = horizLen > 1.0e-4 ? (away.z / horizLen) * 1.15 : 0.0;
            hostile.push(pushX, 0.42, pushZ);
            hostile.hurtMarked = true;

            EtherloomEffectAuthority.applyEffect(hostile, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 3), player);
            EtherloomEffectAuthority.applyEffect(hostile, new MobEffectInstance(MobEffects.WEAKNESS, 120, 1), player);
            level.sendParticles(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    hostile.getX(), hostile.getY() + hostile.getBbHeight() * 0.6, hostile.getZ(),
                    6, 0.35, 0.35, 0.35, 0.04
            );
        }

        // Visual & audio fanfare + custom Soulstone Charm totem pop-up animation on client
        PacketDistributor.sendToPlayer(player, new SoulstoneCharmActivatePayload(animationDisplay));

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 0.88f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.1f, 0.95f);

        level.sendParticles(
                ParticleTypes.TOTEM_OF_UNDYING,
                player.getX(), player.getY() + 1.0, player.getZ(),
                36, 0.6, 0.8, 0.6, 0.35
        );
        level.sendParticles(
                ParticleTypes.SOUL_FIRE_FLAME,
                player.getX(), player.getY() + 1.0, player.getZ(),
                28, 0.85, 0.5, 0.85, 0.08
        );
        level.sendParticles(
                ParticleTypes.SOUL,
                player.getX(), player.getY() + 1.1, player.getZ(),
                18, 0.75, 0.6, 0.75, 0.06
        );

        player.displayClientMessage(
                Component.translatable("message.etherloom.soulstone_charm.triggered").withStyle(ChatFormatting.AQUA),
                true
        );
    }

    private static void onHostileKilledCharge(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }

        ServerPlayer killer = resolveKillerPlayer(event.getSource(), victim);
        if (killer == null || killer == victim || !isHostileEntity(killer, victim)) {
            return;
        }

        List<EquippedSlot> charmSlots = AccessoryCompat.findAllEquippedSlots(
                killer,
                stack -> stack.getItem() instanceof SoulstoneCharmItem
        );
        if (charmSlots.isEmpty()) {
            return;
        }

        for (EquippedSlot slot : charmSlots) {
            ItemStack stack = slot.get();
            if (stack.isEmpty()) {
                continue;
            }
            int cur = SoulstoneCharmItem.getCharge(stack);
            if (cur >= SoulstoneCharmItem.MAX_CHARGE) {
                continue;
            }
            int next = cur + 1;
            SoulstoneCharmItem.setCharge(stack, next);
            slot.set(stack);

            ServerLevel level = killer.serverLevel();
            level.sendParticles(
                    ParticleTypes.SOUL,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                    4, 0.25, 0.3, 0.25, 0.03
            );

            if (next >= SoulstoneCharmItem.MAX_CHARGE) {
                level.sendParticles(
                        ParticleTypes.SOUL_FIRE_FLAME,
                        killer.getX(), killer.getY() + 1.0, killer.getZ(),
                        16, 0.5, 0.4, 0.5, 0.05
                );
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        EtherloomSounds.LANTERN_UPGRADE.get(), SoundSource.PLAYERS, 0.7f, 1.12f);
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8f, 1.15f);
                killer.displayClientMessage(
                        Component.translatable("message.etherloom.soulstone_charm.full").withStyle(ChatFormatting.AQUA),
                        true
                );
            } else {
                float pitch = 0.85f + (next / (float) SoulstoneCharmItem.MAX_CHARGE) * 0.45f;
                level.playSound(null, killer.getX(), killer.getY(), killer.getZ(),
                        SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.32f, pitch);
            }
            return;
        }
    }

    private static ServerPlayer resolveKillerPlayer(DamageSource source, LivingEntity victim) {
        if (source != null) {
            Entity attacker = source.getEntity();
            if (attacker instanceof ServerPlayer sp) {
                return sp;
            }
        }
        LivingEntity credit = victim.getKillCredit();
        return credit instanceof ServerPlayer sp ? sp : null;
    }

    private static boolean isHostileEntity(ServerPlayer player, LivingEntity entity) {
        if (entity instanceof Enemy || entity instanceof ServerPlayer) {
            return true;
        }
        return entity instanceof Mob mob && mob.getTarget() == player;
    }
}
