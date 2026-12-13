package com.etherloom.modules.weaving;

import com.etherloom.core.ModConstants;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the Law Shuttle and all Blank / Infused Law Thread spools.
 */
public final class WeavingItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModConstants.MOD_ID);

    public static final DeferredItem<LawShuttleItem> LAW_SHUTTLE = ITEMS.register(
            "law_shuttle",
            () -> new LawShuttleItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE))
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

    private WeavingItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
