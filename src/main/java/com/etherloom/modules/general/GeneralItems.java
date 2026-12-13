package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Shared cross-module materials, ores, raw minerals, and smelted ingots.
 */
public final class GeneralItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModConstants.MOD_ID);

    public static final DeferredItem<Item> PRISM_CORE = ITEMS.registerSimpleItem("prism_core");

    // Ore BlockItems
    public static final DeferredItem<BlockItem> ASTRAL_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.ASTRAL_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_ASTRAL_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.DEEPSLATE_ASTRAL_ORE);
    public static final DeferredItem<BlockItem> EMBER_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.EMBER_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_EMBER_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.DEEPSLATE_EMBER_ORE);
    public static final DeferredItem<BlockItem> SOULSTONE_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.SOULSTONE_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_SOULSTONE_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.DEEPSLATE_SOULSTONE_ORE);
    public static final DeferredItem<BlockItem> SKY_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.SKY_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_SKY_ORE = ITEMS.registerSimpleBlockItem(GeneralBlocks.DEEPSLATE_SKY_ORE);

    // Raw mined minerals
    public static final DeferredItem<Item> RAW_ASTRAL_CRYSTAL = ITEMS.registerSimpleItem("raw_astral_crystal");
    public static final DeferredItem<Item> RAW_EMBER_ORE = ITEMS.registerSimpleItem("raw_ember_ore");
    public static final DeferredItem<Item> RAW_SOULSTONE = ITEMS.registerSimpleItem("raw_soulstone");
    public static final DeferredItem<Item> RAW_SKY_CRYSTAL = ITEMS.registerSimpleItem("raw_sky_crystal");

    // Smelted ingots
    public static final DeferredItem<Item> ASTRAL_INGOT = ITEMS.registerSimpleItem("astral_ingot");
    public static final DeferredItem<Item> EMBER_INGOT = ITEMS.registerSimpleItem("ember_ingot");
    public static final DeferredItem<Item> SOULSTONE_INGOT = ITEMS.registerSimpleItem("soulstone_ingot");
    public static final DeferredItem<Item> SKY_INGOT = ITEMS.registerSimpleItem("sky_ingot");

    // Relics & Charms
    public static final DeferredItem<SoulstoneCharmItem> SOULSTONE_CHARM = ITEMS.register(
            "soulstone_charm",
            () -> new SoulstoneCharmItem(new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .component(GeneralComponents.SOULSTONE_CHARM_CHARGE.get(), 0))
    );

    private GeneralItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
