package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload opening or updating the standalone 60 FPS {@code LanternPedestalScreen}.
 */
public record PedestalGuiSyncPayload(
        boolean openIfClosed,
        BlockPos pedestalPos,
        ItemStack mountedLantern,
        ItemStack socketedCore,
        boolean redstonePaused,
        String feedbackKey
) implements CustomPacketPayload {

    public static final Type<PedestalGuiSyncPayload> TYPE = new Type<>(ModConstants.id("pedestal_gui_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PedestalGuiSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PedestalGuiSyncPayload::openIfClosed,
            BlockPos.STREAM_CODEC, PedestalGuiSyncPayload::pedestalPos,
            ItemStack.OPTIONAL_STREAM_CODEC, PedestalGuiSyncPayload::mountedLantern,
            ItemStack.OPTIONAL_STREAM_CODEC, PedestalGuiSyncPayload::socketedCore,
            ByteBufCodecs.BOOL, PedestalGuiSyncPayload::redstonePaused,
            ByteBufCodecs.STRING_UTF8, PedestalGuiSyncPayload::feedbackKey,
            PedestalGuiSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(PedestalGuiSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handlePedestalGuiSync(payload));
    }
}
