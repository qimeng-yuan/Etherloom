package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public record LanternGuiSyncPayload(
        boolean openIfClosed,
        int selectedIndex,
        List<ItemStack> equippedLanterns,
        String feedbackKey,
        BackpackSyncData backpackSync,
        Optional<BlockPos> pedestalPos
) {

    public static void encode(LanternGuiSyncPayload msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.openIfClosed());
        buf.writeVarInt(msg.selectedIndex());
        buf.writeVarInt(msg.equippedLanterns().size());
        for (ItemStack s : msg.equippedLanterns()) {
            buf.writeItem(s == null ? ItemStack.EMPTY : s);
        }
        buf.writeUtf(msg.feedbackKey() == null ? "" : msg.feedbackKey(), 256);
        BackpackSyncData.encode(msg.backpackSync(), buf);
        buf.writeOptional(msg.pedestalPos(), FriendlyByteBuf::writeBlockPos);
    }

    public static LanternGuiSyncPayload decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        int sel = buf.readVarInt();
        int cnt = Math.min(Math.max(buf.readVarInt(), 0), 64);
        List<ItemStack> stacks = new ArrayList<>(cnt);
        for (int i = 0; i < cnt; i++) {
            stacks.add(buf.readItem());
        }
        String feedback = buf.readUtf(256);
        BackpackSyncData bp = BackpackSyncData.decode(buf);
        Optional<BlockPos> ped = buf.readOptional(FriendlyByteBuf::readBlockPos);
        return new LanternGuiSyncPayload(open, sel, stacks, feedback, bp, ped);
    }

    public static void handle(LanternGuiSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handleGuiSync(payload)));
        ctx.setPacketHandled(true);
    }

    public record BackpackFuelEntry(ItemStack sample, int totalCount) {
        public static void encode(BackpackFuelEntry e, FriendlyByteBuf buf) {
            buf.writeItem(e.sample() == null ? ItemStack.EMPTY : e.sample());
            buf.writeVarInt(e.totalCount());
        }

        public static BackpackFuelEntry decode(FriendlyByteBuf buf) {
            return new BackpackFuelEntry(buf.readItem(), buf.readVarInt());
        }
    }

    public record BackpackSyncData(
            List<BackpackFuelEntry> fuels,
            int feathers,
            int compressedFeathers
    ) {
        public static final BackpackSyncData EMPTY = new BackpackSyncData(List.of(), 0, 0);

        public static void encode(BackpackSyncData d, FriendlyByteBuf buf) {
            buf.writeVarInt(d.fuels().size());
            for (BackpackFuelEntry e : d.fuels()) {
                BackpackFuelEntry.encode(e, buf);
            }
            buf.writeVarInt(d.feathers());
            buf.writeVarInt(d.compressedFeathers());
        }

        public static BackpackSyncData decode(FriendlyByteBuf buf) {
            int cnt = Math.min(Math.max(buf.readVarInt(), 0), 256);
            List<BackpackFuelEntry> fuels = new ArrayList<>(cnt);
            for (int i = 0; i < cnt; i++) {
                fuels.add(BackpackFuelEntry.decode(buf));
            }
            return new BackpackSyncData(fuels, buf.readVarInt(), buf.readVarInt());
        }
    }
}
