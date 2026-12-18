package com.etherloom.modules.weaving;

import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
import com.etherloom.modules.weaving.network.LawShuttleBackpackSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central fast-lookup hub and lifecycle manager for world-space woven Block Laws.
 * <p>
 * Maintains lock-free O(1) mirrors of non-empty chunks on both server and client backed by
 * persistent {@link ChunkLawWeaveData} chunk attachments, with instant light-engine refresh,
 * explosion/griefing protection, survival thread refund on block break, and zero overhead for
 * untouched chunks.
 */
public final class LawWeaveManager {

    private static final Map<ResourceKey<Level>, Map<Long, Integer>> SERVER_CACHE = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> CLIENT_CACHE = new ConcurrentHashMap<>();
    private static volatile ResourceKey<Level> clientDimension = null;

    private LawWeaveManager() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        gameEventBus.addListener(ChunkEvent.Load.class, LawWeaveManager::onChunkLoad);
        gameEventBus.addListener(ChunkEvent.Unload.class, LawWeaveManager::onChunkUnload);
        gameEventBus.addListener(ChunkWatchEvent.Sent.class, LawWeaveManager::onChunkWatchSent);
        gameEventBus.addListener(EventPriority.HIGH, ExplosionEvent.Detonate.class, LawWeaveManager::onExplosionDetonate);
        gameEventBus.addListener(EventPriority.NORMAL, BlockEvent.BreakEvent.class, LawWeaveManager::onBlockBreak);
        gameEventBus.addListener(EventPriority.NORMAL, EntityMobGriefingEvent.class, LawWeaveManager::onEndermanGrief);
        gameEventBus.addListener(PlayerTickEvent.Post.class, LawWeaveManager::onPlayerTick);
        gameEventBus.addListener(ServerStoppingEvent.class, event -> SERVER_CACHE.clear());
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!SophisticatedBackpackCompat.isLoaded()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || (player.tickCount % 20) != 0) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean linkedHeld = (main.getItem() instanceof LawShuttleItem && LawShuttleItem.getConfig(main).backpackLinked())
                || (off.getItem() instanceof LawShuttleItem && LawShuttleItem.getConfig(off).backpackLinked());
        if (linkedHeld) {
            LawShuttleBackpackSyncPayload.sendTo(player);
        }
    }

    // ==================== FAST QUERIES (CALLED BY MIXINS) ====================

    public static int getMask(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        if (getter == null || pos == null) {
            return 0;
        }
        if (CreateWeavingCompat.isLoaded()) {
            int contraptionMask = CreateWeavingCompat.tryGetContraptionWorldMask(getter, pos);
            if (contraptionMask >= 0) {
                return contraptionMask;
            }
        }
        long packed = pos.asLong();
        if (getter instanceof Level level) {
            if (level.isClientSide()) {
                return CLIENT_CACHE.getOrDefault(packed, 0);
            }
            Map<Long, Integer> dimMap = SERVER_CACHE.get(level.dimension());
            return dimMap == null ? 0 : dimMap.getOrDefault(packed, 0);
        }
        if (getter instanceof LevelChunk chunk) {
            Level lvl = chunk.getLevel();
            if (lvl != null) {
                if (lvl.isClientSide()) {
                    return CLIENT_CACHE.getOrDefault(packed, 0);
                }
                Map<Long, Integer> dimMap = SERVER_CACHE.get(lvl.dimension());
                return dimMap == null ? 0 : dimMap.getOrDefault(packed, 0);
            }
            if (chunk.hasData(WeavingComponents.CHUNK_LAW_WEAVE)) {
                return chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE).getMask(packed);
            }
            return 0;
        }
        // Never leak client cache into worldgen, empty getters, or server mob pathfinding
        if (getter instanceof net.minecraft.world.level.EmptyBlockGetter
                || getter instanceof net.minecraft.server.level.WorldGenRegion
                || getter instanceof net.minecraft.world.level.PathNavigationRegion) {
            return 0;
        }
        // Fallback for client RenderChunkRegion / Sodium LevelSlice lighting passes
        if (!CLIENT_CACHE.isEmpty()) {
            return CLIENT_CACHE.getOrDefault(packed, 0);
        }
        return 0;
    }

    public static boolean hasTrait(@Nullable BlockGetter getter, @Nullable BlockPos pos, LawTrait trait) {
        int mask = getMask(getter, pos);
        return (mask & trait.bitMask()) != 0;
    }

    public static List<LawTrait> getTraits(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        return LawTrait.fromMask(getMask(getter, pos));
    }

    public static Map<Long, Integer> getClientCacheSnapshot() {
        return Collections.unmodifiableMap(CLIENT_CACHE);
    }

    public static void clearClientCache() {
        CLIENT_CACHE.clear();
        clientDimension = null;
    }

    // ==================== SERVER MUTATIONS ====================

    /**
     * Adds one {@link LawTrait} onto the block at {@code pos}, enforcing max traits per block,
     * persisting into the chunk attachment, updating lighting, and syncing to tracking clients.
     */
    public static WeaveResult addTrait(ServerLevel level, BlockPos pos, LawTrait trait) {
        if (!level.isLoaded(pos) || level.getBlockState(pos).isAir()) {
            return WeaveResult.INVALID_BLOCK;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        long packed = pos.asLong();
        int curMask = data.getMask(packed);
        if ((curMask & trait.bitMask()) != 0) {
            return WeaveResult.ALREADY_PRESENT;
        }
        if (Integer.bitCount(curMask) >= LawTrait.MAX_TRAITS_PER_BLOCK) {
            return WeaveResult.MAX_TRAITS_REACHED;
        }

        int newMask = curMask | trait.bitMask();
        applyServerMask(level, chunk, pos, curMask, newMask);
        return WeaveResult.SUCCESS;
    }

    /**
     * Removes ALL woven traits from {@code pos}, returning the list of removed traits for refund.
     */
    public static List<LawTrait> clearAllTraits(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return List.of();
        }
        LevelChunk chunk = level.getChunkAt(pos);
        if (!chunk.hasData(WeavingComponents.CHUNK_LAW_WEAVE)) {
            return List.of();
        }
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        long packed = pos.asLong();
        int oldMask = data.getMask(packed);
        if (oldMask == 0) {
            return List.of();
        }
        applyServerMask(level, chunk, pos, oldMask, 0);
        return LawTrait.fromMask(oldMask);
    }

    /**
     * Lock-free O(1) server cache query for hot block-change hooks.
     */
    public static int getServerMaskFast(ServerLevel level, BlockPos pos) {
        Map<Long, Integer> dimMap = SERVER_CACHE.get(level.dimension());
        return dimMap == null ? 0 : dimMap.getOrDefault(pos.asLong(), 0);
    }

    /**
     * Atomically detaches and clears the woven trait bitmask from {@code pos} (e.g., when a block
     * is picked up by a piston, falling block, or Create contraption). Returns the detached mask.
     */
    public static int detachMask(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return 0;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        if (!chunk.hasData(WeavingComponents.CHUNK_LAW_WEAVE)) {
            return 0;
        }
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        long packed = pos.asLong();
        int oldMask = data.getMask(packed);
        if (oldMask == 0) {
            return 0;
        }
        applyServerMask(level, chunk, pos, oldMask, 0);
        return oldMask;
    }

    /**
     * Attaches a carried woven trait bitmask onto the block now occupying {@code pos}.
     *
     * @return {@code true} if the mask was attached to a valid non-air block, {@code false} otherwise.
     */
    public static boolean attachMask(ServerLevel level, BlockPos pos, int mask) {
        if (mask == 0 || !level.isLoaded(pos) || level.getBlockState(pos).isAir()) {
            return false;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        int oldMask = data.getMask(pos.asLong());
        applyServerMask(level, chunk, pos, oldMask, mask);
        return true;
    }

    /**
     * Drops all Law Threads corresponding to {@code mask} into the world at {@code pos}.
     */
    public static void popTraitThreads(ServerLevel level, BlockPos pos, int mask) {
        if (mask == 0) {
            return;
        }
        for (LawTrait trait : LawTrait.fromMask(mask)) {
            Block.popResource(level, pos, new ItemStack(trait.threadItem()));
        }
    }

    /**
     * Called whenever a block state changes in a {@link LevelChunk} on the server.
     * Preserves traits when only block properties change on the same block type, and cleans up
     * (refunding threads when broken into air/fluid) if an external source breaks or replaces the block.
     */
    public static void onBlockStateReplaced(
            ServerLevel level,
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            boolean isMoving
    ) {
        int mask = getServerMaskFast(level, pos);
        if (mask == 0) {
            return;
        }
        if (oldState.is(newState.getBlock())) {
            return;
        }
        int removed = detachMask(level, pos);
        if (removed != 0 && !isMoving && (newState.isAir() || !newState.getFluidState().isEmpty())) {
            popTraitThreads(level, pos, removed);
        }
    }

    private static void applyServerMask(ServerLevel level, LevelChunk chunk, BlockPos pos, int oldMask, int newMask) {
        long packed = pos.asLong();
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        data.setMask(packed, newMask);
        chunk.setUnsaved(true);

        Map<Long, Integer> dimMap = SERVER_CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        if (newMask == 0) {
            dimMap.remove(packed);
        } else {
            dimMap.put(packed, newMask);
        }

        boolean lightChanged = ((oldMask ^ newMask) & LawTrait.GLOWING.bitMask()) != 0;
        if (lightChanged) {
            level.getChunkSource().getLightEngine().checkBlock(pos);
        }

        PacketDistributor.sendToPlayersTrackingChunk(
                level,
                chunk.getPos(),
                new LawWeaveBlockSyncPayload(pos, newMask)
        );
    }

    // ==================== CLIENT SYNC HANDLERS ====================

    public static void applyClientSingleUpdate(Level clientLevel, BlockPos pos, int newMask) {
        if (clientDimension != null && !clientDimension.equals(clientLevel.dimension())) {
            CLIENT_CACHE.clear();
        }
        clientDimension = clientLevel.dimension();

        long packed = pos.asLong();
        int oldMask = CLIENT_CACHE.getOrDefault(packed, 0);
        if (newMask == 0) {
            CLIENT_CACHE.remove(packed);
        } else {
            CLIENT_CACHE.put(packed, newMask);
        }

        boolean lightChanged = ((oldMask ^ newMask) & LawTrait.GLOWING.bitMask()) != 0;
        if (lightChanged) {
            clientLevel.getChunkSource().getLightEngine().checkBlock(pos);
        }
    }

    public static void applyClientChunkSync(Level clientLevel, int chunkX, int chunkZ, List<ChunkLawWeaveData.Entry> entries) {
        if (clientDimension != null && !clientDimension.equals(clientLevel.dimension())) {
            CLIENT_CACHE.clear();
        }
        clientDimension = clientLevel.dimension();

        // Remove stale entries inside this chunk first
        purgeChunkFromMap(CLIENT_CACHE, chunkX, chunkZ);

        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (ChunkLawWeaveData.Entry e : entries) {
            if (e.traitMask() != 0) {
                CLIENT_CACHE.put(e.packedPos(), e.traitMask());
                if ((e.traitMask() & LawTrait.GLOWING.bitMask()) != 0) {
                    mutable.set(e.packedPos());
                    clientLevel.getChunkSource().getLightEngine().checkBlock(mutable.immutable());
                }
            }
        }
    }

    // ==================== LIFECYCLE & WORLD EVENTS ====================

    private static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        if (!chunk.hasData(WeavingComponents.CHUNK_LAW_WEAVE)) {
            return;
        }
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        if (data.isEmpty()) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.computeIfAbsent(serverLevel.dimension(), k -> new ConcurrentHashMap<>());
        List<BlockPos> glowingToRefresh = new ArrayList<>();
        List<Long> stale = new ArrayList<>();

        for (ChunkLawWeaveData.Entry e : data.toEntries()) {
            BlockPos pos = BlockPos.of(e.packedPos());
            if (chunk.getBlockState(pos).isAir()) {
                stale.add(e.packedPos());
            } else {
                dimMap.put(e.packedPos(), e.traitMask());
                if ((e.traitMask() & LawTrait.GLOWING.bitMask()) != 0) {
                    glowingToRefresh.add(pos);
                }
            }
        }
        if (!stale.isEmpty()) {
            for (long p : stale) {
                data.remove(p);
            }
            chunk.setUnsaved(true);
        }
        for (BlockPos glowPos : glowingToRefresh) {
            serverLevel.getChunkSource().getLightEngine().checkBlock(glowPos);
        }
    }

    private static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
            if (dimMap != null && !dimMap.isEmpty()) {
                purgeChunkFromMap(dimMap, cp.x, cp.z);
            }
        } else if (event.getLevel().isClientSide()) {
            if (!CLIENT_CACHE.isEmpty()) {
                purgeChunkFromMap(CLIENT_CACHE, cp.x, cp.z);
            }
        }
    }

    private static void onChunkWatchSent(ChunkWatchEvent.Sent event) {
        LevelChunk chunk = event.getChunk();
        if (!chunk.hasData(WeavingComponents.CHUNK_LAW_WEAVE)) {
            return;
        }
        ChunkLawWeaveData data = chunk.getData(WeavingComponents.CHUNK_LAW_WEAVE);
        if (data.isEmpty()) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        PacketDistributor.sendToPlayer(
                event.getPlayer(),
                new LawWeaveChunkSyncPayload(cp.x, cp.z, data.toEntries())
        );
    }

    private static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
        if (dimMap == null || dimMap.isEmpty()) {
            return;
        }
        List<BlockPos> affected = event.getAffectedBlocks();
        Iterator<BlockPos> it = affected.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            int mask = dimMap.getOrDefault(pos.asLong(), 0);
            if ((mask & LawTrait.BLASTPROOF.bitMask()) != 0) {
                it.remove();
            } else if (mask != 0) {
                // Non-blastproof woven block will be destroyed: clear & drop its threads cleanly
                List<LawTrait> removed = clearAllTraits(serverLevel, pos);
                for (LawTrait t : removed) {
                    Block.popResource(serverLevel, pos, new ItemStack(t.threadItem()));
                }
            }
        }
    }

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos pos = event.getPos();
        List<LawTrait> removed = clearAllTraits(serverLevel, pos);
        if (removed.isEmpty()) {
            return;
        }
        boolean creative = event.getPlayer() != null && event.getPlayer().isCreative();
        if (!creative) {
            for (LawTrait trait : removed) {
                Block.popResource(serverLevel, pos, new ItemStack(trait.threadItem()));
            }
        }
    }

    private static void onEndermanGrief(EntityMobGriefingEvent event) {
        if (!(event.getEntity() instanceof EnderMan enderman)) {
            return;
        }
        if (!(enderman.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
        if (dimMap == null || dimMap.isEmpty()) {
            return;
        }
        BlockPos center = enderman.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int mask = dimMap.getOrDefault(BlockPos.asLong(center.getX() + dx, center.getY() + dy, center.getZ() + dz), 0);
                    if ((mask & LawTrait.BLASTPROOF.bitMask()) != 0) {
                        event.setCanGrief(false);
                        return;
                    }
                }
            }
        }
    }

    private static void purgeChunkFromMap(Map<Long, Integer> map, int chunkX, int chunkZ) {
        map.keySet().removeIf(packed -> {
            int bx = BlockPos.getX(packed);
            int bz = BlockPos.getZ(packed);
            return (bx >> 4) == chunkX && (bz >> 4) == chunkZ;
        });
    }

    public enum WeaveResult {
        SUCCESS,
        ALREADY_PRESENT,
        MAX_TRAITS_REACHED,
        INVALID_BLOCK
    }
}
