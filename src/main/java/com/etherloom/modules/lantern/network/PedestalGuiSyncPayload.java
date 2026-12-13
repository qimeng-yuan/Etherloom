package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
        boolean showRange,
        String feedbackKey
) implements CustomPacketPayload {

    public static final Type<PedestalGuiSyncPayload> TYPE = new Type<>(ModConstants.id("pedestal_gui_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PedestalGuiSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PedestalGuiSyncPayload decode(RegistryFriendlyByteBuf buf) {
            boolean open = buf.readBoolean();
            BlockPos pos = buf.readBlockPos();
            ItemStack lantern = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            ItemStack core = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            boolean redstone = buf.readBoolean();
            boolean showRange = buf.readBoolean();
            String feedback = buf.readUtf(256);
            return new PedestalGuiSyncPayload(open, pos, lantern, core, redstone, showRange, feedback);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, PedestalGuiSyncPayload val) {
            buf.writeBoolean(val.openIfClosed());
            buf.writeBlockPos(val.pedestalPos());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, val.mountedLantern());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, val.socketedCore());
            buf.writeBoolean(val.redstonePaused());
            buf.writeBoolean(val.showRange());
            buf.writeUtf(val.feedbackKey(), 256);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(PedestalGuiSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handlePedestalGuiSync(payload));
    }
}
