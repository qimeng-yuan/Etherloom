package com.etherloom.modules.weaving;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the Law Shuttle, Weave Goggles, and all Blank / Infused Law Thread spools.
 */
public final class WeavingItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModConstants.MOD_ID);

    public static final DeferredItem<LawShuttleItem> LAW_SHUTTLE = ITEMS.register(
            "law_shuttle",
            () -> new LawShuttleItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE))
    );

    public static final DeferredItem<WeaveGogglesItem> WEAVE_GOGGLES = ITEMS.register(
            "weave_goggles",
            () -> new WeaveGogglesItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE))
    );

    public static final DeferredItem<WeaveVeilItem> WEAVE_VEIL = ITEMS.register(
            "weave_veil",
            () -> new WeaveVeilItem(new Item.Properties().durability(240).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> BLANK_LAW_THREAD = ITEMS.register(
            "blank_law_thread",
            () -> new LawThreadItem(null, new Item.Properties().stacksTo(64))
    );

    public static final DeferredItem<LawThreadItem> BOUNCY_LAW_THREAD = ITEMS.register(
            "bouncy_law_thread",
            () -> new LawThreadItem(LawTrait.BOUNCY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> SLIPPERY_LAW_THREAD = ITEMS.register(
            "slippery_law_thread",
            () -> new LawThreadItem(LawTrait.SLIPPERY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> BLASTPROOF_LAW_THREAD = ITEMS.register(
            "blastproof_law_thread",
            () -> new LawThreadItem(LawTrait.BLASTPROOF, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> GLOWING_LAW_THREAD = ITEMS.register(
            "glowing_law_thread",
            () -> new LawThreadItem(LawTrait.GLOWING, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> THORNS_LAW_THREAD = ITEMS.register(
            "thorns_law_thread",
            () -> new LawThreadItem(LawTrait.THORNS, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> PHANTOM_LAW_THREAD = ITEMS.register(
            "phantom_law_thread",
            () -> new LawThreadItem(LawTrait.PHANTOM, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> CLIMBABLE_LAW_THREAD = ITEMS.register(
            "climbable_law_thread",
            () -> new LawThreadItem(LawTrait.CLIMBABLE, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> SPEEDY_LAW_THREAD = ITEMS.register(
            "speedy_law_thread",
            () -> new LawThreadItem(LawTrait.SPEEDY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> STICKY_LAW_THREAD = ITEMS.register(
            "sticky_law_thread",
            () -> new LawThreadItem(LawTrait.STICKY, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> CUSHION_LAW_THREAD = ITEMS.register(
            "cushion_law_thread",
            () -> new LawThreadItem(LawTrait.CUSHION, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> FIREPROOF_LAW_THREAD = ITEMS.register(
            "fireproof_law_thread",
            () -> new LawThreadItem(LawTrait.FIREPROOF, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> UPDRAFT_LAW_THREAD = ITEMS.register(
            "updraft_law_thread",
            () -> new LawThreadItem(LawTrait.UPDRAFT, new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<LawThreadItem> EMERALD_LAW_THREAD = ITEMS.register(
            "emerald_law_thread",
            () -> new LawThreadItem(LawTrait.EMERALD, new Item.Properties().durability(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<FakeEmeraldItem> FAKE_EMERALD = ITEMS.register(
            "fake_emerald",
            () -> new FakeEmeraldItem(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON))
    );

    public static final DeferredItem<BlockItem> FAKE_EMERALD_BLOCK = ITEMS.register(
            "fake_emerald_block",
            () -> new BlockItem(WeavingBlocks.FAKE_EMERALD_BLOCK.get(), new Item.Properties().rarity(Rarity.COMMON))
    );

    public static final DeferredItem<MoneyHammerItem> MONEY_HAMMER = ITEMS.register(
            "money_hammer",
            () -> new MoneyHammerItem(new Item.Properties()
                    .durability(10)
                    .rarity(Rarity.RARE)
                    .attributes(MoneyHammerItem.createAttributes()))
    );

    public static final DeferredItem<Item> EMERALD_STRING = ITEMS.register(
            "emerald_string",
            () -> new Item(new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<EmeraldFishingRodItem> EMERALD_FISHING_ROD = ITEMS.register(
            "emerald_fishing_rod",
            () -> new EmeraldFishingRodItem(new Item.Properties().durability(128).rarity(Rarity.UNCOMMON))
    );

    private WeavingItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
