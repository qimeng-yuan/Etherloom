package com.etherloom.modules.weaving;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.List;

/**
 * Forge 1.20.1 NBT persistence helpers and config record for {@link LawShuttleItem}.
 */
public final class WeavingComponents {

    private static final String KEY_SHUTTLE_CONFIG = "EtherloomShuttle";

    private WeavingComponents() {
    }

    public static void register(IEventBus modEventBus) {
        // 1.20.1 stores shuttle config in ItemStack NBT and world law data in DimensionLawWeaveSavedData.
    }

    public static ShuttleConfig getShuttleConfig(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ShuttleConfig.DEFAULT;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(KEY_SHUTTLE_CONFIG)) {
            return ShuttleConfig.DEFAULT;
        }
        Tag raw = tag.get(KEY_SHUTTLE_CONFIG);
        if (raw == null) {
            return ShuttleConfig.DEFAULT;
        }
        return ShuttleConfig.CODEC.parse(NbtOps.INSTANCE, raw).result().orElse(ShuttleConfig.DEFAULT);
    }

    public static void setShuttleConfig(ItemStack stack, ShuttleConfig config) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        ShuttleConfig effective = config == null ? ShuttleConfig.DEFAULT : config;
        ShuttleConfig.CODEC.encodeStart(NbtOps.INSTANCE, effective).result().ifPresent(encoded ->
                stack.getOrCreateTag().put(KEY_SHUTTLE_CONFIG, encoded));
    }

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
                return this;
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
