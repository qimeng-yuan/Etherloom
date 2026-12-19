package com.etherloom.modules.general;

import com.etherloom.core.ModConstants;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class GeneralBlocks {

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ModConstants.MOD_ID);

    public static final RegistryObject<Block> ASTRAL_ORE = BLOCKS.register(
            "astral_ore",
            () -> new DropExperienceBlock(stoneOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> DEEPSLATE_ASTRAL_ORE = BLOCKS.register(
            "deepslate_astral_ore",
            () -> new DropExperienceBlock(deepslateOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> EMBER_ORE = BLOCKS.register(
            "ember_ore",
            () -> new DropExperienceBlock(stoneOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> DEEPSLATE_EMBER_ORE = BLOCKS.register(
            "deepslate_ember_ore",
            () -> new DropExperienceBlock(deepslateOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> SOULSTONE_ORE = BLOCKS.register(
            "soulstone_ore",
            () -> new DropExperienceBlock(stoneOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> DEEPSLATE_SOULSTONE_ORE = BLOCKS.register(
            "deepslate_soulstone_ore",
            () -> new DropExperienceBlock(deepslateOreProps(), UniformInt.of(3, 6))
    );

    public static final RegistryObject<Block> SKY_ORE = BLOCKS.register(
            "sky_ore",
            () -> new DropExperienceBlock(stoneOreProps(), UniformInt.of(4, 7))
    );

    public static final RegistryObject<Block> DEEPSLATE_SKY_ORE = BLOCKS.register(
            "deepslate_sky_ore",
            () -> new DropExperienceBlock(deepslateOreProps(), UniformInt.of(4, 7))
    );

    private GeneralBlocks() {
    }

    private static BlockBehaviour.Properties stoneOreProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.STONE)
                .requiresCorrectToolForDrops()
                .strength(3.2f, 3.0f)
                .sound(SoundType.STONE);
    }

    private static BlockBehaviour.Properties deepslateOreProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.DEEPSLATE)
                .requiresCorrectToolForDrops()
                .strength(4.6f, 3.0f)
                .sound(SoundType.DEEPSLATE);
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
