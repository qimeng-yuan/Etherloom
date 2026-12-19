package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Forge 1.20.1 ItemStack NBT persistence helpers for Lantern &amp; Light Domain records.
 */
public final class LanternComponents {

    private static final String KEY_ROOT = "EtherloomData";
    private static final String KEY_FUEL = "LanternFuel";
    private static final String KEY_AMALGAM = "EtherAmalgam";
    private static final String KEY_UPGRADES = "LanternUpgrades";
    private static final String KEY_POTIONS = "LanternPotions";
    private static final String KEY_VERDANT = "LanternVerdant";

    private LanternComponents() {
    }

    public static void register(IEventBus modEventBus) {
        // 1.20.1 uses ItemStack NBT directly; no DataComponentType registry needed.
    }

    public static LanternFuelComponent getFuel(ItemStack stack) {
        return read(stack, KEY_FUEL, LanternFuelComponent.CODEC, LanternFuelComponent.EMPTY);
    }

    public static void setFuel(ItemStack stack, LanternFuelComponent value) {
        write(stack, KEY_FUEL, LanternFuelComponent.CODEC, value, LanternFuelComponent.EMPTY);
    }

    public static EtherAmalgamComponent getAmalgam(ItemStack stack) {
        return read(stack, KEY_AMALGAM, EtherAmalgamComponent.CODEC, EtherAmalgamComponent.EMPTY);
    }

    public static void setAmalgam(ItemStack stack, EtherAmalgamComponent value) {
        write(stack, KEY_AMALGAM, EtherAmalgamComponent.CODEC, value, EtherAmalgamComponent.EMPTY);
    }

    public static LanternUpgradeComponent getUpgrades(ItemStack stack) {
        return read(stack, KEY_UPGRADES, LanternUpgradeComponent.CODEC, LanternUpgradeComponent.DEFAULT);
    }

    public static void setUpgrades(ItemStack stack, LanternUpgradeComponent value) {
        write(stack, KEY_UPGRADES, LanternUpgradeComponent.CODEC, value, LanternUpgradeComponent.DEFAULT);
    }

    public static LanternPotionComponent getPotions(ItemStack stack) {
        return read(stack, KEY_POTIONS, LanternPotionComponent.CODEC, LanternPotionComponent.EMPTY);
    }

    public static void setPotions(ItemStack stack, LanternPotionComponent value) {
        write(stack, KEY_POTIONS, LanternPotionComponent.CODEC, value, LanternPotionComponent.EMPTY);
    }

    public static LanternVerdantComponent getVerdant(ItemStack stack) {
        return read(stack, KEY_VERDANT, LanternVerdantComponent.CODEC, LanternVerdantComponent.DEFAULT);
    }

    public static void setVerdant(ItemStack stack, LanternVerdantComponent value) {
        write(stack, KEY_VERDANT, LanternVerdantComponent.CODEC, value, LanternVerdantComponent.DEFAULT);
    }

    private static <T> T read(ItemStack stack, String key, Codec<T> codec, T fallback) {
        if (stack == null || stack.isEmpty()) {
            return fallback;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(KEY_ROOT, Tag.TAG_COMPOUND)) {
            return fallback;
        }
        CompoundTag root = tag.getCompound(KEY_ROOT);
        if (!root.contains(key)) {
            return fallback;
        }
        Tag raw = root.get(key);
        if (raw == null) {
            return fallback;
        }
        return codec.parse(NbtOps.INSTANCE, raw).result().orElse(fallback);
    }

    private static <T> void write(ItemStack stack, String key, Codec<T> codec, T value, T defaultVal) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        if (value == null || value.equals(defaultVal)) {
            CompoundTag tag = stack.getTag();
            if (tag != null && tag.contains(KEY_ROOT, Tag.TAG_COMPOUND)) {
                CompoundTag root = tag.getCompound(KEY_ROOT);
                root.remove(key);
                if (root.isEmpty()) {
                    tag.remove(KEY_ROOT);
                    if (tag.isEmpty()) {
                        stack.setTag(null);
                    }
                }
            }
            return;
        }
        codec.encodeStart(NbtOps.INSTANCE, value).result().ifPresent(encoded -> {
            CompoundTag tag = stack.getOrCreateTag();
            CompoundTag root = tag.contains(KEY_ROOT, Tag.TAG_COMPOUND)
                    ? tag.getCompound(KEY_ROOT)
                    : new CompoundTag();
            root.put(key, encoded);
            tag.put(KEY_ROOT, root);
        });
    }
}
