package com.etherloom.modules.lantern.block;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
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
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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

    private ItemStack lantern = ItemStack.EMPTY;
    private ItemStack core = ItemStack.EMPTY;
    private final Map<UUID, Long> enemyPotionTimers = new HashMap<>();

    public LanternPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(LanternBlocks.LANTERN_PEDESTAL_BE.get(), pos, state);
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

    public boolean hasMatchingPermanentCore() {
        return !lantern.isEmpty()
                && core.getItem() instanceof PedestalPowerCoreItem powerCore
                && powerCore.matchesLantern(lantern);
    }

    public ItemStack swapLantern(ItemStack incoming) {
        ItemStack old = this.lantern;
        this.lantern = incoming.copyWithCount(1);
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

    public ItemStack extractLantern() {
        ItemStack old = this.lantern;
        this.lantern = ItemStack.EMPTY;
        this.enemyPotionTimers.clear();
        syncBlockStateAndClient();
        return old;
    }

    public ItemStack swapCore(ItemStack incoming) {
        ItemStack old = this.core;
        this.core = incoming.copyWithCount(1);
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

    public boolean toggleMountedLantern() {
        if (!(lantern.getItem() instanceof DomainLanternItem)) {
            return false;
        }
        LanternFuelComponent data = DomainLanternItem.getFuelData(lantern);
        boolean next = !data.enabled();
        if (next && !data.hasFuel() && !hasMatchingPermanentCore()) {
            return false;
        }
        DomainLanternItem.setFuelData(lantern, hasMatchingPermanentCore() ? data.withEnabledForce(next) : data.withEnabled(next));
        syncBlockStateAndClient();
        return next;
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
            be.updateBlockStateFlags(false, be.hasCore());
            return;
        }

        // Redstone pause support
        if (serverLevel.hasNeighborSignal(pos)) {
            be.updateBlockStateFlags(false, be.hasCore());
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
            be.updateBlockStateFlags(false, be.hasCore());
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

        be.updateBlockStateFlags(true, be.hasCore());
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
                // Area-compatible active amalgam effects (Amethyst & Sky are player-only and gracefully skipped)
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
                                // Amethyst / Sky are personal-only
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

    private void updateBlockStateFlags(boolean lit, boolean hasCore) {
        if (level == null) {
            return;
        }
        BlockState state = getBlockState();
        if (state.getBlock() instanceof LanternPedestalBlock
                && (state.getValue(LanternPedestalBlock.LIT) != lit || state.getValue(LanternPedestalBlock.HAS_CORE) != hasCore)) {
            level.setBlock(worldPosition, state.setValue(LanternPedestalBlock.LIT, lit).setValue(LanternPedestalBlock.HAS_CORE, hasCore), Block.UPDATE_ALL);
        }
    }

    private void syncBlockStateAndClient() {
        setChanged();
        if (level == null || level.isClientSide()) {
            return;
        }
        boolean lit = false;
        if (!lantern.isEmpty() && lantern.getItem() instanceof DomainLanternItem && !level.hasNeighborSignal(worldPosition)) {
            LanternFuelComponent data = DomainLanternItem.getFuelData(lantern);
            lit = hasMatchingPermanentCore() ? data.enabled() : data.isActive();
        }
        updateBlockStateFlags(lit, hasCore());
        BlockState currentState = getBlockState();
        level.sendBlockUpdated(worldPosition, currentState, currentState, Block.UPDATE_ALL);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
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
        lantern = tag.contains("Lantern") ? ItemStack.parseOptional(registries, tag.getCompound("Lantern")) : ItemStack.EMPTY;
        core = tag.contains("Core") ? ItemStack.parseOptional(registries, tag.getCompound("Core")) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
