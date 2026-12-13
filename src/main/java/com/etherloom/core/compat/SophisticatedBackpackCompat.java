package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Zero-hard-dependency integration bridge for Sophisticated Backpacks ({@code sophisticatedbackpacks})
 * on NeoForge 1.21.1.
 * <p>
 * Combines Sophisticated Backpacks' own {@code PlayerInventoryProvider#runOnBackpacks} with
 * direct scans of player inventory, offhand, armor, and Curios/Accessories slots, and resolves
 * internal backpack storage via {@code BackpackWrapper.fromStack}, {@code CapabilityBackpackWrapper},
 * and NeoForge {@link Capabilities.ItemHandler#ITEM} (ignoring empty 0-slot I/O facades).
 */
public final class SophisticatedBackpackCompat {

    public static final String MOD_ID = "sophisticatedbackpacks";

    private static volatile boolean initialized = false;
    private static volatile boolean loaded = false;

    // BackpackItem class for addon subclass support
    private static Class<?> backpackItemClass = null;
    // BackpackWrapper.fromStack(ItemStack)
    private static Method wrapperFromStackMethod = null;
    // CapabilityBackpackWrapper.getCapabilityInstance()
    private static Method capabilityGetterMethod = null;
    private static volatile Object cachedBackpackCapability = null;

    // PlayerInventoryProvider.get().runOnBackpacks(Player, SAM)
    private static Method providerGetMethod = null;
    private static Method providerRunOnBackpacksMethod = null;
    private static Class<?> runOnBackpacksCallbackType = null;

    // Dynamic per-class method cache for wrapper/handler reflective fallback
    private static final Map<Class<?>, Optional<Method>> INVENTORY_HANDLER_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> UPGRADE_HANDLER_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> CONTENTS_UUID_METHODS = new ConcurrentHashMap<>();

    private SophisticatedBackpackCompat() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        loaded = ModList.get().isLoaded(MOD_ID);
        if (!loaded) {
            return;
        }

        // 0. Bind BackpackItem base class (also catches third-party backpack subclasses)
        try {
            backpackItemClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem"
            );
        } catch (Throwable ignored) {
        }

        // 1. Bind BackpackWrapper.fromStack(ItemStack)
        try {
            Class<?> wrapperClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"
            );
            wrapperFromStackMethod = wrapperClass.getMethod("fromStack", ItemStack.class);
        } catch (Throwable ignored) {
        }

        // 2. Bind CapabilityBackpackWrapper.getCapabilityInstance()
        try {
            Class<?> capClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper"
            );
            capabilityGetterMethod = capClass.getMethod("getCapabilityInstance");
        } catch (Throwable ignored) {
        }

        // 3. Bind PlayerInventoryProvider.get().runOnBackpacks(Player, ...) across both void & boolean variants
        try {
            Class<?> providerClass = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider"
            );
            providerGetMethod = providerClass.getMethod("get");
            for (Method m : providerClass.getMethods()) {
                if (!"runOnBackpacks".equals(m.getName())) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2
                        && params[0].isAssignableFrom(Player.class)
                        && params[1].isInterface()) {
                    providerRunOnBackpacksMethod = m;
                    runOnBackpacksCallbackType = params[1];
                    break;
                }
            }
        } catch (Throwable ignored) {
        }

        ModConstants.LOGGER.info(
                "[Etherloom] Sophisticated Backpacks detected — bridges: wrapperFromStack={}, capability={}, playerInventoryProvider={}",
                wrapperFromStackMethod != null,
                capabilityGetterMethod != null,
                providerRunOnBackpacksMethod != null
        );
    }

    public static boolean isLoaded() {
        if (!initialized) {
            initialize();
        }
        return loaded;
    }

    public static boolean isSophisticatedBackpack(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (backpackItemClass != null && backpackItemClass.isInstance(stack.getItem())) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return MOD_ID.equals(id.getNamespace()) && id.getPath().contains("backpack");
    }

    /**
     * Counts all items matching {@code predicate} stored inside Sophisticated Backpacks carried by {@code player}.
     */
    public static int countMatching(Player player, Predicate<ItemStack> predicate) {
        if (!isLoaded() || player == null || player.level().isClientSide()) {
            return 0;
        }
        int total = 0;
        Set<UUID> visitedUuids = new HashSet<>();
        for (ResolvedBackpack bp : collectBackpacks(player, visitedUuids)) {
            total += countInHandler(bp.handler(), predicate, visitedUuids, 0);
        }
        return total;
    }

    /**
     * Collects deduplicated, aggregated item entries matching {@code predicate} across all Sophisticated Backpacks
     * carried by {@code player}. Each entry holds a normalized count-1 sample {@link ItemStack} plus exact total count
     * so large Stack-Upgrade quantities serialize safely over NeoForge networking.
     */
    public static List<AggregatedStack> collectAggregatedMatching(Player player, Predicate<ItemStack> predicate) {
        if (!isLoaded() || player == null || player.level().isClientSide()) {
            return List.of();
        }
        List<MutableAggregated> entries = new ArrayList<>();
        Set<UUID> visitedUuids = new HashSet<>();
        for (ResolvedBackpack bp : collectBackpacks(player, visitedUuids)) {
            collectFromHandler(bp.handler(), predicate, entries, visitedUuids, 0);
        }
        if (entries.isEmpty()) {
            return List.of();
        }
        List<AggregatedStack> result = new ArrayList<>(entries.size());
        for (MutableAggregated entry : entries) {
            result.add(new AggregatedStack(entry.sample, entry.count));
        }
        return result;
    }

    /**
     * Extracts 1 matching item from the first Sophisticated Backpack carried by {@code player} that contains one.
     * Uses {@link IItemHandler#extractItem(int, int, boolean)} on the backpack's internal inventory handler
     * so Sophisticated Core marks {@code BackpackStorage} dirty and persists changes properly.
     */
    public static Optional<ItemStack> extractOneMatching(Player player, Predicate<ItemStack> predicate) {
        if (!isLoaded() || player == null || player.level().isClientSide()) {
            return Optional.empty();
        }
        Set<UUID> visitedUuids = new HashSet<>();
        for (ResolvedBackpack bp : collectBackpacks(player, visitedUuids)) {
            Optional<ItemStack> extracted = extractOneFromHandler(bp.handler(), predicate, visitedUuids, 0);
            if (extracted.isPresent()) {
                return extracted;
            }
        }
        return Optional.empty();
    }

    public static boolean consumeOne(Player player, Predicate<ItemStack> predicate) {
        return extractOneMatching(player, predicate).isPresent();
    }

    /**
     * Inserts {@code toInsert} into Sophisticated Backpacks carried by {@code player} using
     * {@link ItemHandlerHelper#insertItemStacked}, returning any leftover items that did not fit.
     */
    public static ItemStack insertItem(Player player, ItemStack toInsert) {
        if (!isLoaded() || player == null || player.level().isClientSide() || toInsert.isEmpty()) {
            return toInsert;
        }
        ItemStack remainder = toInsert.copy();
        Set<UUID> visitedUuids = new HashSet<>();
        for (ResolvedBackpack bp : collectBackpacks(player, visitedUuids)) {
            remainder = ItemHandlerHelper.insertItemStacked(bp.handler(), remainder, false);
            if (remainder.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        return remainder;
    }

    private static int countInHandler(
            IItemHandler handler,
            Predicate<ItemStack> predicate,
            Set<UUID> visitedUuids,
            int depth
    ) {
        int total = 0;
        int slots = handler.getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (predicate.test(stack)) {
                total += stack.getCount();
            } else if (depth < 2 && isSophisticatedBackpack(stack)) {
                ResolvedBackpack nested = resolveBackpack(stack);
                if (nested != null && (nested.uuid() == null || visitedUuids.add(nested.uuid()))) {
                    total += countInHandler(nested.handler(), predicate, visitedUuids, depth + 1);
                }
            }
        }
        return total;
    }

    private static void collectFromHandler(
            IItemHandler handler,
            Predicate<ItemStack> predicate,
            List<MutableAggregated> out,
            Set<UUID> visitedUuids,
            int depth
    ) {
        int slots = handler.getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (predicate.test(stack)) {
                int count = stack.getCount();
                if (count <= 0) {
                    continue;
                }
                MutableAggregated existing = null;
                for (MutableAggregated candidate : out) {
                    if (ItemStack.isSameItemSameComponents(candidate.sample, stack)) {
                        existing = candidate;
                        break;
                    }
                }
                if (existing != null) {
                    existing.count = (int) Math.min(Integer.MAX_VALUE, (long) existing.count + count);
                } else {
                    out.add(new MutableAggregated(stack.copyWithCount(1), count));
                }
            } else if (depth < 2 && isSophisticatedBackpack(stack)) {
                ResolvedBackpack nested = resolveBackpack(stack);
                if (nested != null && (nested.uuid() == null || visitedUuids.add(nested.uuid()))) {
                    collectFromHandler(nested.handler(), predicate, out, visitedUuids, depth + 1);
                }
            }
        }
    }

    private static Optional<ItemStack> extractOneFromHandler(
            IItemHandler handler,
            Predicate<ItemStack> predicate,
            Set<UUID> visitedUuids,
            int depth
    ) {
        int slots = handler.getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (predicate.test(stack)) {
                ItemStack simulated = handler.extractItem(slot, 1, true);
                if (!simulated.isEmpty() && predicate.test(simulated)) {
                    ItemStack extracted = handler.extractItem(slot, 1, false);
                    if (!extracted.isEmpty()) {
                        return Optional.of(extracted);
                    }
                }
            } else if (depth < 2 && isSophisticatedBackpack(stack)) {
                ResolvedBackpack nested = resolveBackpack(stack);
                if (nested != null && (nested.uuid() == null || visitedUuids.add(nested.uuid()))) {
                    Optional<ItemStack> fromNested = extractOneFromHandler(nested.handler(), predicate, visitedUuids, depth + 1);
                    if (fromNested.isPresent()) {
                        return fromNested;
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static List<ResolvedBackpack> collectBackpacks(Player player, Set<UUID> visitedUuids) {
        Set<ItemStack> seenStacks = Collections.newSetFromMap(new IdentityHashMap<>());
        List<ResolvedBackpack> backpacks = new ArrayList<>();

        // 1. Authoritative Sophisticated Backpacks player provider (covers inventory, chestplate, Curios, Accessories, etc.)
        collectViaPlayerInventoryProvider(player, seenStacks, visitedUuids, backpacks);

        // 2. Direct fallback scans across player inventory, offhand, armor, and Etherloom's Curios/Accessories bridges
        for (ItemStack stack : player.getInventory().items) {
            tryAddBackpack(stack, seenStacks, visitedUuids, backpacks);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            tryAddBackpack(stack, seenStacks, visitedUuids, backpacks);
        }
        for (ItemStack stack : player.getInventory().armor) {
            tryAddBackpack(stack, seenStacks, visitedUuids, backpacks);
        }
        for (ItemStack stack : AccessoryCompat.findAllEquipped(player, SophisticatedBackpackCompat::isSophisticatedBackpack)) {
            tryAddBackpack(stack, seenStacks, visitedUuids, backpacks);
        }
        return backpacks;
    }

    private static void collectViaPlayerInventoryProvider(
            Player player,
            Set<ItemStack> seenStacks,
            Set<UUID> visitedUuids,
            List<ResolvedBackpack> out
    ) {
        if (providerGetMethod == null || providerRunOnBackpacksMethod == null || runOnBackpacksCallbackType == null) {
            return;
        }
        try {
            Object provider = providerGetMethod.invoke(null);
            if (provider == null) {
                return;
            }
            Object callback = Proxy.newProxyInstance(
                    runOnBackpacksCallbackType.getClassLoader(),
                    new Class<?>[]{runOnBackpacksCallbackType},
                    (proxy, method, args) -> {
                        if (args != null) {
                            for (Object arg : args) {
                                if (arg instanceof ItemStack stack) {
                                    tryAddBackpack(stack, seenStacks, visitedUuids, out);
                                    break;
                                }
                            }
                        }
                        Class<?> ret = method.getReturnType();
                        if (ret == boolean.class || ret == Boolean.class) {
                            return Boolean.FALSE; // Keep iterating across all backpacks
                        }
                        return null;
                    }
            );
            providerRunOnBackpacksMethod.invoke(provider, player, callback);
        } catch (Throwable throwable) {
            ModConstants.LOGGER.debug("[Etherloom] PlayerInventoryProvider#runOnBackpacks failed: {}", throwable.getMessage());
        }
    }

    private static void tryAddBackpack(
            ItemStack stack,
            Set<ItemStack> seenStacks,
            Set<UUID> visitedUuids,
            List<ResolvedBackpack> out
    ) {
        if (!isSophisticatedBackpack(stack) || !seenStacks.add(stack)) {
            return;
        }
        ResolvedBackpack resolved = resolveBackpack(stack);
        if (resolved == null) {
            return;
        }
        if (resolved.uuid() != null && !visitedUuids.add(resolved.uuid())) {
            return;
        }
        out.add(resolved);
    }

    private static ResolvedBackpack resolveBackpack(ItemStack backpackStack) {
        // Priority 1: BackpackWrapper.fromStack(stack) -> direct internal InventoryHandler
        if (wrapperFromStackMethod != null) {
            try {
                Object wrapper = wrapperFromStackMethod.invoke(null, backpackStack);
                ResolvedBackpack fromWrapper = extractFromWrapper(wrapper);
                if (fromWrapper != null) {
                    return fromWrapper;
                }
            } catch (Throwable throwable) {
                ModConstants.LOGGER.debug("[Etherloom] BackpackWrapper.fromStack failed: {}", throwable.getMessage());
            }
        }

        // Priority 2: CapabilityBackpackWrapper.getCapabilityInstance() -> IBackpackWrapper
        Object capInstance = resolveBackpackCapabilityInstance();
        if (capInstance instanceof ItemCapability<?, ?> rawCap) {
            try {
                @SuppressWarnings("unchecked")
                ItemCapability<Object, Void> typedCap = (ItemCapability<Object, Void>) rawCap;
                Object wrapper = backpackStack.getCapability(typedCap);
                if (wrapper instanceof Optional<?> opt) {
                    wrapper = opt.orElse(null);
                }
                ResolvedBackpack fromCap = extractFromWrapper(wrapper);
                if (fromCap != null) {
                    return fromCap;
                }
            } catch (Throwable throwable) {
                ModConstants.LOGGER.debug("[Etherloom] CapabilityBackpackWrapper lookup failed: {}", throwable.getMessage());
            }
        }

        // Priority 3: Standard NeoForge Capabilities.ItemHandler.ITEM (only if non-empty slot count!)
        try {
            IItemHandler cap = backpackStack.getCapability(Capabilities.ItemHandler.ITEM);
            if (cap != null && cap.getSlots() > 0) {
                return new ResolvedBackpack(cap, null);
            }
        } catch (Throwable ignored) {
        }

        return null;
    }

    private static Object resolveBackpackCapabilityInstance() {
        Object cached = cachedBackpackCapability;
        if (cached != null) {
            return cached;
        }
        if (capabilityGetterMethod == null) {
            return null;
        }
        try {
            Object instance = capabilityGetterMethod.invoke(null);
            if (instance != null) {
                cachedBackpackCapability = instance;
            }
            return instance;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ResolvedBackpack extractFromWrapper(Object wrapper) {
        if (wrapper == null) {
            return null;
        }
        UUID uuid = extractContentsUuid(wrapper);
        IItemHandler primary = invokeHandlerGetter(wrapper, INVENTORY_HANDLER_METHODS, "getInventoryHandler");
        if (primary != null && primary.getSlots() > 0) {
            return new ResolvedBackpack(primary, uuid);
        }
        IItemHandler upgrade = invokeHandlerGetter(wrapper, UPGRADE_HANDLER_METHODS, "getInventoryForUpgradeProcessing");
        if (upgrade != null && upgrade.getSlots() > 0) {
            return new ResolvedBackpack(upgrade, uuid);
        }
        return null;
    }

    private static IItemHandler invokeHandlerGetter(
            Object wrapper,
            Map<Class<?>, Optional<Method>> cache,
            String methodName
    ) {
        Optional<Method> methodOpt = cache.computeIfAbsent(wrapper.getClass(), cls -> findPublicNoArgMethod(cls, methodName));
        if (methodOpt.isEmpty()) {
            return null;
        }
        try {
            Object handlerObj = methodOpt.get().invoke(wrapper);
            if (handlerObj instanceof IItemHandler itemHandler) {
                return itemHandler;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static UUID extractContentsUuid(Object wrapper) {
        Optional<Method> methodOpt = CONTENTS_UUID_METHODS.computeIfAbsent(wrapper.getClass(), cls -> findPublicNoArgMethod(cls, "getContentsUuid"));
        if (methodOpt.isEmpty()) {
            return null;
        }
        try {
            Object res = methodOpt.get().invoke(wrapper);
            if (res instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID id) {
                return id;
            }
            if (res instanceof UUID id) {
                return id;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Optional<Method> findPublicNoArgMethod(Class<?> cls, String methodName) {
        // Walk public interfaces first so Java module/visibility rules never block reflective invocation
        for (Class<?> cur = cls; cur != null; cur = cur.getSuperclass()) {
            for (Class<?> iface : cur.getInterfaces()) {
                try {
                    return Optional.of(iface.getMethod(methodName));
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        try {
            Method m = cls.getMethod(methodName);
            m.setAccessible(true);
            return Optional.of(m);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    public record AggregatedStack(ItemStack sample, int count) {
    }

    private record ResolvedBackpack(IItemHandler handler, UUID uuid) {
    }

    private static final class MutableAggregated {
        final ItemStack sample;
        int count;

        MutableAggregated(ItemStack sample, int count) {
            this.sample = sample;
            this.count = count;
        }
    }
}
