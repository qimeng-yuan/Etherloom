package com.etherloom.modules.lantern.item;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers all items belonging to the Lantern &amp; Light Domain module.
 */
public final class LanternItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModConstants.MOD_ID);

    public static final DeferredItem<BaseLanternItem> DOMAIN_LANTERN = ITEMS.register(
            "domain_lantern",
            () -> new BaseLanternItem(new Item.Properties().stacksTo(1))
    );

    public static final DeferredItem<DomainLanternItem> SOUL_DOMAIN_LANTERN = ITEMS.register(
            "soul_domain_lantern",
            () -> new DomainLanternItem("soul", new Item.Properties()
                    .stacksTo(1)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY))
    );

    public static final DeferredItem<DomainLanternItem> AMETHYST_DOMAIN_LANTERN = ITEMS.register(
            "amethyst_domain_lantern",
            () -> new DomainLanternItem("amethyst", new Item.Properties()
                    .stacksTo(1)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY))
    );

    public static final DeferredItem<DomainLanternItem> BLAZE_DOMAIN_LANTERN = ITEMS.register(
            "blaze_domain_lantern",
            () -> new DomainLanternItem("blaze", new Item.Properties()
                    .stacksTo(1)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY))
    );

    public static final DeferredItem<DomainLanternItem> NIGHT_VISION_DOMAIN_LANTERN = ITEMS.register(
            "night_vision_domain_lantern",
            () -> new DomainLanternItem("night_vision", new Item.Properties()
                    .stacksTo(1)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY))
    );

    public static final DeferredItem<DomainLanternItem> OMNI_DOMAIN_LANTERN = ITEMS.register(
            "omni_domain_lantern",
            () -> new DomainLanternItem("omni", new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY)
                    .component(LanternComponents.LANTERN_UPGRADES.get(), com.etherloom.modules.lantern.component.LanternUpgradeComponent.DEFAULT))
    );

    public static final DeferredItem<AutoRefuelCoreItem> AUTO_REFUEL_CORE = ITEMS.register(
            "auto_refuel_core",
            () -> new AutoRefuelCoreItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<EtherAmalgamItem> ETHER_AMALGAM = ITEMS.register(
            "ether_amalgam",
            () -> new EtherAmalgamItem(new Item.Properties()
                    .rarity(Rarity.UNCOMMON)
                    .component(LanternComponents.ETHER_AMALGAM.get(), EtherAmalgamComponent.EMPTY))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> ASTRAL_UPGRADE_CORE = ITEMS.register(
            "astral_upgrade_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.astral",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> EMBER_UPGRADE_CORE = ITEMS.register(
            "ember_upgrade_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.ember",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> SOULSTONE_UPGRADE_CORE = ITEMS.register(
            "soulstone_upgrade_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.soulstone",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    private LanternItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
