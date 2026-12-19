package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class GeneralItems {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ModConstants.MOD_ID);

    public static final RegistryObject<Item> PRISM_CORE = simple("prism_core");

    // Ore BlockItems
    public static final RegistryObject<BlockItem> ASTRAL_ORE = blockItem("astral_ore", GeneralBlocks.ASTRAL_ORE);
    public static final RegistryObject<BlockItem> DEEPSLATE_ASTRAL_ORE = blockItem("deepslate_astral_ore", GeneralBlocks.DEEPSLATE_ASTRAL_ORE);
    public static final RegistryObject<BlockItem> EMBER_ORE = blockItem("ember_ore", GeneralBlocks.EMBER_ORE);
    public static final RegistryObject<BlockItem> DEEPSLATE_EMBER_ORE = blockItem("deepslate_ember_ore", GeneralBlocks.DEEPSLATE_EMBER_ORE);
    public static final RegistryObject<BlockItem> SOULSTONE_ORE = blockItem("soulstone_ore", GeneralBlocks.SOULSTONE_ORE);
    public static final RegistryObject<BlockItem> DEEPSLATE_SOULSTONE_ORE = blockItem("deepslate_soulstone_ore", GeneralBlocks.DEEPSLATE_SOULSTONE_ORE);
    public static final RegistryObject<BlockItem> SKY_ORE = blockItem("sky_ore", GeneralBlocks.SKY_ORE);
    public static final RegistryObject<BlockItem> DEEPSLATE_SKY_ORE = blockItem("deepslate_sky_ore", GeneralBlocks.DEEPSLATE_SKY_ORE);

    // Raw mined minerals
    public static final RegistryObject<Item> RAW_ASTRAL_CRYSTAL = simple("raw_astral_crystal");
    public static final RegistryObject<Item> RAW_EMBER_ORE = simple("raw_ember_ore");
    public static final RegistryObject<Item> RAW_SOULSTONE = simple("raw_soulstone");
    public static final RegistryObject<Item> RAW_SKY_CRYSTAL = simple("raw_sky_crystal");

    // Smelted ingots
    public static final RegistryObject<Item> ASTRAL_INGOT = simple("astral_ingot");
    public static final RegistryObject<Item> EMBER_INGOT = simple("ember_ingot");
    public static final RegistryObject<Item> SOULSTONE_INGOT = simple("soulstone_ingot");
    public static final RegistryObject<Item> SKY_INGOT = simple("sky_ingot");

    // Relics & Charms
    public static final RegistryObject<SoulstoneCharmItem> SOULSTONE_CHARM = ITEMS.register(
            "soulstone_charm",
            () -> new SoulstoneCharmItem(new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant())
    );

    private GeneralItems() {
    }

    private static RegistryObject<Item> simple(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<BlockItem> blockItem(String name, RegistryObject<Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
