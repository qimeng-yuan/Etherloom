package com.etherloom.modules.lantern.menu;

import com.etherloom.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers MenuTypes for the Lantern &amp; Light Domain module.
 */
public final class LanternMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, ModConstants.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<LanternMenu>> LANTERN_MENU =
            MENUS.register("lantern_menu", () -> IMenuTypeExtension.create(LanternMenu::new));

    private LanternMenus() {
    }

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
