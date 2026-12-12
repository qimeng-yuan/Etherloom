package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * S2C payload opening or live-updating the standalone modern {@code LanternScreen}
 * with the full list of currently equipped lanterns (Curios, Accessories, Offhand, Mainhand).
 */
public record LanternGuiSyncPayload(
        boolean openIfClosed,
        int selectedIndex,
        List<ItemStack> equippedLanterns,
        String feedbackKey
) implements CustomPacketPayload {

    public static final Type<LanternGuiSyncPayload> TYPE = new Type<>(ModConstants.id("lantern_gui_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LanternGuiSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, LanternGuiSyncPayload::openIfClosed,
            ByteBufCodecs.VAR_INT, LanternGuiSyncPayload::selectedIndex,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), LanternGuiSyncPayload::equippedLanterns,
            ByteBufCodecs.STRING_UTF8, LanternGuiSyncPayload::feedbackKey,
            LanternGuiSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LanternGuiSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleGuiSync(payload));
    }
}
