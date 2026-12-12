package com.etherloom.core.registry;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Multi-tab Creative Mode Inventory registry backed by NeoForge {@link DeferredRegister}.
 * <p>
 * Supports defining any number of themed creative tabs (one per module or
 * cross-module collections) and lazily populating them with regular items or
 * custom pre-configured {@link ItemStack}s (such as pre-fueled lanterns).
 */
public final class CreativeTabManager {

    private final DeferredRegister<CreativeModeTab> tabRegister =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ModConstants.MOD_ID);
    private final Map<String, TabDefinition> tabs = new LinkedHashMap<>();
    private final Map<String, DeferredHolder<CreativeModeTab, CreativeModeTab>> registeredHolders = new LinkedHashMap<>();
    private boolean frozen = false;

    /**
     * Defines a new Creative Mode tab under {@code etherloom:<tabId>}.
     * Translation key convention: {@code itemGroup.etherloom.<tabId>}.
     */
    public void defineTab(String tabId, Supplier<ItemStack> iconSupplier) {
        ensureMutable();
        if (tabs.containsKey(tabId)) {
            throw new IllegalArgumentException("Duplicate creative tab id: " + tabId);
        }
        tabs.put(tabId, new TabDefinition(tabId, iconSupplier));
    }

    /**
     * Appends one or more simple items (via suppliers) to the specified tab.
     */
    @SafeVarargs
    public final void addItems(String tabId, Supplier<? extends ItemLike>... items) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        for (Supplier<? extends ItemLike> itemSupplier : items) {
            tab.populators.add(output -> output.accept(itemSupplier.get()));
        }
    }

    /**
     * Appends a dynamically built {@link ItemStack} (e.g., item with Data Components)
     * to the specified tab.
     */
    public void addStack(String tabId, Supplier<ItemStack> stackSupplier) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        tab.populators.add(output -> output.accept(stackSupplier.get()));
    }

    /**
     * Appends custom entry logic to the specified tab.
     */
    public void addEntries(String tabId, Consumer<CreativeModeTab.Output> populator) {
        ensureMutable();
        TabDefinition tab = requireTab(tabId);
        tab.populators.add(populator);
    }

    public DeferredHolder<CreativeModeTab, CreativeModeTab> getHolder(String tabId) {
        return registeredHolders.get(tabId);
    }

    /**
     * Finalizes and registers all defined Creative Mode tabs onto {@code modEventBus}.
     */
    public void registerAll(IEventBus modEventBus) {
        if (frozen) {
            return;
        }
        frozen = true;

        for (TabDefinition tab : tabs.values()) {
            DeferredHolder<CreativeModeTab, CreativeModeTab> holder = tabRegister.register(tab.tabId, () ->
                    CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup." + ModConstants.MOD_ID + "." + tab.tabId))
                            .icon(tab.iconSupplier)
                            .displayItems((parameters, output) -> {
                                for (Consumer<CreativeModeTab.Output> populator : tab.populators) {
                                    populator.accept(output);
                                }
                            })
                            .build()
            );
            registeredHolders.put(tab.tabId, holder);
            ModConstants.LOGGER.info("[Etherloom] Registered creative tab: {}:{}", ModConstants.MOD_ID, tab.tabId);
        }

        tabRegister.register(modEventBus);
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
        final Supplier<ItemStack> iconSupplier;
        final List<Consumer<CreativeModeTab.Output>> populators = new ArrayList<>();

        TabDefinition(String tabId, Supplier<ItemStack> iconSupplier) {
            this.tabId = tabId;
            this.iconSupplier = iconSupplier;
        }
    }
}
