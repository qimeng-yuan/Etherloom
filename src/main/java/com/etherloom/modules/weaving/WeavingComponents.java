package com.etherloom.modules.weaving;

import com.etherloom.core.ModConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.function.Supplier;

/**
 * Registers NeoForge chunk {@link AttachmentType}s and item {@link DataComponentType}s
 * for the Law Weaving module.
 */
public final class WeavingComponents {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ModConstants.MOD_ID);

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ModConstants.MOD_ID);

    public static final Supplier<AttachmentType<ChunkLawWeaveData>> CHUNK_LAW_WEAVE =
            ATTACHMENTS.register("chunk_law_weave", () -> AttachmentType.builder(ChunkLawWeaveData::new)
                    .serialize(ChunkLawWeaveData.CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShuttleConfig>> SHUTTLE_CONFIG =
            DATA_COMPONENTS.registerComponentType("law_shuttle_config", builder -> builder
                    .persistent(ShuttleConfig.CODEC)
                    .networkSynchronized(ShuttleConfig.STREAM_CODEC)
            );

    private WeavingComponents() {
    }

    public static void register(IEventBus modEventBus) {
        ATTACHMENTS.register(modEventBus);
        DATA_COMPONENTS.register(modEventBus);
    }

    /**
     * Mode, quick-select wheel, backpack-link &amp; tuning settings persisted directly on each {@link LawShuttleItem}.
     */
    public record ShuttleConfig(
            int mode,
            String selectedTraitId,
            boolean areaBrush3x3,
            boolean showOverlay,
            boolean backpackLinked,
            int quickSelectMask
    ) {
        public static final int MODE_WEAVE = 0;
        public static final int MODE_EXTRACT = 1;
        public static final int MODE_STRIP = 2;

        public static final ShuttleConfig DEFAULT = new ShuttleConfig(
                MODE_WEAVE,
                LawTrait.BOUNCY.id(),
                false,
                true,
                false,
                LawTrait.allTraitsBitMask()
        );

        public static final Codec<ShuttleConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("mode", MODE_WEAVE).forGetter(ShuttleConfig::mode),
                Codec.STRING.optionalFieldOf("selected_trait", LawTrait.BOUNCY.id()).forGetter(ShuttleConfig::selectedTraitId),
                Codec.BOOL.optionalFieldOf("area_brush", false).forGetter(ShuttleConfig::areaBrush3x3),
                Codec.BOOL.optionalFieldOf("show_overlay", true).forGetter(ShuttleConfig::showOverlay),
                Codec.BOOL.optionalFieldOf("backpack_linked", false).forGetter(ShuttleConfig::backpackLinked),
                Codec.INT.optionalFieldOf("quick_select_mask", LawTrait.allTraitsBitMask()).forGetter(ShuttleConfig::quickSelectMask)
        ).apply(instance, ShuttleConfig::new));

        public static final StreamCodec<ByteBuf, ShuttleConfig> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public ShuttleConfig decode(ByteBuf buf) {
                FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
                int m = fbuf.readVarInt();
                String trait = fbuf.readUtf(32);
                boolean brush = fbuf.readBoolean();
                boolean overlay = fbuf.readBoolean();
                boolean backpack = fbuf.readBoolean();
                int qsMask = fbuf.readVarInt();
                return new ShuttleConfig(m, trait, brush, overlay, backpack, qsMask);
            }

            @Override
            public void encode(ByteBuf buf, ShuttleConfig val) {
                FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
                fbuf.writeVarInt(val.mode());
                fbuf.writeUtf(val.selectedTraitId(), 32);
                fbuf.writeBoolean(val.areaBrush3x3());
                fbuf.writeBoolean(val.showOverlay());
                fbuf.writeBoolean(val.backpackLinked());
                fbuf.writeVarInt(val.quickSelectMask());
            }
        };

        public ShuttleConfig {
            mode = (mode >= 0 && mode <= 2) ? mode : MODE_WEAVE;
            selectedTraitId = LawTrait.byId(selectedTraitId) != null ? selectedTraitId : LawTrait.BOUNCY.id();
            int validAll = LawTrait.allTraitsBitMask();
            quickSelectMask = (quickSelectMask & validAll) != 0 ? (quickSelectMask & validAll) : validAll;
        }

        public LawTrait selectedTrait() {
            LawTrait t = LawTrait.byId(selectedTraitId);
            return t != null ? t : LawTrait.BOUNCY;
        }

        public boolean isQuickSelect(LawTrait trait) {
            return (quickSelectMask & trait.bitMask()) != 0;
        }

        public List<LawTrait> quickSelectTraits() {
            List<LawTrait> list = LawTrait.fromMask(quickSelectMask);
            return list.isEmpty() ? List.of(LawTrait.values()) : list;
        }

        public ShuttleConfig withMode(int newMode) {
            return new ShuttleConfig(newMode, selectedTraitId, areaBrush3x3, showOverlay, backpackLinked, quickSelectMask);
        }

        public ShuttleConfig withSelectedTrait(String newTraitId) {
            return new ShuttleConfig(mode, newTraitId, areaBrush3x3, showOverlay, backpackLinked, quickSelectMask);
        }

        public ShuttleConfig withAreaBrush(boolean brush) {
            return new ShuttleConfig(mode, selectedTraitId, brush, showOverlay, backpackLinked, quickSelectMask);
        }

        public ShuttleConfig withShowOverlay(boolean overlay) {
            return new ShuttleConfig(mode, selectedTraitId, areaBrush3x3, overlay, backpackLinked, quickSelectMask);
        }

        public ShuttleConfig withBackpackLinked(boolean linked) {
            return new ShuttleConfig(mode, selectedTraitId, areaBrush3x3, showOverlay, linked, quickSelectMask);
        }

        public ShuttleConfig withQuickSelectMask(int mask) {
            return new ShuttleConfig(mode, selectedTraitId, areaBrush3x3, showOverlay, backpackLinked, mask);
        }

        public ShuttleConfig toggleQuickSelect(LawTrait trait) {
            int bit = trait.bitMask();
            int next = (quickSelectMask & bit) != 0 ? (quickSelectMask & ~bit) : (quickSelectMask | bit);
            if (next == 0) {
                return this; // Always keep at least 1 law in the quick-select wheel
            }
            return withQuickSelectMask(next);
        }

        public ShuttleConfig cycleMode(int step) {
            int next = Math.floorMod(mode + step, 3);
            return withMode(next);
        }

        public ShuttleConfig cycleSelectedTrait(int step) {
            List<LawTrait> wheel = quickSelectTraits();
            if (wheel.isEmpty()) {
                return this;
            }
            LawTrait cur = selectedTrait();
            int idx = wheel.indexOf(cur);
            int nextIdx = idx < 0 ? 0 : Math.floorMod(idx + step, wheel.size());
            return withSelectedTrait(wheel.get(nextIdx).id());
        }
    }
}
