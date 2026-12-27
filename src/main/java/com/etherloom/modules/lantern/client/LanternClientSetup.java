package com.etherloom.modules.lantern.client;

import com.etherloom.core.ModConstants;
import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.general.GeneralItems;
import com.etherloom.modules.general.SoulstoneCharmItem;
import com.etherloom.modules.lantern.block.LanternBlocks;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.network.OpenLanternGuiPayload;
import com.etherloom.modules.lantern.network.SkyChargePrefsSyncPayload;
import com.etherloom.modules.lantern.network.ToggleLanternPayload;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.ShuttleBackpackStockCache;
import com.etherloom.modules.weaving.WeaveGogglesItem;
import com.etherloom.modules.weaving.WeavingItems;
import com.etherloom.modules.weaving.client.LawWeaveHudOverlay;
import com.etherloom.modules.weaving.client.WeaveVisionFilterScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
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

    public static final KeyMapping TOGGLE_WEAVE_VISION_KEY = new KeyMapping(
            "key.etherloom.toggle_weave_vision",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.etherloom"
    );

    private static boolean skyPrefsSynced = false;
    private static boolean lastSentSkyOverflow = false;
    private static String lastSentSkyPriority = EtherloomConfig.PRIORITY_COMPRESSED_FIRST;

    private LanternClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(
                    GeneralItems.SOULSTONE_CHARM.get(),
                    ModConstants.id("charged"),
                    (stack, level, entity, seed) -> SoulstoneCharmItem.isCharged(stack) ? 1.0f : 0.0f
            );
            ItemProperties.register(
                    WeavingItems.EMERALD_FISHING_ROD.get(),
                    ResourceLocation.withDefaultNamespace("cast"),
                    (stack, level, entity, seed) -> {
                        if (entity == null) {
                            return 0.0F;
                        }
                        boolean main = entity.getMainHandItem() == stack;
                        boolean off = entity.getOffhandItem() == stack;
                        if (entity.getMainHandItem().getItem() instanceof FishingRodItem) {
                            off = false;
                        }
                        return (main || off) && entity instanceof Player player && player.fishing != null ? 1.0F : 0.0F;
                    }
            );
        });
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_LANTERN_GUI_KEY);
        event.register(TOGGLE_LANTERN_KEY);
        event.register(TOGGLE_WEAVE_VISION_KEY);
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
        if (minecraft.player == null) {
            return;
        }
        // Sync this player's personal Sky charging preferences on join and whenever changed in config
        if (!skyPrefsSynced || (minecraft.player.tickCount % 20) == 0) {
            boolean curOverflow = EtherloomConfig.isSkyOverflowCompressedFallback();
            String curPriority = EtherloomConfig.getSkyLastQuarterPriority();
            if (!skyPrefsSynced || curOverflow != lastSentSkyOverflow || !curPriority.equals(lastSentSkyPriority)) {
                skyPrefsSynced = true;
                lastSentSkyOverflow = curOverflow;
                lastSentSkyPriority = curPriority;
                PacketDistributor.sendToServer(new SkyChargePrefsSyncPayload(curOverflow, curPriority));
            }
        }
        if (minecraft.screen != null) {
            return;
        }
        while (OPEN_LANTERN_GUI_KEY.consumeClick()) {
            PacketDistributor.sendToServer(new OpenLanternGuiPayload());
        }
        while (TOGGLE_LANTERN_KEY.consumeClick()) {
            PacketDistributor.sendToServer(new ToggleLanternPayload());
        }
        while (TOGGLE_WEAVE_VISION_KEY.consumeClick()) {
            if (!WeaveGogglesItem.isWornBy(minecraft.player)) {
                minecraft.player.displayClientMessage(
                        Component.translatable("message.etherloom.weaving.need_goggles").withStyle(ChatFormatting.GOLD),
                        true
                );
            } else if (Screen.hasShiftDown() || minecraft.player.isShiftKeyDown()) {
                minecraft.getSoundManager().play(
                        SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), 1.12f, 0.45f)
                );
                minecraft.setScreen(new WeaveVisionFilterScreen(null));
            } else {
                boolean next = !EtherloomConfig.isWeaveVisionEnabled();
                EtherloomConfig.setWeaveVisionEnabled(next);
                minecraft.getSoundManager().play(
                        SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), next ? 1.15f : 0.88f, 0.48f)
                );
                minecraft.player.displayClientMessage(
                        Component.translatable(next
                                ? "message.etherloom.weaving.vision_on"
                                : "message.etherloom.weaving.vision_off")
                                .withStyle(next ? ChatFormatting.AQUA : ChatFormatting.GRAY),
                        true
                );
            }
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        skyPrefsSynced = false;
        EtherloomConfig.clearRemoteServerSync();
        SkyFlightHudOverlay.dispose();
        LawWeaveHudOverlay.dispose();
        LawWeaveManager.clearClientCache();
        ShuttleBackpackStockCache.clear();
        SmoothTextRenderer.clearCache();
        LanternPedestalBlockEntity.clearClientTracking();
    }
}
