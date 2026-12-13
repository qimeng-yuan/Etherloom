package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Shared mineral ore blocks used for crafting processed Etherloom upgrade materials.
 * Tagged under {@code #c:ores} for other mods, while excluded from Etherloom's Amethyst tracker.
 */
public final class GeneralBlocks {

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ModConstants.MOD_ID);

    public static final DeferredBlock<Block> ASTRAL_ORE = BLOCKS.register(
            "astral_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), stoneOreProps(MapColor.COLOR_PURPLE))
    );

    public static final DeferredBlock<Block> DEEPSLATE_ASTRAL_ORE = BLOCKS.register(
            "deepslate_astral_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), deepslateOreProps(MapColor.COLOR_PURPLE))
    );

    public static final DeferredBlock<Block> EMBER_ORE = BLOCKS.register(
            "ember_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), stoneOreProps(MapColor.COLOR_ORANGE))
    );

    public static final DeferredBlock<Block> DEEPSLATE_EMBER_ORE = BLOCKS.register(
            "deepslate_ember_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), deepslateOreProps(MapColor.COLOR_ORANGE))
    );

    public static final DeferredBlock<Block> SOULSTONE_ORE = BLOCKS.register(
            "soulstone_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), stoneOreProps(MapColor.COLOR_CYAN))
    );

    public static final DeferredBlock<Block> DEEPSLATE_SOULSTONE_ORE = BLOCKS.register(
            "deepslate_soulstone_ore",
            () -> new DropExperienceBlock(UniformInt.of(3, 6), deepslateOreProps(MapColor.COLOR_CYAN))
    );

    public static final DeferredBlock<Block> SKY_ORE = BLOCKS.register(
            "sky_ore",
            () -> new DropExperienceBlock(UniformInt.of(4, 7), stoneOreProps(MapColor.COLOR_LIGHT_BLUE))
    );

    public static final DeferredBlock<Block> DEEPSLATE_SKY_ORE = BLOCKS.register(
            "deepslate_sky_ore",
            () -> new DropExperienceBlock(UniformInt.of(4, 7), deepslateOreProps(MapColor.COLOR_LIGHT_BLUE))
    );

    private GeneralBlocks() {
    }

    private static BlockBehaviour.Properties stoneOreProps(MapColor color) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .requiresCorrectToolForDrops()
                .strength(3.2f, 3.0f)
                .sound(SoundType.STONE)
                .lightLevel(state -> 4);
    }

    private static BlockBehaviour.Properties deepslateOreProps(MapColor color) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .requiresCorrectToolForDrops()
                .strength(4.6f, 3.0f)
                .sound(SoundType.DEEPSLATE)
                .lightLevel(state -> 5);
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
