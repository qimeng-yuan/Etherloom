package com.etherloom.modules.lantern.block;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.BlazeDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.NightVisionDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.PotionDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.SoulDomainFuel;
import com.etherloom.modules.lantern.fuel.impl.VerdantDomainFuel;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.item.PedestalPowerCoreItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BlockEntity backing {@link LanternPedestalBlock}.
 * Projects area-compatible Domain Lantern effects around the pedestal, supporting either
 * the lantern's internal fuel tank (plus automatic container refuel) or permanent zero-drain
 * operation via a matching pedestal-exclusive {@link PedestalPowerCoreItem}.
 */
public class LanternPedestalBlockEntity extends BlockEntity {

    private static final int TICK_INTERVAL = 5;
    private static final int AUTO_REFUEL_THRESHOLD = 100;

    /**
     * Domain Lantern fuel IDs eligible for stationary pedestal mounting.
     * Deliberately excludes personal-only {@code amethyst} (player ray/X-Ray) and {@code sky} (personal flight).
     */
    public static final Set<String> PEDESTAL_SUPPORTED_FUELS = Set.of(
            "soul", "blaze", "night_vision", "potion", "verdant", "omni"
    );

    private static final Direction[] REFUEL_SCAN_ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private static final Map<ResourceKey<Level>, Set<BlockPos>> SERVER_PEDESTALS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Set<BlockPos>> CLIENT_RANGE_PREVIEW_PEDESTALS = new ConcurrentHashMap<>();

    private ItemStack lantern = ItemStack.EMPTY;
    private ItemStack core = ItemStack.EMPTY;
    private boolean showRange = false;
    private final Map<UUID, Long> enemyPotionTimers = new HashMap<>();

    public LanternPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(LanternBlocks.LANTERN_PEDESTAL_BE.get(), pos, state);
    }

    public static Set<BlockPos> getClientRangePreviewPedestals(ResourceKey<Level> dimension) {
        return CLIENT_RANGE_PREVIEW_PEDESTALS.getOrDefault(dimension, Set.of());
    }

    public static void clearClientTracking() {
        CLIENT_RANGE_PREVIEW_PEDESTALS.clear();
    }

    public static void clearServerTracking() {
        SERVER_PEDESTALS.clear();
    }

    /**
     * Checks whether any loaded, actively running pedestal with a Verdant (or Verdant-fused Omni)
     * lantern covers the given farmland position with trample protection.
     */
    public static boolean isFarmlandProtectedByPedestal(ServerLevel level, BlockPos farmlandPos) {
        Set<BlockPos> positions = SERVER_PEDESTALS.get(level.dimension());
        if (positions == null || positions.isEmpty()) {
            return false;
        }
        int fx = farmlandPos.getX();
        int fy = farmlandPos.getY();
        int fz = farmlandPos.getZ();
        for (BlockPos pedPos : positions) {
            if (!level.isLoaded(pedPos)) {
                continue;
            }
            if (!(level.getBlockEntity(pedPos) instanceof LanternPedestalBlockEntity be)) {
                continue;
            }
            if (!be.isCurrentlyRunning() || !VerdantDomainFuel.hasVerdantTrampleEnabled(be.lantern)) {
                continue;
            }
            int radius = DomainLanternItem.getVerdantData(be.lantern).radius();
            // Crops span origin.y - 1 .. origin.y + 3, so underlying farmland sits at origin.y - 2 .. origin.y + 3
            if (Math.abs(fx - pedPos.getX()) <= radius
                    && Math.abs(fz - pedPos.getZ()) <= radius
                    && fy >= pedPos.getY() - 2
                    && fy <= pedPos.getY() + 3) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds the exact, color-coded effect boundary list for a pedestal-mounted lantern.
     * Shared by both the 3D {@code PedestalRangeOverlayRenderer} and the GUI legend.
     */
    public static List<EffectRangeSpec> collectEffectRanges(BlockPos origin, ItemStack lanternStack) {
        if (lanternStack.isEmpty() || !(lanternStack.getItem() instanceof DomainLanternItem dl)) {
            return List.of();
        }
        List<EffectRangeSpec> list = new ArrayList<>();
        String boundId = dl.getBoundFuelId();
        boolean isOmni = dl.isOmniLantern();
        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(lanternStack);
        LanternUpgradeComponent upgrades = isOmni
                ? DomainLanternItem.getUpgradeData(lanternStack)
                : ("potion".equals(boundId) ? DomainLanternItem.getUpgradeData(lanternStack) : LanternUpgradeComponent.DEFAULT);

        boolean hasSoul = "soul".equals(boundId)
                || (isOmni && fuelData.activeEffects().contains("soul") && upgrades.isEffectEnabled("soul"));
        boolean hasBlaze = "blaze".equals(boundId)
                || (isOmni && fuelData.activeEffects().contains("blaze") && upgrades.isEffectEnabled("blaze"));
        boolean hasNightVision = "night_vision".equals(boundId)
                || (isOmni && fuelData.activeEffects().contains("night_vision") && upgrades.isEffectEnabled("night_vision"));
        boolean hasPotion = "potion".equals(boundId) || (isOmni && upgrades.potionInstalled());
        LanternVerdantComponent verdant = DomainLanternItem.getVerdantData(lanternStack);
        boolean hasVerdant = "verdant".equals(boundId)
                || (isOmni && verdant.installed() && upgrades.isEffectEnabled("verdant"));

        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();

        if (hasSoul) {
            double baseR = isOmni ? upgrades.soulRadius() : SoulDomainFuel.BASE_DOMAIN_RADIUS;
            double r = baseR * SoulDomainFuel.PEDESTAL_RADIUS_MULTIPLIER;
            list.add(new EffectRangeSpec(
                    "soul",
                    "lantern_fuel.etherloom.soul.short",
                    0x38D9D9,
                    false,
                    r,
                    new AABB(origin).inflate(r),
                    0.0
            ));
        }

        if (hasBlaze) {
            int r = isOmni ? upgrades.blazeRadius() : 4;
            int yReach = Math.min(6, Math.max(3, r / 2 + 1));
            AABB clearBox = new AABB(ox - r, oy - 1, oz - r, ox + r + 1, oy + yReach + 1, oz + r + 1);
            list.add(new EffectRangeSpec(
                    "blaze",
                    "lantern_fuel.etherloom.blaze.short",
                    0xFF7B29,
                    false,
                    r,
                    clearBox,
                    0.0
            ));
            if (r < 8) {
                list.add(new EffectRangeSpec(
                        "blaze_warm",
                        "gui.etherloom.pedestal.range.blaze_warm",
                        0xF59E0B,
                        false,
                        8.0,
                        new AABB(origin).inflate(8.0),
                        0.0
                ));
            }
        }

        if (hasNightVision) {
            list.add(new EffectRangeSpec(
                    "night_vision",
                    "lantern_fuel.etherloom.night_vision.short",
                    0xE11D48,
                    false,
                    24.0,
                    new AABB(origin).inflate(24.0),
                    0.0
            ));
        }

        if (hasPotion) {
            LanternPotionComponent potions = DomainLanternItem.getPotionData(lanternStack);
            if (potions.playerModuleEnabled()) {
                double pr = PotionDomainFuel.PEDESTAL_PLAYER_BUFF_RADIUS;
                list.add(new EffectRangeSpec(
                        "potion_player",
                        "gui.etherloom.potion.short_player",
                        0xD946EF,
                        false,
                        pr,
                        new AABB(origin).inflate(pr),
                        0.0
                ));
            }
            if (upgrades.isPotionEnemyUnlocked() && potions.enemyModuleEnabled()) {
                int er = LanternUpgradeComponent.potionEnemyRadius(upgrades.potionEnemyLevel());
                if (er > 0) {
                    list.add(new EffectRangeSpec(
                            "potion_enemy",
                            "gui.etherloom.potion.short_enemy",
                            0xF43F5E,
                            true,
                            er,
                            new AABB(origin).inflate(er),
                            er
                    ));
                }
            }
        }

        if (hasVerdant && verdant.hasAnyFeatureEnabled()) {
            int r = verdant.radius();
            AABB farmBox = new AABB(ox - r, oy - 1, oz - r, ox + r + 1, oy + 4, oz + r + 1);
            list.add(new EffectRangeSpec(
                    "verdant",
                    "lantern_fuel.etherloom.verdant.short",
                    0x22C55E,
                    false,
                    r,
                    farmBox,
                    0.0
            ));
        }

        return list;
    }

    public boolean isShowRange() {
        return showRange;
    }

    public boolean toggleShowRange() {
        this.showRange = !this.showRange;
        syncBlockStateAndClient();
        return this.showRange;
    }

    private void syncClientTracking() {
        if (level != null && level.isClientSide()) {
            ResourceKey<Level> dim = level.dimension();
            if (showRange && !isRemoved()) {
                CLIENT_RANGE_PREVIEW_PEDESTALS
                        .computeIfAbsent(dim, k -> ConcurrentHashMap.newKeySet())
                        .add(worldPosition.immutable());
            } else {
                Set<BlockPos> set = CLIENT_RANGE_PREVIEW_PEDESTALS.get(dim);
                if (set != null) {
                    set.remove(worldPosition);
                }
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide()) {
                syncClientTracking();
            } else {
                SERVER_PEDESTALS
                        .computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet())
                        .add(worldPosition.immutable());
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null) {
            if (level.isClientSide()) {
                Set<BlockPos> set = CLIENT_RANGE_PREVIEW_PEDESTALS.get(level.dimension());
                if (set != null) {
                    set.remove(worldPosition);
                }
            } else {
                Set<BlockPos> set = SERVER_PEDESTALS.get(level.dimension());
                if (set != null) {
                    set.remove(worldPosition);
                }
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null) {
            if (level.isClientSide()) {
                Set<BlockPos> set = CLIENT_RANGE_PREVIEW_PEDESTALS.get(level.dimension());
                if (set != null) {
                    set.remove(worldPosition);
                }
            } else {
                Set<BlockPos> set = SERVER_PEDESTALS.get(level.dimension());
                if (set != null) {
                    set.remove(worldPosition);
                }
            }
        }
    }

    public static boolean canMountLantern(ItemStack stack) {
        if (!(stack.getItem() instanceof DomainLanternItem dl)) {
            return false;
        }
        return PEDESTAL_SUPPORTED_FUELS.contains(dl.getBoundFuelId());
    }

    public ItemStack getLantern() {
        return lantern;
    }

    public ItemStack getCore() {
        return core;
    }

    public boolean hasLantern() {
        return !lantern.isEmpty();
    }

    public boolean hasCore() {
        return !core.isEmpty();
    }

    public boolean isRedstonePaused() {
        return level != null && level.hasNeighborSignal(worldPosition);
    }

    public boolean hasMatchingPermanentCore() {
        return !lantern.isEmpty()
                && core.getItem() instanceof PedestalPowerCoreItem powerCore
                && powerCore.matchesLantern(lantern);
    }

    public boolean isCurrentlyRunning() {
        if (lantern.isEmpty() || !(lantern.getItem() instanceof DomainLanternItem) || isRedstonePaused()) {
            return false;
        }
        LanternFuelComponent data = DomainLanternItem.getFuelData(lantern);
        return hasMatchingPermanentCore() ? data.enabled() : data.isActive();
    }

    public ItemStack swapLantern(ItemStack incoming) {
        ItemStack old = this.lantern;
        this.lantern = incoming.isEmpty() ? ItemStack.EMPTY : incoming.copyWithCount(1);
        this.enemyPotionTimers.clear();
        // Auto-enable mounted lantern if it has fuel or a matching permanent core
        if (this.lantern.getItem() instanceof DomainLanternItem) {
            LanternFuelComponent data = DomainLanternItem.getFuelData(this.lantern);
            if (!data.enabled() && (data.hasFuel() || hasMatchingPermanentCore())) {
                DomainLanternItem.setFuelData(this.lantern, data.withEnabledForce(true));
            }
        }
        syncBlockStateAndClient();
        return old;
    }

    /**
     * Replaces the mounted lantern stack from {@code LanternGuiController} (e.g., when switching a
     * normal lantern's fuel type) while enforcing pedestal compatibility and syncing the 3D model.
     */
    public boolean setLanternFromGui(ItemStack updated) {
        if (updated.isEmpty() || !canMountLantern(updated)) {
            return false;
        }
        this.lantern = updated.copyWithCount(1);
        syncBlockStateAndClient();
        return true;
    }

    public ItemStack extractLantern() {
        ItemStack old = this.lantern;
        this.lantern = ItemStack.EMPTY;
        this.enemyPotionTimers.clear();
        syncBlockStateAndClient();
        return old;
    }

    public ItemStack swapCore(ItemStack incoming) {
        ItemStack old = this.core;
        this.core = incoming.isEmpty() ? ItemStack.EMPTY : incoming.copyWithCount(1);
        if (hasMatchingPermanentCore() && this.lantern.getItem() instanceof DomainLanternItem) {
            LanternFuelComponent data = DomainLanternItem.getFuelData(this.lantern);
            if (!data.enabled()) {
                DomainLanternItem.setFuelData(this.lantern, data.withEnabledForce(true));
            }
        }
        syncBlockStateAndClient();
        return old;
    }

    public ItemStack extractCore() {
        ItemStack old = this.core;
        this.core = ItemStack.EMPTY;
        syncBlockStateAndClient();
        return old;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LanternPedestalBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        long serverTick = serverLevel.getGameTime();
        if (serverTick % TICK_INTERVAL != 0) {
            return;
        }

        if (be.lantern.isEmpty() || !(be.lantern.getItem() instanceof DomainLanternItem lanternItem)) {
            be.updateBlockStateFlags(false, be.hasCore(), LanternPedestalBlock.MountedLanternType.NONE);
            return;
        }

        LanternPedestalBlock.MountedLanternType mountedType = LanternPedestalBlock.MountedLanternType.fromStack(be.lantern);

        // Redstone pause support
        if (serverLevel.hasNeighborSignal(pos)) {
            be.updateBlockStateFlags(false, be.hasCore(), mountedType);
            return;
        }

        LanternFuelComponent fuelData = DomainLanternItem.getFuelData(be.lantern);
        boolean permanent = be.hasMatchingPermanentCore();

        // If empty without permanent core but autoRefuel is installed, attempt pulling fuel from adjacent containers
        if (!permanent && !fuelData.hasFuel() && fuelData.autoRefuel()) {
            Optional<LanternFuelType> ftOpt = lanternItem.getBoundFuelType();
            if (ftOpt.isPresent()) {
                LanternFuelComponent refueled = tryAutoRefuelFromContainers(serverLevel, pos, fuelData, fuelData, ftOpt.get());
                if (refueled != null) {
                    fuelData = refueled.withEnabled(true);
                    DomainLanternItem.setFuelData(be.lantern, fuelData);
                    be.setChanged();
                }
            }
        }

        boolean shouldRun = permanent ? fuelData.enabled() : fuelData.isActive();
        if (!shouldRun) {
            be.updateBlockStateFlags(false, be.hasCore(), mountedType);
            return;
        }

        boolean contributed = be.executePedestalDomains(serverLevel, pos, lanternItem, fuelData, serverTick, permanent);

        // Emit serene golden-prismatic shimmer when powered permanently by a matching Pedestal Core
        if (permanent && serverTick % 20 == 0 && fuelData.ambientParticles()) {
            serverLevel.sendParticles(
                    ParticleTypes.END_ROD,
                    pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5,
                    1, 0.22, 0.12, 0.22, 0.008
            );
        }

        // Consume fuel ONLY when NOT permanently powered by a matching Pedestal Core
        if (!permanent && contributed) {
            LanternFuelComponent nextData = fuelData.consumeTicks(TICK_INTERVAL);
            Optional<LanternFuelType> ftOpt = lanternItem.getBoundFuelType();
            if (fuelData.autoRefuel() && ftOpt.isPresent() && nextData.fuelTicks() <= AUTO_REFUEL_THRESHOLD) {
                LanternFuelComponent refueled = tryAutoRefuelFromContainers(serverLevel, pos, fuelData, nextData, ftOpt.get());
                if (refueled != null) {
                    nextData = refueled;
                }
            }
            DomainLanternItem.setFuelData(be.lantern, nextData);
            be.setChanged();
            if (!nextData.hasFuel()) {
                serverLevel.playSound(null, pos, EtherloomSounds.LANTERN_EXTINGUISH.get(), SoundSource.BLOCKS, 0.6f, 0.92f);
                be.syncBlockStateAndClient();
                return;
            }
        }

        be.updateBlockStateFlags(true, be.hasCore(), mountedType);
    }

    private boolean executePedestalDomains(
            ServerLevel level,
            BlockPos pos,
            DomainLanternItem lanternItem,
            LanternFuelComponent fuelData,
            long serverTick,
            boolean permanent
    ) {
        String boundId = lanternItem.getBoundFuelId();
        return switch (boundId) {
            case "soul" -> {
                SoulDomainFuel.tickAreaWard(level, pos, lantern, serverTick);
                yield true;
            }
            case "blaze" -> {
                BlazeDomainFuel.tickAreaWarmth(level, pos, lantern, serverTick);
                yield true;
            }
            case "night_vision" -> {
                NightVisionDomainFuel.tickAreaNightVision(level, pos, lantern, serverTick);
                yield true;
            }
            case "potion" -> PotionDomainFuel.tickPotionDomainAt(level, pos, lantern, serverTick, enemyPotionTimers);
            case "verdant" -> VerdantDomainFuel.tickVerdantDomain(level, pos, null, lantern, serverTick, null, true);
            case "omni" -> {
                boolean any = false;
                LanternUpgradeComponent upgrades = DomainLanternItem.getUpgradeData(lantern);
                if (fuelData.hasFuel() || permanent) {
                    List<String> effects = fuelData.activeEffects();
                    for (String effId : effects) {
                        if (!upgrades.isEffectEnabled(effId)) {
                            continue;
                        }
                        switch (effId) {
                            case "soul" -> {
                                SoulDomainFuel.tickAreaWard(level, pos, lantern, serverTick);
                                any = true;
                            }
                            case "blaze" -> {
                                BlazeDomainFuel.tickAreaWarmth(level, pos, lantern, serverTick);
                                any = true;
                            }
                            case "night_vision" -> {
                                NightVisionDomainFuel.tickAreaNightVision(level, pos, lantern, serverTick);
                                any = true;
                            }
                            default -> {
                                // Amethyst & Sky are personal-only
                            }
                        }
                    }
                    if (upgrades.potionInstalled()) {
                        if (PotionDomainFuel.tickPotionDomainAt(level, pos, lantern, serverTick, enemyPotionTimers)) {
                            any = true;
                        }
                    }
                    if (DomainLanternItem.getVerdantData(lantern).installed() && upgrades.isEffectEnabled("verdant")) {
                        if (VerdantDomainFuel.tickVerdantDomain(level, pos, null, lantern, serverTick, null, true)) {
                            any = true;
                        }
                    }
                }
                yield any;
            }
            default -> false;
        };
    }

    @Nullable
    private static LanternFuelComponent tryAutoRefuelFromContainers(
            ServerLevel level,
            BlockPos origin,
            LanternFuelComponent previousData,
            LanternFuelComponent afterConsume,
            LanternFuelType fuelType
    ) {
        for (Direction dir : REFUEL_SCAN_ORDER) {
            IItemHandler handler = VerdantDomainFuel.resolveContainerAt(level, origin.relative(dir), dir.getOpposite());
            if (handler == null) {
                continue;
            }
            int slots = handler.getSlots();
            for (int slot = 0; slot < slots; slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty() || !fuelType.matchesIngredient(stack)) {
                    continue;
                }
                if (fuelType.isOmniOnly()) {
                    EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(stack);
                    if (!amalgam.isValid()) {
                        continue;
                    }
                    if (afterConsume.hasFuel() && !amalgam.effects().equals(previousData.activeEffects())) {
                        continue;
                    }
                    if (handler.extractItem(slot, 1, true).isEmpty()) {
                        continue;
                    }
                    ItemStack extracted = handler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
                        int updated = Math.min(fuelType.maxFuelTicks(), baseTicks + amalgam.burnTicks());
                        level.playSound(null, origin, EtherloomSounds.LANTERN_REFUEL.get(), SoundSource.BLOCKS, 0.45f, 1.08f);
                        return new LanternFuelComponent(
                                fuelType.id(), updated, fuelType.maxFuelTicks(),
                                previousData.enabled(), true, amalgam.effects(),
                                previousData.ambientParticles(), previousData.backpackLink(), previousData.skyTicks()
                        );
                    }
                } else {
                    if (handler.extractItem(slot, 1, true).isEmpty()) {
                        continue;
                    }
                    ItemStack extracted = handler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        int baseTicks = afterConsume.hasFuel() ? afterConsume.fuelTicks() : 0;
                        int updated = Math.min(fuelType.maxFuelTicks(), baseTicks + fuelType.ticksPerIngredient());
                        level.playSound(null, origin, EtherloomSounds.LANTERN_REFUEL.get(), SoundSource.BLOCKS, 0.45f, 1.08f);
                        return new LanternFuelComponent(
                                fuelType.id(), updated, fuelType.maxFuelTicks(),
                                previousData.enabled(), true, List.of(),
                                previousData.ambientParticles(), previousData.backpackLink(), previousData.skyTicks()
                        );
                    }
                }
            }
        }
        return null;
    }

    private void updateBlockStateFlags(
            boolean lit,
            boolean hasCore,
            LanternPedestalBlock.MountedLanternType mountedType
    ) {
        if (level == null) {
            return;
        }
        BlockState state = getBlockState();
        if (state.getBlock() instanceof LanternPedestalBlock
                && (state.getValue(LanternPedestalBlock.LIT) != lit
                        || state.getValue(LanternPedestalBlock.HAS_CORE) != hasCore
                        || state.getValue(LanternPedestalBlock.LANTERN) != mountedType)) {
            BlockState next = state
                    .setValue(LanternPedestalBlock.LIT, lit)
                    .setValue(LanternPedestalBlock.HAS_CORE, hasCore)
                    .setValue(LanternPedestalBlock.LANTERN, mountedType);
            level.setBlock(worldPosition, next, Block.UPDATE_ALL);
        }
    }

    public void syncBlockStateAndClient() {
        setChanged();
        if (level == null || level.isClientSide()) {
            return;
        }
        BlockState oldState = getBlockState();
        LanternPedestalBlock.MountedLanternType mountedType = LanternPedestalBlock.MountedLanternType.fromStack(lantern);
        boolean lit = isCurrentlyRunning();
        updateBlockStateFlags(lit, hasCore(), mountedType);
        BlockState currentState = getBlockState();
        level.sendBlockUpdated(worldPosition, oldState, currentState, Block.UPDATE_ALL);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // Always write explicit presence flags so update packets are NEVER empty when both slots are cleared!
        tag.putBoolean("HasLantern", !lantern.isEmpty());
        tag.putBoolean("HasCore", !core.isEmpty());
        tag.putBoolean("ShowRange", showRange);
        if (!lantern.isEmpty()) {
            tag.put("Lantern", lantern.save(registries));
        }
        if (!core.isEmpty()) {
            tag.put("Core", core.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean hasL = tag.contains("HasLantern") ? tag.getBoolean("HasLantern") : tag.contains("Lantern");
        boolean hasC = tag.contains("HasCore") ? tag.getBoolean("HasCore") : tag.contains("Core");
        lantern = (hasL && tag.contains("Lantern"))
                ? ItemStack.parseOptional(registries, tag.getCompound("Lantern"))
                : ItemStack.EMPTY;
        core = (hasC && tag.contains("Core"))
                ? ItemStack.parseOptional(registries, tag.getCompound("Core"))
                : ItemStack.EMPTY;
        showRange = tag.getBoolean("ShowRange");
        syncClientTracking();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        loadAdditional(tag, lookupProvider);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookupProvider) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            loadAdditional(tag, lookupProvider);
        } else {
            this.lantern = ItemStack.EMPTY;
            this.core = ItemStack.EMPTY;
            this.showRange = false;
            syncClientTracking();
        }
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public record EffectRangeSpec(
            String id,
            String labelKey,
            int colorRgb,
            boolean spherical,
            double radiusDisplay,
            AABB box,
            double sphereRadius
    ) {
    }
}
