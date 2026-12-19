package com.etherloom.modules.lantern.block;

import com.etherloom.core.ModConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class LanternBlocks {

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ModConstants.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ModConstants.MOD_ID);

    public static final RegistryObject<LanternPedestalBlock> LANTERN_PEDESTAL = BLOCKS.register(
            "lantern_pedestal",
            () -> new LanternPedestalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .requiresCorrectToolForDrops()
                    .strength(3.5f, 6.0f)
                    .sound(SoundType.DEEPSLATE_TILES)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(LanternPedestalBlock.LIT)
                            ? 12
                            : (state.getValue(LanternPedestalBlock.HAS_CORE) ? 5 : 0)))
    );

    public static final RegistryObject<BlockEntityType<LanternPedestalBlockEntity>> LANTERN_PEDESTAL_BE =
            BLOCK_ENTITIES.register(
                    "lantern_pedestal",
                    () -> BlockEntityType.Builder.of(LanternPedestalBlockEntity::new, LANTERN_PEDESTAL.get()).build(null)
            );

    private LanternBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }
}
