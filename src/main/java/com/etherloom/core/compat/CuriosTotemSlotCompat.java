package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.general.SoulstoneCharmItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.TriState;

import java.lang.reflect.Method;

/**
 * Zero-hard-dependency Curios runtime bridge that automatically allows {@link SoulstoneCharmItem}
 * to be equipped in ANY Curios slot where a vanilla {@link Items#TOTEM_OF_UNDYING} is valid
 * (covering Charm of Undying, Totem Slot, Undying Curio, and any custom totem-slot mod regardless
 * of slot identifier or custom validator).
 */
public final class CuriosTotemSlotCompat {

    private static final ThreadLocal<Boolean> CHECKING_TOTEM = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private CuriosTotemSlotCompat() {
    }

    @SuppressWarnings("unchecked")
    public static void registerGameEvents(IEventBus gameEventBus) {
        if (!ModList.get().isLoaded("curios")) {
            return;
        }
        try {
            Class<? extends Event> eventClass = (Class<? extends Event>) Class.forName(
                    "top.theillusivec4.curios.api.event.CurioCanEquipEvent"
            );
            Class<?> curiosApiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Class<?> slotContextClass = Class.forName("top.theillusivec4.curios.api.SlotContext");

            Method getStack = eventClass.getMethod("getStack");
            Method getSlotContext = eventClass.getMethod("getSlotContext");
            Method getEquipResult = eventClass.getMethod("getEquipResult");
            Method setEquipResult = eventClass.getMethod("setEquipResult", TriState.class);
            Method isStackValid = curiosApiClass.getMethod("isStackValid", slotContextClass, ItemStack.class);

            gameEventBus.addListener(EventPriority.NORMAL, false, eventClass, event -> {
                if (Boolean.TRUE.equals(CHECKING_TOTEM.get())) {
                    return;
                }
                try {
                    Object rawResult = getEquipResult.invoke(event);
                    if (rawResult == TriState.TRUE) {
                        return; // Already allowed in this slot (e.g. charm / totem tag)
                    }
                    Object rawStack = getStack.invoke(event);
                    if (!(rawStack instanceof ItemStack stack) || !(stack.getItem() instanceof SoulstoneCharmItem)) {
                        return;
                    }
                    Object slotContext = getSlotContext.invoke(event);
                    if (slotContext == null) {
                        return;
                    }

                    CHECKING_TOTEM.set(Boolean.TRUE);
                    try {
                        Object totemValid = isStackValid.invoke(null, slotContext, new ItemStack(Items.TOTEM_OF_UNDYING));
                        if (Boolean.TRUE.equals(totemValid)) {
                            setEquipResult.invoke(event, TriState.TRUE);
                        }
                    } finally {
                        CHECKING_TOTEM.set(Boolean.FALSE);
                    }
                } catch (Throwable throwable) {
                    ModConstants.LOGGER.debug("[Etherloom] Curios totem-slot check error: {}", throwable.getMessage());
                }
            });

            ModConstants.LOGGER.info("[Etherloom] Registered dynamic Curios Totem-Slot compatibility for Soulstone Charm.");
        } catch (Throwable throwable) {
            ModConstants.LOGGER.warn("[Etherloom] Could not bind CurioCanEquipEvent for Totem-Slot compat: {}", throwable.getMessage());
        }
    }
}
