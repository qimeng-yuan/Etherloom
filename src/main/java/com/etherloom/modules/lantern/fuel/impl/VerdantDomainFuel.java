package com.etherloom.modules.lantern.fuel.impl;

import com.etherloom.core.ModBlockTags;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FungusBlock;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.KelpPlantBlock;
import net.minecraft.world.level.block.MossBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.NyliumBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Verdant / Fertility domain fuel ({@link Items#BONE_MEAL}):
 * <ul>
 *   <li>Accelerates growth of nearby vanilla &amp; modded crops, saplings, bushes, and stems</li>
 *   <li>Gently restores hunger &amp; saturation for the wearer (or nearby players on a pedestal)</li>
 *   <li>At Lv.2+, automatically harvests mature crops and replants seeds while routing drops into
 *       a bound container (any NeoForge {@link IItemHandler} block), pedestal-adjacent container,
 *       linked Sophisticated Backpack, or player inventory</li>
 * </ul>
 */
public final class VerdantDomainFuel implements LanternFuelType {

    public static final int TICKS_PER_BONE_MEAL = 6_000; // 5 minutes
    public static final int MAX_FUEL_TICKS = 60_000;     // 50 minutes (10 units)

    private static final Direction[] PEDESTAL_DEPOSIT_ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    @Override
    public String id() {
        return "verdant";
    }

    @Override
    public int modelIndex() {
        return 8;
    }

    @Override
    public int colorRgb() {
        return 0x22C55E;
    }

    @Override
    public int maxFuelTicks() {
        return MAX_FUEL_TICKS;
    }

    @Override
    public int ticksPerIngredient() {
        return TICKS_PER_BONE_MEAL;
    }

    @Override
    public double domainRadius() {
        return 4.0;
    }

    @Override
    public boolean isSpecialStandalone() {
        return true;
    }

    @Override
    public boolean matchesIngredient(ItemStack stack) {
        return stack.is(Items.BONE_MEAL);
    }

    @Override
    public ItemStack createRefundItem() {
        return new ItemStack(Items.BONE_MEAL);
    }

    @Override
    public void tickDomain(ServerLevel level, ServerPlayer player, ItemStack lanternStack, long serverTick) {
        // Driven by tickVerdantDomain for unified player & pedestal execution
    }

    /**
     * Executes Verdant domain effects for either a player-carried lantern or a pedestal-mounted lantern.
     *
     * @return {@code true} if at least one Verdant sub-feature is enabled (so fuel is consumed)
     */
    public static boolean tickVerdantDomain(
            ServerLevel level,
            BlockPos origin,
            @Nullable ServerPlayer wearer,
            ItemStack lanternStack,
            long serverTick,
            @Nullable Set<String> executedEffects,
            boolean isPedestal
    ) {
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lanternStack);
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);

        if (isPedestal) {
            if (!verdant.hasAnyFeatureEnabled()) {
                return false;
            }
        } else {
            // While carried by a player, gentle satiation & personal farmland trample protection are active;
            // crop growth & auto-harvest strictly require a Light-Domain Pedestal
            if (!verdant.satiationEnabled() && !verdant.preventTrample()) {
                return false;
            }
        }
        if (executedEffects != null && !executedEffects.add("verdant")) {
            return false;
        }

        int lvl = verdant.level();
        int radius = verdant.radius();

        // Ambient emerald leaf-sparkle particles
        if (fuelData.ambientParticles() && serverTick % 15 == 0) {
            double px = wearer != null ? wearer.getX() : (origin.getX() + 0.5);
            double py = wearer != null ? (wearer.getY() + 0.9) : (origin.getY() + 1.15);
            double pz = wearer != null ? wearer.getZ() : (origin.getZ() + 0.5);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, px, py, pz, 1, 0.45, 0.25, 0.45, 0.01);
        }

        // 1. Crop & Sapling Growth Acceleration (strictly pedestal-only; 3-of-5 cadence = exact 60% overall rate)
        if (isPedestal && verdant.growthEnabled()) {
            long growthStep = Math.floorDiv(serverTick, 5L);
            if (Math.floorMod(growthStep, 5L) < 3L) {
                tickGrowthBoost(level, origin, radius, lvl);
            }
        }

        // 2. Gentle Hunger & Saturation Restoration (active both worn & on pedestal)
        if (verdant.satiationEnabled()) {
            int interval = Math.max(60, 140 - lvl * 20); // Lv.0=7s, Lv.1=6s, Lv.2=5s, Lv.3=4s, Lv.4=3s
            if (serverTick % interval == 0) {
                if (wearer != null) {
                    feedPlayerGently(wearer, lvl);
                } else if (isPedestal) {
                    AABB box = new AABB(origin).inflate(Math.max(8, radius));
                    for (ServerPlayer nearby : level.getEntitiesOfClass(ServerPlayer.class, box, p -> p.isAlive() && !p.isSpectator())) {
                        feedPlayerGently(nearby, lvl);
                    }
                }
            }
        }

        // 3. Lv.2+ Auto-Harvest & Smart Seed Replant (strictly pedestal-only)
        if (isPedestal && verdant.isAutoHarvestActive()) {
            tickAutoHarvest(level, origin, radius, lvl, wearer, lanternStack, verdant, fuelData, serverTick, true);
        }

        return true;
    }

    private static void feedPlayerGently(ServerPlayer player, int level) {
        FoodData food = player.getFoodData();
        if (food.needsFood()) {
            int nutrition = level >= 3 ? 2 : 1;
            float sat = level >= 2 ? 0.35f : 0.2f;
            food.eat(nutrition, sat);
        } else if (food.getSaturationLevel() < 4.0f + level * 1.5f) {
            food.setSaturation(Math.min(food.getFoodLevel(), food.getSaturationLevel() + 0.5f));
        }
    }

    private static void tickGrowthBoost(ServerLevel level, BlockPos origin, int radius, int tier) {
        RandomSource rand = level.random;
        int samples = 8 + tier * 7;          // 8..36 random checks per 5-tick step (~25% calmer)
        int maxTriggers = 1 + (tier * 3) / 4; // 1, 1, 2, 3, 4 actual growth triggers per 5-tick step
        int triggered = 0;

        int span = radius * 2 + 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int i = 0; i < samples && triggered < maxTriggers; i++) {
            int dx = rand.nextInt(span) - radius;
            int dy = rand.nextInt(5) - 1;
            int dz = rand.nextInt(span) - radius;
            cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);

            if (!level.isLoaded(cursor)) {
                continue;
            }
            BlockState state = level.getBlockState(cursor);
            if (state.isAir() || state.is(ModBlockTags.VERDANT_BLACKLIST)) {
                continue;
            }

            Block block = state.getBlock();
            if (block instanceof NetherWartBlock
                    || block instanceof SugarCaneBlock
                    || block instanceof CactusBlock) {
                state.randomTick(level, cursor.immutable(), rand);
                level.sendParticles(
                        ParticleTypes.HAPPY_VILLAGER,
                        cursor.getX() + 0.5, cursor.getY() + 0.5, cursor.getZ() + 0.5,
                        1, 0.25, 0.2, 0.25, 0.01
                );
                triggered++;
                continue;
            }

            if (block instanceof BonemealableBlock bonemealable && isEligibleForGrowthBoost(state, block)) {
                BlockPos immutable = cursor.immutable();
                if (bonemealable.isValidBonemealTarget(level, immutable, state, false)) {
                    // For saplings, use randomTick + occasional bonemeal so trees grow briskly without instant lag spikes
                    if (block instanceof SaplingBlock) {
                        if (rand.nextInt(3) == 0) {
                            bonemealable.performBonemeal(level, rand, immutable, state);
                        } else {
                            state.randomTick(level, immutable, rand);
                        }
                    } else if (bonemealable.isBonemealSuccess(level, rand, immutable, state)) {
                        bonemealable.performBonemeal(level, rand, immutable, state);
                    } else {
                        state.randomTick(level, immutable, rand);
                    }
                    level.sendParticles(
                            ParticleTypes.HAPPY_VILLAGER,
                            immutable.getX() + 0.5, immutable.getY() + 0.45, immutable.getZ() + 0.5,
                            2, 0.25, 0.2, 0.25, 0.01
                    );
                    triggered++;
                }
            }
        }
    }

    private static boolean isEligibleForGrowthBoost(BlockState state, Block block) {
        // Never trigger lawn/terrain spreading blocks (prevents tall grass & flowers flooding terrain)
        if (block instanceof GrassBlock
                || block instanceof MossBlock
                || block instanceof NyliumBlock
                || block instanceof TallGrassBlock
                || block instanceof DoublePlantBlock
                || block instanceof SeagrassBlock
                || block instanceof TallSeagrassBlock
                || block instanceof KelpBlock
                || block instanceof KelpPlantBlock
                || block instanceof FlowerBlock
                || block instanceof FungusBlock
                || block instanceof MushroomBlock
                || block instanceof AttachedStemBlock) {
            return false;
        }
        if (block instanceof CropBlock
                || block instanceof SaplingBlock
                || block instanceof StemBlock
                || block instanceof SweetBerryBushBlock
                || block instanceof CocoaBlock
                || block instanceof BambooStalkBlock
                || block instanceof CaveVines) {
            return true;
        }
        // Automatically boost modded crops/saplings tagged under #c:crops, #minecraft:crops, #minecraft:saplings, or #etherloom:verdant_harvestable
        return state.is(ModBlockTags.COMMON_CROPS)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(ModBlockTags.VERDANT_HARVESTABLE);
    }

    private static void tickAutoHarvest(
            ServerLevel level,
            BlockPos origin,
            int radius,
            int tier,
            @Nullable ServerPlayer wearer,
            ItemStack lanternStack,
            LanternVerdantComponent verdant,
            LanternFuelComponent fuelData,
            long serverTick,
            boolean isPedestal
    ) {
        int span = radius * 2 + 1;
        int yLevels = 5; // origin.y - 1 .. origin.y + 3
        int totalVolume = span * span * yLevels;
        int checksPerStep = Math.min(totalVolume, 140 + tier * 50); // Smooth rotating sweep, tiny CPU budget
        int maxHarvests = Math.min(8, 1 + tier);                   // 3..5 crops per 5 ticks (Lv.2..4)

        long stepIndex = Math.floorDiv(serverTick, 5L);
        int startIndex = (int) Math.floorMod(stepIndex * checksPerStep, totalVolume);

        int harvested = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int i = 0; i < checksPerStep && harvested < maxHarvests; i++) {
            int linear = (startIndex + i) % totalVolume;
            int dy = (linear % yLevels) - 1;
            int rem = linear / yLevels;
            int dz = (rem % span) - radius;
            int dx = (rem / span) - radius;

            cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
            if (!level.isLoaded(cursor)) {
                continue;
            }
            BlockState state = level.getBlockState(cursor);
            if (state.isAir() || state.is(ModBlockTags.VERDANT_BLACKLIST)) {
                continue;
            }

            if (tryHarvestAndReplant(level, cursor.immutable(), state, tier, wearer, verdant, fuelData, origin, isPedestal)) {
                harvested++;
            }
        }
    }

    private static boolean tryHarvestAndReplant(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            int tier,
            @Nullable ServerPlayer wearer,
            LanternVerdantComponent verdant,
            LanternFuelComponent fuelData,
            BlockPos origin,
            boolean isPedestal
    ) {
        Block block = state.getBlock();

        // 1. Standard & modded CropBlock (Wheat, Carrot, Potato, Beetroot, Farmer's Delight, Mystical Agriculture, etc.)
        if (block instanceof CropBlock crop) {
            if (!crop.isMaxAge(state)) {
                return false;
            }
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            List<ItemStack> drops = collectBlockDrops(level, pos, state, wearer, tier);
            Item seedItem = resolveSeedItem(level, pos, state, block);
            boolean replanted = consumeSeedForReplant(drops, seedItem, level, verdant, wearer, origin, isPedestal);
            BlockState nextState = replanted ? crop.getStateForAge(0) : Blocks.AIR.defaultBlockState();
            level.setBlock(pos, nextState, Block.UPDATE_ALL);
            depositDrops(level, pos, drops, verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 2. Nether Wart
        if (block instanceof NetherWartBlock) {
            if (state.getValue(NetherWartBlock.AGE) < NetherWartBlock.MAX_AGE) {
                return false;
            }
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            List<ItemStack> drops = collectBlockDrops(level, pos, state, wearer, tier);
            boolean replanted = consumeSeedForReplant(drops, Items.NETHER_WART, level, verdant, wearer, origin, isPedestal);
            level.setBlock(pos, replanted ? state.setValue(NetherWartBlock.AGE, 0) : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            depositDrops(level, pos, drops, verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 3. Cocoa Beans (preserves FACING)
        if (block instanceof CocoaBlock) {
            if (state.getValue(CocoaBlock.AGE) < CocoaBlock.MAX_AGE) {
                return false;
            }
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            List<ItemStack> drops = collectBlockDrops(level, pos, state, wearer, tier);
            boolean replanted = consumeSeedForReplant(drops, Items.COCOA_BEANS, level, verdant, wearer, origin, isPedestal);
            level.setBlock(pos, replanted ? state.setValue(CocoaBlock.AGE, 0) : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            depositDrops(level, pos, drops, verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 4. Sweet Berry Bush (pick ripe berries without uprooting bush)
        if (block instanceof SweetBerryBushBlock) {
            int age = state.getValue(SweetBerryBushBlock.AGE);
            if (age < SweetBerryBushBlock.MAX_AGE) {
                return false;
            }
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            int berryCount = 2 + level.random.nextInt(2) + (tier >= 4 && level.random.nextFloat() < 0.35f ? 1 : 0);
            level.setBlock(pos, state.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_CLIENTS);
            depositDrops(level, pos, List.of(new ItemStack(Items.SWEET_BERRIES, berryCount)), verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 5. Cave Vines (Glow Berries)
        if (block instanceof CaveVines && state.hasProperty(CaveVines.BERRIES) && state.getValue(CaveVines.BERRIES)) {
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            int count = (tier >= 4 && level.random.nextFloat() < 0.3f) ? 2 : 1;
            level.setBlock(pos, state.setValue(CaveVines.BERRIES, false), Block.UPDATE_CLIENTS);
            depositDrops(level, pos, List.of(new ItemStack(Items.GLOW_BERRIES, count)), verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 6. Tall vertical stalks (Sugar Cane, Cactus, Bamboo) — harvest upper segments only, preserving root!
        if (block instanceof SugarCaneBlock || block instanceof CactusBlock || block instanceof BambooStalkBlock) {
            BlockPos below = pos.below();
            BlockPos above = pos.above();
            if (!level.getBlockState(below).is(block) || level.getBlockState(above).is(block)) {
                return false; // Only harvest topmost segment when >= 2 tall so roots stay untouched
            }
            if (!canModifyBlock(level, pos, state, wearer)) {
                return false;
            }
            List<ItemStack> drops = collectBlockDrops(level, pos, state, wearer, tier);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            depositDrops(level, pos, drops, verdant, fuelData, wearer, origin, isPedestal);
            spawnHarvestEffect(level, pos);
            return true;
        }

        // 7. Generic modded crop compatibility (#c:crops, #minecraft:crops, #etherloom:verdant_harvestable with integer "age" property)
        if (state.is(ModBlockTags.COMMON_CROPS)
                || state.is(BlockTags.CROPS)
                || state.is(ModBlockTags.VERDANT_HARVESTABLE)) {
            IntegerProperty ageProp = findAgeProperty(state);
            if (ageProp != null) {
                int maxAge = Collections.max(ageProp.getPossibleValues());
                int minAge = Collections.min(ageProp.getPossibleValues());
                if (state.getValue(ageProp) < maxAge) {
                    return false;
                }
                if (!canModifyBlock(level, pos, state, wearer)) {
                    return false;
                }
                List<ItemStack> drops = collectBlockDrops(level, pos, state, wearer, tier);
                Item seedItem = resolveSeedItem(level, pos, state, block);
                boolean replanted = consumeSeedForReplant(drops, seedItem, level, verdant, wearer, origin, isPedestal);
                BlockState nextState = replanted ? state.setValue(ageProp, minAge) : Blocks.AIR.defaultBlockState();
                level.setBlock(pos, nextState, Block.UPDATE_ALL);
                depositDrops(level, pos, drops, verdant, fuelData, wearer, origin, isPedestal);
                spawnHarvestEffect(level, pos);
                return true;
            }
        }

        return false;
    }

    private static boolean canModifyBlock(ServerLevel level, BlockPos pos, BlockState state, @Nullable ServerPlayer wearer) {
        if (wearer == null) {
            return true;
        }
        if (!level.mayInteract(wearer, pos)) {
            return false;
        }
        BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, pos, state, wearer);
        MinecraftForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }

    private static List<ItemStack> collectBlockDrops(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            @Nullable ServerPlayer wearer,
            int tier
    ) {
        BlockEntity be = level.getBlockEntity(pos);
        List<ItemStack> raw = Block.getDrops(state, level, pos, be, wearer, ItemStack.EMPTY);
        List<ItemStack> drops = new ArrayList<>(raw.size() + 1);
        for (ItemStack s : raw) {
            if (!s.isEmpty()) {
                drops.add(s.copy());
            }
        }
        // Lv.4 Verdant harvest bonus: 25% chance for +1 bonus produce
        if (tier >= 4 && !drops.isEmpty() && level.random.nextFloat() < 0.25f) {
            ItemStack bonus = drops.get(0).copyWithCount(1);
            drops.add(bonus);
        }
        return drops;
    }

    @Nullable
    private static Item resolveSeedItem(ServerLevel level, BlockPos pos, BlockState state, Block block) {
        try {
            @SuppressWarnings("deprecation")
            ItemStack clone = block.getCloneItemStack(level, pos, state);
            if (!clone.isEmpty()) {
                return clone.getItem();
            }
        } catch (Throwable ignored) {
        }
        Item asItem = block.asItem();
        return asItem == Items.AIR ? null : asItem;
    }

    /**
     * Attempts to consume 1 matching seed so replanting is fair and never duplicates seeds:
     * checks harvested drops first (standard for vanilla &amp; modded crops), then bound container / player inventory.
     */
    private static boolean consumeSeedForReplant(
            List<ItemStack> drops,
            @Nullable Item seedItem,
            ServerLevel level,
            LanternVerdantComponent verdant,
            @Nullable ServerPlayer wearer,
            BlockPos origin,
            boolean isPedestal
    ) {
        if (seedItem == null || seedItem == Items.AIR) {
            // Check if any drop is a BlockItem (common for modded crops)
            for (int i = 0; i < drops.size(); i++) {
                ItemStack s = drops.get(i);
                if (!s.isEmpty() && s.getItem() instanceof BlockItem) {
                    s.shrink(1);
                    if (s.isEmpty()) {
                        drops.remove(i);
                    }
                    return true;
                }
            }
            return true; // Safe fallback for custom bushes/crops without explicit seed item
        }

        // 1. Prefer taking 1 seed out of the crop's own harvested drops
        for (int i = 0; i < drops.size(); i++) {
            ItemStack s = drops.get(i);
            if (s.is(seedItem) && !s.isEmpty()) {
                s.shrink(1);
                if (s.isEmpty()) {
                    drops.remove(i);
                }
                return true;
            }
        }

        // 2. Fallback: pull 1 seed from bound container
        IItemHandler bound = resolveBoundContainer(level, verdant);
        if (bound != null && extractOneItem(bound, seedItem)) {
            return true;
        }

        // 3. Fallback: pull 1 seed from pedestal-adjacent container
        if (isPedestal) {
            for (Direction dir : PEDESTAL_DEPOSIT_ORDER) {
                IItemHandler adj = resolveContainerAt(level, origin.relative(dir), dir.getOpposite());
                if (adj != null && extractOneItem(adj, seedItem)) {
                    return true;
                }
            }
        }

        // 4. Fallback: pull 1 seed from wearer's inventory
        if (wearer != null) {
            for (int i = 0; i < wearer.getInventory().getContainerSize(); i++) {
                ItemStack invStack = wearer.getInventory().getItem(i);
                if (invStack.is(seedItem) && !invStack.isEmpty()) {
                    invStack.shrink(1);
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean extractOneItem(IItemHandler handler, Item target) {
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.is(target) && !stack.isEmpty()) {
                if (!handler.extractItem(i, 1, true).isEmpty()) {
                    return !handler.extractItem(i, 1, false).isEmpty();
                }
            }
        }
        return false;
    }

    /**
     * Routes harvested drops in strict compatibility-first priority order:
     * <ol>
     *   <li>Bound NeoForge {@link IItemHandler} container (chests, barrels, Sophisticated Storage, drawers, vaults, etc.)</li>
     *   <li>If on a Pedestal: adjacent {@link IItemHandler} container (below first, then 4 sides)</li>
     *   <li>If carried by a player with {@code backpackLink}: Sophisticated Backpacks</li>
     *   <li>If carried by a player: player inventory</li>
     *   <li>Safe fallback: drop in world at crop position (items are never lost)</li>
     * </ol>
     */
    private static void depositDrops(
            ServerLevel level,
            BlockPos cropPos,
            List<ItemStack> drops,
            LanternVerdantComponent verdant,
            LanternFuelComponent fuelData,
            @Nullable ServerPlayer wearer,
            BlockPos origin,
            boolean isPedestal
    ) {
        IItemHandler boundHandler = resolveBoundContainer(level, verdant);

        for (ItemStack raw : drops) {
            if (raw.isEmpty()) {
                continue;
            }
            ItemStack remainder = raw.copy();

            // 1. Bound container
            if (boundHandler != null) {
                remainder = ItemHandlerHelper.insertItemStacked(boundHandler, remainder, false);
            }

            // 2. Pedestal adjacent containers (below first, then 4 horizontal sides)
            if (!remainder.isEmpty() && isPedestal) {
                for (Direction dir : PEDESTAL_DEPOSIT_ORDER) {
                    BlockPos adjPos = origin.relative(dir);
                    if (verdant.hasBoundChest() && adjPos.equals(verdant.boundPos())) {
                        continue;
                    }
                    IItemHandler adj = resolveContainerAt(level, adjPos, dir.getOpposite());
                    if (adj != null) {
                        remainder = ItemHandlerHelper.insertItemStacked(adj, remainder, false);
                        if (remainder.isEmpty()) {
                            break;
                        }
                    }
                }
            }

            // 3. Linked Sophisticated Backpack (when carried by player)
            if (!remainder.isEmpty() && wearer != null && fuelData.backpackLink()) {
                remainder = SophisticatedBackpackCompat.insertItem(wearer, remainder);
            }

            // 4. Player inventory
            if (!remainder.isEmpty() && wearer != null) {
                if (wearer.getInventory().add(remainder)) {
                    remainder = ItemStack.EMPTY;
                }
            }

            // 5. Final world drop fallback
            if (!remainder.isEmpty()) {
                Block.popResource(level, cropPos, remainder);
            }
        }
    }

    @Nullable
    public static IItemHandler resolveBoundContainer(ServerLevel level, LanternVerdantComponent verdant) {
        if (!verdant.hasBoundChest()) {
            return null;
        }
        String currentDim = level.dimension().location().toString();
        if (!currentDim.equals(verdant.boundDim())) {
            return null;
        }
        BlockPos pos = verdant.boundPos();
        if (!level.isLoaded(pos)) {
            return null;
        }
        return resolveContainerAt(level, pos, verdant.boundFace());
    }

    @Nullable
    public static IItemHandler resolveContainerAt(ServerLevel level, BlockPos pos, @Nullable Direction face) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return null;
        }
        if (face != null) {
            IItemHandler sided = be.getCapability(ForgeCapabilities.ITEM_HANDLER, face).orElse(null);
            if (sided != null && sided.getSlots() > 0) {
                return sided;
            }
        }
        IItemHandler unsided = be.getCapability(ForgeCapabilities.ITEM_HANDLER, null).orElse(null);
        if (unsided != null && unsided.getSlots() > 0) {
            return unsided;
        }
        return null;
    }

    @Nullable
    private static IntegerProperty findAgeProperty(BlockState state) {
        for (Property<?> prop : state.getProperties()) {
            if (prop instanceof IntegerProperty intProp && "age".equals(prop.getName())) {
                return intProp;
            }
        }
        return null;
    }

    /**
     * Checks whether a given lantern stack provides active Verdant farmland trample protection
     * (either standalone Verdant Lantern or Verdant-fused Omni Lantern with Verdant enabled).
     * Does not check fuel/power state — caller verifies active or pedestal-running status.
     */
    public static boolean hasVerdantTrampleEnabled(ItemStack lanternStack) {
        if (!(lanternStack.getItem() instanceof DomainLanternItem dl)) {
            return false;
        }
        if (dl.isVerdantLantern()) {
            return DomainLanternItem.getVerdantData(lanternStack).preventTrample();
        }
        if (dl.isOmniLantern()) {
            LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lanternStack);
            return verdant.installed()
                    && verdant.preventTrample()
                    && DomainLanternItem.isOmniEffectEnabled(lanternStack, "verdant");
        }
        return false;
    }

    private static void spawnHarvestEffect(ServerLevel level, BlockPos pos) {
        level.sendParticles(
                ParticleTypes.COMPOSTER,
                pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5,
                4, 0.25, 0.15, 0.25, 0.02
        );
    }
}
