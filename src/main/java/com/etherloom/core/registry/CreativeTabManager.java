package com.etherloom.core.registry;

import com.etherloom.core.ModConstants;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Multi-tab Creative Mode Inventory registry.
 * <p>
 * Supports defining any number of themed creative tabs (one per module or
 * cross-module collections) and lazily populating them with regular items or
 * custom pre-configured {@link ItemStack}s (such as pre-fueled lanterns).
 */
public final class CreativeTabManager {

    private final Map<String, TabDefinition> tabs = new LinkedHashMap<>();
    private boolean frozen = false;

    /**
     * Defines a new Creative Mode tab under {@code Etherloom:<tabId>}.
     * Translation key convention: {@code itemGroup.Etherloom.<tabId>}.
     */
    public RegistryKey<ItemGroup> defineTab(String tabId, Supplier<ItemStack> iconSupplier) {
        ensureMutable();
        if (tabs.containsKey(tabId)) {
            throw new IllegalArgumentException("Duplicate creative tab id: " + tabId);
        }
        Identifier id = ModConstants.id(tabId);
        RegistryKey<ItemGroup> key = RegistryKey.of(RegistryKeys.ITEM_GROUP, id);
        tabs.put(tabId, new TabDefinition(tabId, id, key, iconSupplier));
        return key;
    }

    /**
     * Appends one or more simple items to the specified tab.
     */
    public void addItems(String tabId, ItemConvertible... items) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        for (ItemConvertible item : items) {
            tab.populators.add(entries -> entries.add(item));
        }
    }

    /**
     * Appends a dynamically built {@link ItemStack} (e.g., item with Data Components)
     * to the specified tab.
     */
    public void addStack(String tabId, Supplier<ItemStack> stackSupplier) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        tab.populators.add(entries -> entries.add(stackSupplier.get()));
    }

    /**
     * Appends custom entry logic to the specified tab.
     */
    public void addEntries(String tabId, Consumer<ItemGroup.Entries> populator) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        tab.populators.add(populator);
    }

    /**
     * Returns the {@link RegistryKey} of a previously defined tab.
     */
    public RegistryKey<ItemGroup> getKey(String tabId) {
        return requireTab(tabId).key;
    }

    /**
     * Finalizes and registers all defined Creative Mode tabs into {@link Registries#ITEM_GROUP}.
     */
    public void registerAll() {
        if (frozen) {
            return;
        }
        frozen = true;

        for (TabDefinition tab : tabs.values()) {
            ItemGroup group = FabricItemGroup.builder()
                    .displayName(Text.translatable("itemGroup." + ModConstants.MOD_ID + "." + tab.tabId))
                    .icon(tab.iconSupplier)
                    .entries((displayContext, entries) -> {
                        for (Consumer<ItemGroup.Entries> populator : tab.populators) {
                            populator.accept(entries);
                        }
                    })
                    .build();

            Registry.register(Registries.ITEM_GROUP, tab.key, group);
            ModConstants.LOGGER.info("[Etherloom] Registered creative tab: {}", tab.id);
        }
    }

    private TabDefinition requireTab(String tabId) {
        TabDefinition tab = tabs.get(tabId);
        if (tab == null) {
            throw new IllegalArgumentException("Creative tab '" + tabId + "' has not been defined yet.");
        }
        return tab;
    }

    private void ensureMutable() {
        if (frozen) {
            throw new IllegalStateException("CreativeTabManager has already registered all tabs.");
        }
    }

    private static final class TabDefinition {
        final String tabId;
        final Identifier id;
        final RegistryKey<ItemGroup> key;
        final Supplier<ItemStack> iconSupplier;
        final List<Consumer<ItemGroup.Entries>> populators = new ArrayList<>();

        TabDefinition(String tabId, Identifier id, RegistryKey<ItemGroup> key, Supplier<ItemStack> iconSupplier) {
            this.tabId = tabId;
            this.id = id;
            this.key = key;
            this.iconSupplier = iconSupplier;
        }
    }
}
