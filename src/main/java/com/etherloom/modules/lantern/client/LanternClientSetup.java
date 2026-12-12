package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.menu.LanternMenus;
import com.etherloom.modules.lantern.network.OpenLanternGuiPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only screen &amp; keybind registrations for the Lantern &amp; Light Domain module.
 */
@EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT)
public final class LanternClientSetup {

    public static final KeyMapping OPEN_LANTERN_GUI_KEY = new KeyMapping(
            "key.etherloom.open_lantern_gui",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.etherloom"
    );

    private LanternClientSetup() {
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(LanternMenus.LANTERN_MENU.get(), LanternScreen::new);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_LANTERN_GUI_KEY);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) {
            return;
        }
        while (OPEN_LANTERN_GUI_KEY.consumeClick()) {
            PacketDistributor.sendToServer(new OpenLanternGuiPayload());
        }
    }
}
