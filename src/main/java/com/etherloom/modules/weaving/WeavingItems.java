package com.etherloom.modules.weaving;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers the Law Shuttle, Weave Goggles, and all Blank / Infused Law Thread spools.
 */
public final class WeavingItems {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ModConstants.MOD_ID);

    public static final RegistryObject<LawShuttleItem> LAW_SHUTTLE = ITEMS.register(
            "law_shuttle",
            () -> new LawShuttleItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE))
    );

    public static final RegistryObject<WeaveGogglesItem> WEAVE_GOGGLES = ITEMS.register(
            "weave_goggles",
            () -> new WeaveGogglesItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE))
    );

    public static final RegistryObject<WeaveVeilItem> WEAVE_VEIL = ITEMS.register(
            "weave_veil",
            () -> new WeaveVeilItem(new Item.Properties().durability(240).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> BLANK_LAW_THREAD = ITEMS.register(
            "blank_law_thread",
            () -> new LawThreadItem(null, new Item.Properties().stacksTo(64))
    );

    public static final RegistryObject<LawThreadItem> BOUNCY_LAW_THREAD = ITEMS.register(
            "bouncy_law_thread",
            () -> new LawThreadItem(LawTrait.BOUNCY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> SLIPPERY_LAW_THREAD = ITEMS.register(
            "slippery_law_thread",
            () -> new LawThreadItem(LawTrait.SLIPPERY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> BLASTPROOF_LAW_THREAD = ITEMS.register(
            "blastproof_law_thread",
            () -> new LawThreadItem(LawTrait.BLASTPROOF, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> GLOWING_LAW_THREAD = ITEMS.register(
            "glowing_law_thread",
            () -> new LawThreadItem(LawTrait.GLOWING, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> THORNS_LAW_THREAD = ITEMS.register(
            "thorns_law_thread",
            () -> new LawThreadItem(LawTrait.THORNS, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> PHANTOM_LAW_THREAD = ITEMS.register(
            "phantom_law_thread",
            () -> new LawThreadItem(LawTrait.PHANTOM, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> CLIMBABLE_LAW_THREAD = ITEMS.register(
            "climbable_law_thread",
            () -> new LawThreadItem(LawTrait.CLIMBABLE, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> SPEEDY_LAW_THREAD = ITEMS.register(
            "speedy_law_thread",
            () -> new LawThreadItem(LawTrait.SPEEDY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> STICKY_LAW_THREAD = ITEMS.register(
            "sticky_law_thread",
            () -> new LawThreadItem(LawTrait.STICKY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> CUSHION_LAW_THREAD = ITEMS.register(
            "cushion_law_thread",
            () -> new LawThreadItem(LawTrait.CUSHION, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> FIREPROOF_LAW_THREAD = ITEMS.register(
            "fireproof_law_thread",
            () -> new LawThreadItem(LawTrait.FIREPROOF, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<LawThreadItem> UPDRAFT_LAW_THREAD = ITEMS.register(
            "updraft_law_thread",
            () -> new LawThreadItem(LawTrait.UPDRAFT, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    private WeavingItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
