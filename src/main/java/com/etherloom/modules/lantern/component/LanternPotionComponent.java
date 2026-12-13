package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Data Component storing non-consumed potion bottles (vanilla or modded) loaded into
 * {@code potion_domain_lantern} or a Potion-fused {@code omni_domain_lantern}, along with
 * independent ON/OFF switches for both the Player/Enemy modules and every individual potion slot.
 */
public record LanternPotionComponent(
        List<StoredPotionEntry> playerPotions,
        List<StoredPotionEntry> enemyPotions,
        boolean playerModuleEnabled,
        boolean enemyModuleEnabled
) {
    public static final int MAX_ENEMY_STACK_COUNT = 19; // 10% + 18 * 5% = 100%

    public static final LanternPotionComponent EMPTY =
            new LanternPotionComponent(List.of(), List.of(), true, true);

    /**
     * Enemy aura duration percentage for a stacked enemy potion slot:
     * 1 bottle = 10%, each additional identical bottle in the same slot adds +5% (capped at 100%).
     */
    public static int enemyDurationPercent(int count) {
        int clamped = Math.max(1, Math.min(MAX_ENEMY_STACK_COUNT, count));
        return Math.min(100, 10 + (clamped - 1) * 5);
    }

    public LanternPotionComponent {
        playerPotions = playerPotions == null ? List.of() : List.copyOf(playerPotions);
        enemyPotions = enemyPotions == null ? List.of() : List.copyOf(enemyPotions);
    }

    public static final Codec<LanternPotionComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StoredPotionEntry.CODEC.listOf().optionalFieldOf("player_potions", List.of()).forGetter(LanternPotionComponent::playerPotions),
            StoredPotionEntry.CODEC.listOf().optionalFieldOf("enemy_potions", List.of()).forGetter(LanternPotionComponent::enemyPotions),
            Codec.BOOL.optionalFieldOf("player_enabled", true).forGetter(LanternPotionComponent::playerModuleEnabled),
            Codec.BOOL.optionalFieldOf("enemy_enabled", true).forGetter(LanternPotionComponent::enemyModuleEnabled)
    ).apply(instance, LanternPotionComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, LanternPotionComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LanternPotionComponent decode(RegistryFriendlyByteBuf buf) {
            int pCount = buf.readVarInt();
            List<StoredPotionEntry> pList = new ArrayList<>(Math.min(pCount, 16));
            for (int i = 0; i < pCount; i++) {
                pList.add(StoredPotionEntry.STREAM_CODEC.decode(buf));
            }
            int eCount = buf.readVarInt();
            List<StoredPotionEntry> eList = new ArrayList<>(Math.min(eCount, 16));
            for (int i = 0; i < eCount; i++) {
                eList.add(StoredPotionEntry.STREAM_CODEC.decode(buf));
            }
            boolean pEnabled = buf.readBoolean();
            boolean eEnabled = buf.readBoolean();
            return new LanternPotionComponent(pList, eList, pEnabled, eEnabled);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, LanternPotionComponent val) {
            buf.writeVarInt(val.playerPotions().size());
            for (StoredPotionEntry entry : val.playerPotions()) {
                StoredPotionEntry.STREAM_CODEC.encode(buf, entry);
            }
            buf.writeVarInt(val.enemyPotions().size());
            for (StoredPotionEntry entry : val.enemyPotions()) {
                StoredPotionEntry.STREAM_CODEC.encode(buf, entry);
            }
            buf.writeBoolean(val.playerModuleEnabled());
            buf.writeBoolean(val.enemyModuleEnabled());
        }
    };

    public boolean hasAnyEnabledPlayerPotion() {
        if (!playerModuleEnabled) {
            return false;
        }
        for (StoredPotionEntry entry : playerPotions) {
            if (entry.enabled() && !entry.stack().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyEnabledEnemyPotion() {
        if (!enemyModuleEnabled) {
            return false;
        }
        for (StoredPotionEntry entry : enemyPotions) {
            if (entry.enabled() && !entry.stack().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public LanternPotionComponent withPlayerModuleEnabled(boolean enabled) {
        return new LanternPotionComponent(playerPotions, enemyPotions, enabled, enemyModuleEnabled);
    }

    public LanternPotionComponent withEnemyModuleEnabled(boolean enabled) {
        return new LanternPotionComponent(playerPotions, enemyPotions, playerModuleEnabled, enabled);
    }

    public LanternPotionComponent addPlayerPotion(ItemStack potionStack) {
        List<StoredPotionEntry> next = new ArrayList<>(playerPotions);
        next.add(new StoredPotionEntry(potionStack.copyWithCount(1), true, 1));
        return new LanternPotionComponent(next, enemyPotions, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent addEnemyPotion(ItemStack potionStack) {
        List<StoredPotionEntry> next = new ArrayList<>(enemyPotions);
        next.add(new StoredPotionEntry(potionStack.copyWithCount(1), true, 1));
        return new LanternPotionComponent(playerPotions, next, playerModuleEnabled, enemyModuleEnabled);
    }

    public int findMatchingEnemySlot(ItemStack candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < enemyPotions.size(); i++) {
            if (ItemStack.isSameItemSameComponents(enemyPotions.get(i).stack(), candidate)) {
                return i;
            }
        }
        return -1;
    }

    public LanternPotionComponent incrementEnemyPotion(int index) {
        if (index < 0 || index >= enemyPotions.size()) {
            return this;
        }
        StoredPotionEntry cur = enemyPotions.get(index);
        if (cur.count() >= MAX_ENEMY_STACK_COUNT) {
            return this;
        }
        List<StoredPotionEntry> next = new ArrayList<>(enemyPotions);
        next.set(index, new StoredPotionEntry(cur.stack(), cur.enabled(), cur.count() + 1));
        return new LanternPotionComponent(playerPotions, next, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent decrementEnemyPotion(int index) {
        if (index < 0 || index >= enemyPotions.size()) {
            return this;
        }
        StoredPotionEntry cur = enemyPotions.get(index);
        List<StoredPotionEntry> next = new ArrayList<>(enemyPotions);
        if (cur.count() <= 1) {
            next.remove(index);
        } else {
            next.set(index, new StoredPotionEntry(cur.stack(), cur.enabled(), cur.count() - 1));
        }
        return new LanternPotionComponent(playerPotions, next, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent removePlayerPotion(int index) {
        if (index < 0 || index >= playerPotions.size()) {
            return this;
        }
        List<StoredPotionEntry> next = new ArrayList<>(playerPotions);
        next.remove(index);
        return new LanternPotionComponent(next, enemyPotions, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent removeEnemyPotion(int index) {
        if (index < 0 || index >= enemyPotions.size()) {
            return this;
        }
        List<StoredPotionEntry> next = new ArrayList<>(enemyPotions);
        next.remove(index);
        return new LanternPotionComponent(playerPotions, next, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent togglePlayerPotion(int index) {
        if (index < 0 || index >= playerPotions.size()) {
            return this;
        }
        List<StoredPotionEntry> next = new ArrayList<>(playerPotions);
        StoredPotionEntry cur = next.get(index);
        next.set(index, new StoredPotionEntry(cur.stack(), !cur.enabled(), cur.count()));
        return new LanternPotionComponent(next, enemyPotions, playerModuleEnabled, enemyModuleEnabled);
    }

    public LanternPotionComponent toggleEnemyPotion(int index) {
        if (index < 0 || index >= enemyPotions.size()) {
            return this;
        }
        List<StoredPotionEntry> next = new ArrayList<>(enemyPotions);
        StoredPotionEntry cur = next.get(index);
        next.set(index, new StoredPotionEntry(cur.stack(), !cur.enabled(), cur.count()));
        return new LanternPotionComponent(playerPotions, next, playerModuleEnabled, enemyModuleEnabled);
    }

    /**
     * Single stored potion slot entry with proper value-based equality for Minecraft 1.21.1 Data Components.
     */
    public static final class StoredPotionEntry {

        private final ItemStack stack;
        private final boolean enabled;
        private final int count;

        public StoredPotionEntry(ItemStack stack, boolean enabled) {
            this(stack, enabled, 1);
        }

        public StoredPotionEntry(ItemStack stack, boolean enabled, int count) {
            this.stack = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
            this.enabled = enabled;
            this.count = Math.max(1, Math.min(MAX_ENEMY_STACK_COUNT, count));
        }

        public ItemStack stack() {
            return stack;
        }

        public boolean enabled() {
            return enabled;
        }

        public int count() {
            return count;
        }

        public static final Codec<StoredPotionEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStack.SINGLE_ITEM_CODEC.fieldOf("item").forGetter(StoredPotionEntry::stack),
                Codec.BOOL.optionalFieldOf("enabled", true).forGetter(StoredPotionEntry::enabled),
                Codec.INT.optionalFieldOf("count", 1).forGetter(StoredPotionEntry::count)
        ).apply(instance, StoredPotionEntry::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, StoredPotionEntry> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public StoredPotionEntry decode(RegistryFriendlyByteBuf buf) {
                ItemStack item = ItemStack.STREAM_CODEC.decode(buf);
                boolean en = buf.readBoolean();
                int cnt = buf.readVarInt();
                return new StoredPotionEntry(item, en, cnt);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, StoredPotionEntry val) {
                ItemStack.STREAM_CODEC.encode(buf, val.stack());
                buf.writeBoolean(val.enabled());
                buf.writeVarInt(val.count());
            }
        };

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof StoredPotionEntry other)) {
                return false;
            }
            return this.enabled == other.enabled
                    && this.count == other.count
                    && ItemStack.isSameItemSameComponents(this.stack, other.stack);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ItemStack.hashItemAndComponents(this.stack), this.enabled, this.count);
        }
    }
}
