package com.etherloom.core.compat;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.general.SoulstoneCharmItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Zero-hard-dependency Curios 5 runtime bridge on Forge 1.20.1 allowing {@link SoulstoneCharmItem}
 * to be equipped in any Curios slot where a vanilla {@link Items#TOTEM_OF_UNDYING} is valid.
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
            Method isStackValid = curiosApiClass.getMethod("isStackValid", slotContextClass, ItemStack.class);

            gameEventBus.addListener(EventPriority.NORMAL, false, eventClass, event -> {
                if (Boolean.TRUE.equals(CHECKING_TOTEM.get())) {
                    return;
                }
                try {
                    if (event.getResult() == Event.Result.ALLOW) {
                        return;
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
                            event.setResult(Event.Result.ALLOW);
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
