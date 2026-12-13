package com.etherloom.modules.lantern.item;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.block.LanternBlocks;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import net.minecraft.world.item.BlockItem;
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

    public static final DeferredItem<DomainLanternItem> SKY_DOMAIN_LANTERN = ITEMS.register(
            "sky_domain_lantern",
            () -> new DomainLanternItem("sky", new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY)
                    .component(LanternComponents.LANTERN_UPGRADES.get(), LanternUpgradeComponent.DEFAULT))
    );

    public static final DeferredItem<DomainLanternItem> POTION_DOMAIN_LANTERN = ITEMS.register(
            "potion_domain_lantern",
            () -> new DomainLanternItem("potion", new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY)
                    .component(LanternComponents.LANTERN_UPGRADES.get(), LanternUpgradeComponent.DEFAULT)
                    .component(LanternComponents.LANTERN_POTIONS.get(), LanternPotionComponent.EMPTY))
    );

    public static final DeferredItem<DomainLanternItem> VERDANT_DOMAIN_LANTERN = ITEMS.register(
            "verdant_domain_lantern",
            () -> new DomainLanternItem("verdant", new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY)
                    .component(LanternComponents.LANTERN_VERDANT.get(), LanternVerdantComponent.DEFAULT))
    );

    public static final DeferredItem<DomainLanternItem> OMNI_DOMAIN_LANTERN = ITEMS.register(
            "omni_domain_lantern",
            () -> new DomainLanternItem("omni", new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)
                    .component(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY)
                    .component(LanternComponents.LANTERN_UPGRADES.get(), LanternUpgradeComponent.DEFAULT)
                    .component(LanternComponents.LANTERN_POTIONS.get(), LanternPotionComponent.EMPTY)
                    .component(LanternComponents.LANTERN_VERDANT.get(), LanternVerdantComponent.DEFAULT))
    );

    public static final DeferredItem<AutoRefuelCoreItem> AUTO_REFUEL_CORE = ITEMS.register(
            "auto_refuel_core",
            () -> new AutoRefuelCoreItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<SkyAutoRefuelCoreItem> SKY_AUTO_REFUEL_CORE = ITEMS.register(
            "sky_auto_refuel_core",
            () -> new SkyAutoRefuelCoreItem(new Item.Properties().stacksTo(16).rarity(Rarity.RARE))
    );

    public static final DeferredItem<CompressedFeatherItem> COMPRESSED_FEATHER = ITEMS.register(
            "compressed_feather",
            () -> new CompressedFeatherItem(new Item.Properties().rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<AlchemyFuelItem> ALCHEMY_FUEL = ITEMS.register(
            "alchemy_fuel",
            () -> new AlchemyFuelItem(new Item.Properties().rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<BackpackFeedModuleItem> BACKPACK_FEED_MODULE = ITEMS.register(
            "backpack_feed_module",
            () -> new BackpackFeedModuleItem(new Item.Properties().stacksTo(16).rarity(Rarity.RARE))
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

    public static final DeferredItem<LanternUpgradeCoreItem> SKY_UPGRADE_CORE = ITEMS.register(
            "sky_upgrade_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.sky",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> ELIXIR_VESSEL_CORE = ITEMS.register(
            "elixir_vessel_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.elixir_vessel",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> ELIXIR_MIASMA_CORE = ITEMS.register(
            "elixir_miasma_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.elixir_miasma",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<LanternUpgradeCoreItem> VERDANT_UPGRADE_CORE = ITEMS.register(
            "verdant_upgrade_core",
            () -> new LanternUpgradeCoreItem("tooltip.etherloom.upgrade_core.verdant",
                    new Item.Properties().rarity(Rarity.RARE))
    );

    public static final DeferredItem<BlockItem> LANTERN_PEDESTAL = ITEMS.register(
            "lantern_pedestal",
            () -> new BlockItem(LanternBlocks.LANTERN_PEDESTAL.get(), new Item.Properties().rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<PedestalPowerCoreItem> SOUL_PEDESTAL_CORE = ITEMS.register(
            "soul_pedestal_core",
            () -> new PedestalPowerCoreItem("soul", 0x38D9D9, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    public static final DeferredItem<PedestalPowerCoreItem> BLAZE_PEDESTAL_CORE = ITEMS.register(
            "blaze_pedestal_core",
            () -> new PedestalPowerCoreItem("blaze", 0xFF7B29, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    public static final DeferredItem<PedestalPowerCoreItem> NIGHT_VISION_PEDESTAL_CORE = ITEMS.register(
            "night_vision_pedestal_core",
            () -> new PedestalPowerCoreItem("night_vision", 0xB8294B, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    public static final DeferredItem<PedestalPowerCoreItem> POTION_PEDESTAL_CORE = ITEMS.register(
            "potion_pedestal_core",
            () -> new PedestalPowerCoreItem("potion", 0xD946EF, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    public static final DeferredItem<PedestalPowerCoreItem> VERDANT_PEDESTAL_CORE = ITEMS.register(
            "verdant_pedestal_core",
            () -> new PedestalPowerCoreItem("verdant", 0x22C55E, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    public static final DeferredItem<PedestalPowerCoreItem> OMNI_PEDESTAL_CORE = ITEMS.register(
            "omni_pedestal_core",
            () -> new PedestalPowerCoreItem("omni", 0xF59E0B, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC))
    );

    private LanternItems() {
    }

    /**
     * Resolves the normal attuned Domain Lantern item corresponding to a base fuel ID.
     * Deliberately excludes {@code omni} to forbid normal &lt;-&gt; Omni lantern conversion.
     */
    public static java.util.Optional<DomainLanternItem> findNormalLanternByFuelId(String fuelId) {
        return switch (fuelId) {
            case "soul" -> java.util.Optional.of(SOUL_DOMAIN_LANTERN.get());
            case "amethyst" -> java.util.Optional.of(AMETHYST_DOMAIN_LANTERN.get());
            case "blaze" -> java.util.Optional.of(BLAZE_DOMAIN_LANTERN.get());
            case "night_vision" -> java.util.Optional.of(NIGHT_VISION_DOMAIN_LANTERN.get());
            default -> java.util.Optional.empty();
        };
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
