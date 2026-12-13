package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.modules.general.GeneralItems;
import com.etherloom.modules.general.SoulstoneCharmItem;
import com.etherloom.modules.lantern.block.LanternBlocks;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.network.OpenLanternGuiPayload;
import com.etherloom.modules.lantern.network.ToggleLanternPayload;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.client.LawWeaveHudOverlay;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only keybind registration and tick polling for opening the standalone Lantern Screen.
 */
@EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT)
public final class LanternClientSetup {

    public static final KeyMapping OPEN_LANTERN_GUI_KEY = new KeyMapping(
            "key.etherloom.open_lantern_gui",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.etherloom"
    );

    public static final KeyMapping TOGGLE_LANTERN_KEY = new KeyMapping(
            "key.etherloom.toggle_lantern",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.etherloom"
    );

    private LanternClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(
                GeneralItems.SOULSTONE_CHARM.get(),
                ModConstants.id("charged"),
                (stack, level, entity, seed) -> SoulstoneCharmItem.isCharged(stack) ? 1.0f : 0.0f
        ));
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_LANTERN_GUI_KEY);
        event.register(TOGGLE_LANTERN_KEY);
    }

    @SubscribeEvent
    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "sky_flight_hud"),
                SkyFlightHudOverlay::render
        );
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "law_weave_hud"),
                LawWeaveHudOverlay::render
        );
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(LanternBlocks.LANTERN_PEDESTAL_BE.get(), LanternPedestalRenderer::new);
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
        while (TOGGLE_LANTERN_KEY.consumeClick()) {
            PacketDistributor.sendToServer(new ToggleLanternPayload());
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SkyFlightHudOverlay.dispose();
        LawWeaveHudOverlay.dispose();
        LawWeaveManager.clearClientCache();
        SmoothTextRenderer.clearCache();
        LanternPedestalBlockEntity.clearClientTracking();
    }
}
