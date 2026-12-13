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

import java.util.List;
import java.util.Optional;

/**
 * S2C payload opening or live-updating the standalone modern {@code LanternScreen}
 * with either the player's equipped lanterns or a pedestal-mounted lantern, plus server-resolved
 * Sophisticated Backpack fuel data.
 */
public record LanternGuiSyncPayload(
        boolean openIfClosed,
        int selectedIndex,
        List<ItemStack> equippedLanterns,
        String feedbackKey,
        BackpackSyncData backpackSync,
        Optional<BlockPos> pedestalPos
) implements CustomPacketPayload {

    public static final Type<LanternGuiSyncPayload> TYPE = new Type<>(ModConstants.id("lantern_gui_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LanternGuiSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, LanternGuiSyncPayload::openIfClosed,
            ByteBufCodecs.VAR_INT, LanternGuiSyncPayload::selectedIndex,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), LanternGuiSyncPayload::equippedLanterns,
            ByteBufCodecs.STRING_UTF8, LanternGuiSyncPayload::feedbackKey,
            BackpackSyncData.STREAM_CODEC, LanternGuiSyncPayload::backpackSync,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), LanternGuiSyncPayload::pedestalPos,
            LanternGuiSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LanternGuiSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleGuiSync(payload));
    }

    /**
     * Normalized count-1 fuel sample paired with its exact server-side total count across Sophisticated Backpacks
     * (handles Stack Upgrade counts above 99 without exceeding {@link ItemStack#STREAM_CODEC} limits).
     */
    public record BackpackFuelEntry(ItemStack sample, int totalCount) {
        public static final StreamCodec<RegistryFriendlyByteBuf, BackpackFuelEntry> STREAM_CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC, BackpackFuelEntry::sample,
                ByteBufCodecs.VAR_INT, BackpackFuelEntry::totalCount,
                BackpackFuelEntry::new
        );
    }

    /**
     * Server-authoritative Sophisticated Backpacks fuel snapshot for the currently selected lantern.
     */
    public record BackpackSyncData(
            List<BackpackFuelEntry> fuels,
            int feathers,
            int compressedFeathers
    ) {
        public static final BackpackSyncData EMPTY = new BackpackSyncData(List.of(), 0, 0);

        public static final StreamCodec<RegistryFriendlyByteBuf, BackpackSyncData> STREAM_CODEC = StreamCodec.composite(
                BackpackFuelEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), BackpackSyncData::fuels,
                ByteBufCodecs.VAR_INT, BackpackSyncData::feathers,
                ByteBufCodecs.VAR_INT, BackpackSyncData::compressedFeathers,
                BackpackSyncData::new
        );
    }
}
