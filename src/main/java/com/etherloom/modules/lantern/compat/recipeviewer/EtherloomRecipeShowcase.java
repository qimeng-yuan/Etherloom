package com.etherloom.modules.lantern.compat.recipeviewer;

import com.etherloom.core.ModConstants;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.general.GeneralItems;
import com.etherloom.modules.general.SoulstoneCharmItem;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.WeavingComponents;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared, zero-viewer-dependency recipe &amp; mechanics showcase generator consumed identically
 * by our EMI, JEI, and REI plugins.
 * <p>
 * Covers all dynamic {@code CustomRecipe}s (Ether Amalgam synthesis &amp; chaining, Auto-Refuel Core
 * installation, Sky Core installation, Omni Sky/Potion/Verdant fusions, Backpack Feed Module,
 * and crafting-table fueling), all 4 Pedestal Power Core pairings, all 7 Lantern Upgrade tracks,
 * and concise in-game info guides.
 */
public final class EtherloomRecipeShowcase {

    public static final ResourceLocation PEDESTAL_CATEGORY_ID = ModConstants.id("pedestal_power");
    public static final ResourceLocation UPGRADE_CATEGORY_ID = ModConstants.id("lantern_upgrade");
    public static final ResourceLocation LAW_EXTRACTION_CATEGORY_ID = ModConstants.id("law_extraction");

    private EtherloomRecipeShowcase() {
    }

    public static List<DynamicCraftingEntry> buildDynamicCraftingRecipes() {
        List<DynamicCraftingEntry> out = new ArrayList<>();

        // 1. Ether Amalgam synthesis (2-fuel & full 4-fuel examples + chaining extra fuel onto existing amalgam)
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/amalgam_all_four"),
                List.of(
                        List.of(new ItemStack(Items.SOUL_SAND), new ItemStack(Items.SOUL_SOIL)),
                        List.of(new ItemStack(Items.AMETHYST_SHARD)),
                        List.of(new ItemStack(Items.BLAZE_POWDER)),
                        List.of(new ItemStack(Items.SPIDER_EYE))
                ),
                EtherAmalgamItem.createStack(LanternFuelRegistry.allBaseFuelIds(), 46_800)
        ));

        ItemStack soulAmalgam = EtherAmalgamItem.createStack(List.of("soul"), 10_800);
        ItemStack soulBlazeAmalgam = EtherAmalgamItem.createStack(List.of("soul", "blaze"), 21_600);
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/amalgam_expand"),
                List.of(
                        List.of(soulAmalgam),
                        List.of(new ItemStack(Items.BLAZE_POWDER))
                ),
                soulBlazeAmalgam
        ));

        // 2. Auto-Refuel Core installation onto attuned lanterns (non-Sky)
        List<ItemStack> standardLanterns = List.of(
                new ItemStack(LanternItems.SOUL_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.AMETHYST_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.BLAZE_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.NIGHT_VISION_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()),
                new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())
        );
        ItemStack autoSoulResult = new ItemStack(LanternItems.SOUL_DOMAIN_LANTERN.get());
        DomainLanternItem.setFuelData(autoSoulResult, LanternFuelComponent.EMPTY.withAutoRefuel(true));
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/install_auto_refuel"),
                List.of(
                        standardLanterns,
                        List.of(new ItemStack(LanternItems.AUTO_REFUEL_CORE.get()))
                ),
                autoSoulResult
        ));

        // 3. Sky Auto-Refuel Core installation onto Sky Domain Lantern
        ItemStack skyCoreInstalled = DomainLanternItem.createPrefilledStack(LanternItems.SKY_DOMAIN_LANTERN.get(), false, true);
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/install_sky_core"),
                List.of(
                        List.of(new ItemStack(LanternItems.SKY_DOMAIN_LANTERN.get())),
                        List.of(new ItemStack(LanternItems.SKY_AUTO_REFUEL_CORE.get()))
                ),
                skyCoreInstalled
        ));

        // 4. Omni + Sky Fusion (requires Sky Core installed!)
        ItemStack omniSkyResult = new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get());
        DomainLanternItem.setUpgradeData(omniSkyResult, LanternUpgradeComponent.DEFAULT.withSkyInstalled(true, 0));
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/omni_sky_fusion"),
                List.of(
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        List.of(skyCoreInstalled.copy())
                ),
                omniSkyResult
        ));

        // 5. Omni + Potion Fusion
        ItemStack omniPotionResult = new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get());
        DomainLanternItem.setUpgradeData(omniPotionResult, LanternUpgradeComponent.DEFAULT.withPotionInstalled(true, 0, 0));
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/omni_potion_fusion"),
                List.of(
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        List.of(new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()))
                ),
                omniPotionResult
        ));

        // 6. Omni + Verdant Fusion
        ItemStack omniVerdantResult = new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get());
        DomainLanternItem.setVerdantData(omniVerdantResult, LanternVerdantComponent.DEFAULT.withInstalled(true));
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/omni_verdant_fusion"),
                List.of(
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        List.of(new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()))
                ),
                omniVerdantResult
        ));

        // 7. Backpack Feed Module installation (shown when Sophisticated Backpacks is present)
        if (ModList.get().isLoaded("sophisticatedbackpacks")) {
            List<ItemStack> allLanterns = new ArrayList<>(standardLanterns);
            allLanterns.add(new ItemStack(LanternItems.SKY_DOMAIN_LANTERN.get()));
            ItemStack bpResult = new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get());
            DomainLanternItem.setFuelData(bpResult, LanternFuelComponent.EMPTY.withBackpackLink(true));
            out.add(new DynamicCraftingEntry(
                    ModConstants.id("showcase/install_backpack_module"),
                    List.of(
                            allLanterns,
                            List.of(new ItemStack(LanternItems.BACKPACK_FEED_MODULE.get()))
                    ),
                    bpResult
            ));
            ItemStack bpShuttle = new ItemStack(WeavingItems.LAW_SHUTTLE.get());
            LawShuttleItem.setConfig(bpShuttle, WeavingComponents.ShuttleConfig.DEFAULT.withBackpackLinked(true));
            out.add(new DynamicCraftingEntry(
                    ModConstants.id("showcase/install_shuttle_backpack_module"),
                    List.of(
                            List.of(new ItemStack(WeavingItems.LAW_SHUTTLE.get())),
                            List.of(new ItemStack(LanternItems.BACKPACK_FEED_MODULE.get()))
                    ),
                    bpShuttle
            ));
        }

        // 8. Crafting-table Fueling showcase (Soul, Amethyst, Blaze, Nightvision, Potion, Verdant, Omni)
        out.add(fuelingEntry("soul", LanternItems.SOUL_DOMAIN_LANTERN.get(), List.of(new ItemStack(Items.SOUL_SAND), new ItemStack(Items.SOUL_SOIL))));
        out.add(fuelingEntry("amethyst", LanternItems.AMETHYST_DOMAIN_LANTERN.get(), List.of(new ItemStack(Items.AMETHYST_SHARD))));
        out.add(fuelingEntry("blaze", LanternItems.BLAZE_DOMAIN_LANTERN.get(), List.of(new ItemStack(Items.BLAZE_POWDER))));
        out.add(fuelingEntry("night_vision", LanternItems.NIGHT_VISION_DOMAIN_LANTERN.get(), List.of(new ItemStack(Items.SPIDER_EYE))));
        out.add(fuelingEntry("potion", LanternItems.POTION_DOMAIN_LANTERN.get(), List.of(new ItemStack(LanternItems.ALCHEMY_FUEL.get()))));
        out.add(fuelingEntry("verdant", LanternItems.VERDANT_DOMAIN_LANTERN.get(), List.of(new ItemStack(Items.BONE_MEAL))));
        out.add(fuelingEntry("omni", LanternItems.OMNI_DOMAIN_LANTERN.get(), List.of(EtherAmalgamItem.createStack(LanternFuelRegistry.allBaseFuelIds(), 46_800))));

        // 9. Counterfeit Emerald synthesis (Emerald Law Thread + Law Shuttle + any item)
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/fake_emerald"),
                List.of(
                        List.of(new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get())),
                        List.of(new ItemStack(WeavingItems.LAW_SHUTTLE.get())),
                        List.of(
                                new ItemStack(Items.DIRT),
                                new ItemStack(Items.COBBLESTONE),
                                new ItemStack(Items.STICK),
                                new ItemStack(Items.OAK_PLANKS),
                                new ItemStack(Items.PAPER)
                        )
                ),
                new ItemStack(WeavingItems.FAKE_EMERALD.get())
        ));

        // 10. Emerald String synthesis (4 Emerald Law Threads + 4 String + Law Shuttle)
        out.add(new DynamicCraftingEntry(
                ModConstants.id("showcase/emerald_string"),
                List.of(
                        List.of(new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get())),
                        List.of(new ItemStack(Items.STRING)),
                        List.of(new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get())),
                        List.of(new ItemStack(Items.STRING)),
                        List.of(new ItemStack(WeavingItems.LAW_SHUTTLE.get())),
                        List.of(new ItemStack(Items.STRING)),
                        List.of(new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get())),
                        List.of(new ItemStack(Items.STRING)),
                        List.of(new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get()))
                ),
                new ItemStack(WeavingItems.EMERALD_STRING.get())
        ));

        return out;
    }

    private static DynamicCraftingEntry fuelingEntry(String suffix, DomainLanternItem lantern, List<ItemStack> fuelVariants) {
        ItemStack fueled = DomainLanternItem.createPrefilledStack(lantern, false, false);
        return new DynamicCraftingEntry(
                ModConstants.id("showcase/fuel_" + suffix),
                List.of(List.of(new ItemStack(lantern)), fuelVariants),
                fueled
        );
    }

    public static List<PedestalEntry> buildPedestalEntries() {
        return List.of(
                new PedestalEntry(
                        ModConstants.id("pedestal/soul"),
                        new ItemStack(LanternItems.SOUL_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.SOUL_PEDESTAL_CORE.get()),
                        Component.translatable("rv.etherloom.pedestal.desc.soul")
                ),
                new PedestalEntry(
                        ModConstants.id("pedestal/potion"),
                        new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.POTION_PEDESTAL_CORE.get()),
                        Component.translatable("rv.etherloom.pedestal.desc.potion")
                ),
                new PedestalEntry(
                        ModConstants.id("pedestal/verdant"),
                        new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.VERDANT_PEDESTAL_CORE.get()),
                        Component.translatable("rv.etherloom.pedestal.desc.verdant")
                ),
                new PedestalEntry(
                        ModConstants.id("pedestal/omni"),
                        new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.OMNI_PEDESTAL_CORE.get()),
                        Component.translatable("rv.etherloom.pedestal.desc.omni")
                )
        );
    }

    public static List<UpgradeEntry> buildUpgradeEntries() {
        String cost4 = EtherloomConfig.getUpgradeCost(0) + " / "
                + EtherloomConfig.getUpgradeCost(1) + " / "
                + EtherloomConfig.getUpgradeCost(2) + " / "
                + EtherloomConfig.getUpgradeCost(3);
        String cost3 = EtherloomConfig.getUpgradeCost(0) + " / "
                + EtherloomConfig.getUpgradeCost(1) + " / "
                + EtherloomConfig.getUpgradeCost(2);

        return List.of(
                new UpgradeEntry(
                        ModConstants.id("upgrade/amethyst"),
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.ASTRAL_UPGRADE_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.amethyst"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.amethyst")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/blaze"),
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.EMBER_UPGRADE_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.blaze"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.blaze")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/soul"),
                        List.of(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.SOULSTONE_UPGRADE_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.soul"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.soul")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/sky"),
                        List.of(new ItemStack(LanternItems.SKY_DOMAIN_LANTERN.get()), new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.SKY_UPGRADE_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.sky"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost3),
                        Component.translatable("rv.etherloom.upgrade.desc.sky")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/elixir_vessel"),
                        List.of(new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()), new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.ELIXIR_VESSEL_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.elixir_vessel"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.elixir_vessel")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/elixir_miasma"),
                        List.of(new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()), new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.ELIXIR_MIASMA_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.elixir_miasma"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.elixir_miasma")
                ),
                new UpgradeEntry(
                        ModConstants.id("upgrade/verdant"),
                        List.of(new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()), new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get())),
                        new ItemStack(LanternItems.VERDANT_UPGRADE_CORE.get()),
                        Component.translatable("rv.etherloom.upgrade.title.verdant"),
                        Component.translatable("rv.etherloom.upgrade.cost", cost4),
                        Component.translatable("rv.etherloom.upgrade.desc.verdant")
                )
        );
    }

    public static List<InfoEntry> buildInfoEntries() {
        List<InfoEntry> list = new ArrayList<>();
        list.add(new InfoEntry(
                ModConstants.id("info/pedestal"),
                List.of(
                        new ItemStack(LanternItems.LANTERN_PEDESTAL.get()),
                        new ItemStack(LanternItems.SOUL_PEDESTAL_CORE.get()),
                        new ItemStack(LanternItems.POTION_PEDESTAL_CORE.get()),
                        new ItemStack(LanternItems.VERDANT_PEDESTAL_CORE.get()),
                        new ItemStack(LanternItems.OMNI_PEDESTAL_CORE.get())
                ),
                Component.translatable("rv.etherloom.info.pedestal.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.pedestal.line1"),
                        Component.translatable("rv.etherloom.info.pedestal.line2"),
                        Component.translatable("rv.etherloom.info.pedestal.line3")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/verdant"),
                List.of(
                        new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.VERDANT_UPGRADE_CORE.get())
                ),
                Component.translatable("rv.etherloom.info.verdant.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.verdant.line1"),
                        Component.translatable("rv.etherloom.info.verdant.line2"),
                        Component.translatable("rv.etherloom.info.verdant.line3")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/omni"),
                List.of(
                        new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get()),
                        EtherAmalgamItem.createStack(LanternFuelRegistry.allBaseFuelIds(), 46_800)
                ),
                Component.translatable("rv.etherloom.info.omni.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.omni.line1"),
                        Component.translatable("rv.etherloom.info.omni.line2")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/potion"),
                List.of(
                        new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.ALCHEMY_FUEL.get())
                ),
                Component.translatable("rv.etherloom.info.potion.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.potion.line1"),
                        Component.translatable("rv.etherloom.info.potion.line2")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/sky"),
                List.of(
                        new ItemStack(LanternItems.SKY_DOMAIN_LANTERN.get()),
                        new ItemStack(LanternItems.SKY_AUTO_REFUEL_CORE.get()),
                        new ItemStack(LanternItems.COMPRESSED_FEATHER.get())
                ),
                Component.translatable("rv.etherloom.info.sky.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.sky.line1"),
                        Component.translatable("rv.etherloom.info.sky.line2")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/soulstone_charm"),
                List.of(
                        new ItemStack(GeneralItems.SOULSTONE_CHARM.get()),
                        SoulstoneCharmItem.createChargedStack()
                ),
                Component.translatable("rv.etherloom.info.soulstone_charm.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.soulstone_charm.line1"),
                        Component.translatable("rv.etherloom.info.soulstone_charm.line2"),
                        Component.translatable("rv.etherloom.info.soulstone_charm.line3")
                )
        ));
        list.add(new InfoEntry(
                ModConstants.id("info/law_weaving"),
                List.of(
                        new ItemStack(WeavingItems.LAW_SHUTTLE.get()),
                        new ItemStack(WeavingItems.WEAVE_GOGGLES.get()),
                        new ItemStack(WeavingItems.WEAVE_VEIL.get()),
                        new ItemStack(WeavingItems.BLANK_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.BOUNCY_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.SLIPPERY_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.BLASTPROOF_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.GLOWING_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.THORNS_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.PHANTOM_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.CLIMBABLE_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.SPEEDY_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.STICKY_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.CUSHION_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.FIREPROOF_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.UPDRAFT_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.EMERALD_LAW_THREAD.get()),
                        new ItemStack(WeavingItems.FAKE_EMERALD.get()),
                        new ItemStack(WeavingItems.FAKE_EMERALD_BLOCK.get()),
                        new ItemStack(WeavingItems.MONEY_HAMMER.get()),
                        new ItemStack(WeavingItems.EMERALD_STRING.get()),
                        new ItemStack(WeavingItems.EMERALD_FISHING_ROD.get())
                ),
                Component.translatable("rv.etherloom.info.law_weaving.title"),
                List.of(
                        Component.translatable("rv.etherloom.info.law_weaving.line1"),
                        Component.translatable("rv.etherloom.info.law_weaving.line2"),
                        Component.translatable("rv.etherloom.info.law_weaving.line3"),
                        Component.translatable("rv.etherloom.info.law_weaving.line4")
                )
        ));
        return list;
    }

    public static List<LawExtractionEntry> buildLawExtractionEntries() {
        List<LawExtractionEntry> out = new ArrayList<>();
        for (LawTrait trait : LawTrait.values()) {
            out.add(new LawExtractionEntry(
                    ModConstants.id("law_extraction/" + trait.id()),
                    trait.sourceItemStacks(),
                    new ItemStack(WeavingItems.BLANK_LAW_THREAD.get(), trait.extractBlankCost()),
                    new ItemStack(WeavingItems.LAW_SHUTTLE.get()),
                    new ItemStack(trait.threadItem()),
                    trait.displayName(),
                    trait.description()
            ));
        }
        return out;
    }

    public record DynamicCraftingEntry(
            ResourceLocation id,
            List<List<ItemStack>> inputs,
            ItemStack output
    ) {
    }

    public record PedestalEntry(
            ResourceLocation id,
            ItemStack lantern,
            ItemStack core,
            Component description
    ) {
    }

    public record UpgradeEntry(
            ResourceLocation id,
            List<ItemStack> targetLanterns,
            ItemStack core,
            Component title,
            Component costSummary,
            Component description
    ) {
    }

    public record InfoEntry(
            ResourceLocation id,
            List<ItemStack> targets,
            Component title,
            List<Component> lines
    ) {
    }

    public record LawExtractionEntry(
            ResourceLocation id,
            List<ItemStack> sourceBlocks,
            ItemStack blankThread,
            ItemStack shuttle,
            ItemStack outputThread,
            Component title,
            Component description
    ) {
    }
}
