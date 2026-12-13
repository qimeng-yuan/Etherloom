package com.etherloom.modules.lantern.compat.rei;

import com.etherloom.modules.lantern.compat.recipeviewer.EtherloomRecipeShowcase;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.weaving.WeavingItems;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.forge.REIPluginClient;
import me.shedaniel.rei.plugin.common.displays.DefaultInformationDisplay;
import me.shedaniel.rei.plugin.common.displays.crafting.DefaultCustomShapelessDisplay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Optional REI (Roughly Enough Items) integration plugin for NeoForge 1.21.1.
 * Discovered by REI via {@link REIPluginClient}; never class-loaded unless REI is installed.
 */
@REIPluginClient
public final class EtherloomReiPlugin implements REIClientPlugin {

    public static final CategoryIdentifier<PedestalDisplay> PEDESTAL_CATEGORY =
            CategoryIdentifier.of(EtherloomRecipeShowcase.PEDESTAL_CATEGORY_ID);

    public static final CategoryIdentifier<UpgradeDisplay> UPGRADE_CATEGORY =
            CategoryIdentifier.of(EtherloomRecipeShowcase.UPGRADE_CATEGORY_ID);

    public static final CategoryIdentifier<LawExtractionDisplay> LAW_EXTRACTION_CATEGORY =
            CategoryIdentifier.of(EtherloomRecipeShowcase.LAW_EXTRACTION_CATEGORY_ID);

    @Override
    public void registerCategories(CategoryRegistry registry) {
        registry.add(new PedestalCategory());
        registry.addWorkstations(PEDESTAL_CATEGORY, EntryStacks.of(LanternItems.LANTERN_PEDESTAL.get()));

        registry.add(new UpgradeCategory());
        registry.addWorkstations(UPGRADE_CATEGORY, EntryStacks.of(LanternItems.OMNI_DOMAIN_LANTERN.get()));
        registry.addWorkstations(UPGRADE_CATEGORY, EntryStacks.of(LanternItems.SKY_DOMAIN_LANTERN.get()));
        registry.addWorkstations(UPGRADE_CATEGORY, EntryStacks.of(LanternItems.POTION_DOMAIN_LANTERN.get()));
        registry.addWorkstations(UPGRADE_CATEGORY, EntryStacks.of(LanternItems.VERDANT_DOMAIN_LANTERN.get()));

        registry.add(new LawExtractionCategory());
        registry.addWorkstations(LAW_EXTRACTION_CATEGORY, EntryStacks.of(WeavingItems.LAW_SHUTTLE.get()));
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        // 1. Dynamic crafting displays in vanilla Crafting category
        for (EtherloomRecipeShowcase.DynamicCraftingEntry entry : EtherloomRecipeShowcase.buildDynamicCraftingRecipes()) {
            List<EntryIngredient> inputs = new ArrayList<>();
            for (List<ItemStack> variants : entry.inputs()) {
                inputs.add(EntryIngredients.ofItemStacks(variants));
            }
            List<EntryIngredient> outputs = List.of(EntryIngredients.of(entry.output()));
            registry.add(DefaultCustomShapelessDisplay.simple(inputs, outputs, Optional.of(entry.id())));
        }

        // 2. Pedestal Power & Lantern Upgrade custom displays
        for (EtherloomRecipeShowcase.PedestalEntry entry : EtherloomRecipeShowcase.buildPedestalEntries()) {
            registry.add(new PedestalDisplay(entry));
        }
        for (EtherloomRecipeShowcase.UpgradeEntry entry : EtherloomRecipeShowcase.buildUpgradeEntries()) {
            registry.add(new UpgradeDisplay(entry));
        }
        for (EtherloomRecipeShowcase.LawExtractionEntry entry : EtherloomRecipeShowcase.buildLawExtractionEntries()) {
            registry.add(new LawExtractionDisplay(entry));
        }

        // 3. In-game REI Information displays
        for (EtherloomRecipeShowcase.InfoEntry info : EtherloomRecipeShowcase.buildInfoEntries()) {
            DefaultInformationDisplay display = DefaultInformationDisplay.createFromEntries(
                    EntryIngredients.ofItemStacks(info.targets()),
                    info.title()
            );
            display.lines(info.lines());
            registry.add(display);
        }
    }

    public static final class PedestalDisplay extends BasicDisplay {

        private final EtherloomRecipeShowcase.PedestalEntry entry;

        public PedestalDisplay(EtherloomRecipeShowcase.PedestalEntry entry) {
            super(
                    List.of(
                            EntryIngredients.of(entry.lantern()),
                            EntryIngredients.of(LanternItems.LANTERN_PEDESTAL.get()),
                            EntryIngredients.of(entry.core())
                    ),
                    List.of(EntryIngredients.of(entry.lantern())),
                    Optional.of(entry.id())
            );
            this.entry = entry;
        }

        public EtherloomRecipeShowcase.PedestalEntry entry() {
            return entry;
        }

        @Override
        public CategoryIdentifier<?> getCategoryIdentifier() {
            return PEDESTAL_CATEGORY;
        }
    }

    public static final class UpgradeDisplay extends BasicDisplay {

        private final EtherloomRecipeShowcase.UpgradeEntry entry;

        public UpgradeDisplay(EtherloomRecipeShowcase.UpgradeEntry entry) {
            super(
                    List.of(
                            EntryIngredients.ofItemStacks(entry.targetLanterns()),
                            EntryIngredients.of(entry.core())
                    ),
                    List.of(EntryIngredients.ofItemStacks(entry.targetLanterns())),
                    Optional.of(entry.id())
            );
            this.entry = entry;
        }

        public EtherloomRecipeShowcase.UpgradeEntry entry() {
            return entry;
        }

        @Override
        public CategoryIdentifier<?> getCategoryIdentifier() {
            return UPGRADE_CATEGORY;
        }
    }

    private static final class PedestalCategory implements DisplayCategory<PedestalDisplay> {

        @Override
        public CategoryIdentifier<? extends PedestalDisplay> getCategoryIdentifier() {
            return PEDESTAL_CATEGORY;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.pedestal");
        }

        @Override
        public Renderer getIcon() {
            return EntryStacks.of(LanternItems.LANTERN_PEDESTAL.get());
        }

        @Override
        public int getDisplayHeight() {
            return 66;
        }

        @Override
        public int getDisplayWidth(PedestalDisplay display) {
            return 176;
        }

        @Override
        public List<Widget> setupDisplay(PedestalDisplay display, Rectangle bounds) {
            List<Widget> widgets = new ArrayList<>();
            widgets.add(Widgets.createRecipeBase(bounds));

            int ox = bounds.x + 8;
            int oy = bounds.y + 8;
            widgets.add(Widgets.createSlot(new Point(ox, oy)).entries(display.getInputEntries().get(0)).markInput());
            widgets.add(Widgets.createLabel(new Point(ox + 22, oy + 5), Component.literal("+")).noShadow().color(0x475569));
            widgets.add(Widgets.createSlot(new Point(ox + 28, oy)).entries(display.getInputEntries().get(1)).markInput());
            widgets.add(Widgets.createLabel(new Point(ox + 50, oy + 5), Component.literal("+")).noShadow().color(0x475569));
            widgets.add(Widgets.createSlot(new Point(ox + 56, oy)).entries(display.getInputEntries().get(2)).markInput());
            widgets.add(Widgets.createArrow(new Point(ox + 78, oy + 1)));
            widgets.add(Widgets.createSlot(new Point(ox + 108, oy)).entries(display.getOutputEntries().get(0)).markOutput());
            widgets.add(Widgets.createLabel(new Point(ox + 130, oy + 5), Component.translatable("rv.etherloom.pedestal.permanent_badge"))
                    .leftAligned().noShadow().color(0xD97706));

            Font font = Minecraft.getInstance().font;
            List<FormattedCharSequence> lines = font.split(display.entry().description(), bounds.width - 14);
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                int y = oy + 24;
                for (FormattedCharSequence line : lines) {
                    if (y > bounds.getMaxY() - 10) {
                        break;
                    }
                    graphics.drawString(font, line, ox, y, 0x334155, false);
                    y += 10;
                }
            }));
            return widgets;
        }
    }

    private static final class UpgradeCategory implements DisplayCategory<UpgradeDisplay> {

        @Override
        public CategoryIdentifier<? extends UpgradeDisplay> getCategoryIdentifier() {
            return UPGRADE_CATEGORY;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.upgrade");
        }

        @Override
        public Renderer getIcon() {
            return EntryStacks.of(LanternItems.ASTRAL_UPGRADE_CORE.get());
        }

        @Override
        public int getDisplayHeight() {
            return 70;
        }

        @Override
        public int getDisplayWidth(UpgradeDisplay display) {
            return 176;
        }

        @Override
        public List<Widget> setupDisplay(UpgradeDisplay display, Rectangle bounds) {
            List<Widget> widgets = new ArrayList<>();
            widgets.add(Widgets.createRecipeBase(bounds));

            int ox = bounds.x + 8;
            int oy = bounds.y + 8;
            widgets.add(Widgets.createSlot(new Point(ox, oy)).entries(display.getInputEntries().get(0)).markInput());
            widgets.add(Widgets.createLabel(new Point(ox + 22, oy + 5), Component.literal("+")).noShadow().color(0x475569));
            widgets.add(Widgets.createSlot(new Point(ox + 28, oy)).entries(display.getInputEntries().get(1)).markInput());
            widgets.add(Widgets.createSlot(new Point(bounds.getMaxX() - 26, oy)).entries(display.getOutputEntries().get(0)).markOutput());

            EtherloomRecipeShowcase.UpgradeEntry entry = display.entry();
            Font font = Minecraft.getInstance().font;
            List<FormattedCharSequence> lines = font.split(entry.description(), bounds.width - 14);
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                graphics.drawString(font, entry.title(), ox + 50, oy, 0x1E293B, false);
                graphics.drawString(font, entry.costSummary(), ox + 50, oy + 11, 0x2563EB, false);
                int y = oy + 25;
                for (FormattedCharSequence line : lines) {
                    if (y > bounds.getMaxY() - 10) {
                        break;
                    }
                    graphics.drawString(font, line, ox, y, 0x475569, false);
                    y += 10;
                }
            }));
            return widgets;
        }
    }

    public static final class LawExtractionDisplay extends BasicDisplay {

        private final EtherloomRecipeShowcase.LawExtractionEntry entry;

        public LawExtractionDisplay(EtherloomRecipeShowcase.LawExtractionEntry entry) {
            super(
                    List.of(
                            EntryIngredients.ofItemStacks(entry.sourceBlocks()),
                            EntryIngredients.of(entry.shuttle()),
                            EntryIngredients.of(entry.blankThread())
                    ),
                    List.of(EntryIngredients.of(entry.outputThread())),
                    Optional.of(entry.id())
            );
            this.entry = entry;
        }

        public EtherloomRecipeShowcase.LawExtractionEntry entry() {
            return entry;
        }

        @Override
        public CategoryIdentifier<?> getCategoryIdentifier() {
            return LAW_EXTRACTION_CATEGORY;
        }
    }

    private static final class LawExtractionCategory implements DisplayCategory<LawExtractionDisplay> {

        @Override
        public CategoryIdentifier<? extends LawExtractionDisplay> getCategoryIdentifier() {
            return LAW_EXTRACTION_CATEGORY;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.law_extraction");
        }

        @Override
        public Renderer getIcon() {
            return EntryStacks.of(WeavingItems.LAW_SHUTTLE.get());
        }

        @Override
        public int getDisplayHeight() {
            return 66;
        }

        @Override
        public int getDisplayWidth(LawExtractionDisplay display) {
            return 176;
        }

        @Override
        public List<Widget> setupDisplay(LawExtractionDisplay display, Rectangle bounds) {
            List<Widget> widgets = new ArrayList<>();
            widgets.add(Widgets.createRecipeBase(bounds));

            int ox = bounds.x + 8;
            int oy = bounds.y + 8;
            widgets.add(Widgets.createSlot(new Point(ox, oy)).entries(display.getInputEntries().get(0)).markInput());
            widgets.add(Widgets.createLabel(new Point(ox + 22, oy + 5), Component.literal("+")).noShadow().color(0x475569));
            widgets.add(Widgets.createSlot(new Point(ox + 28, oy)).entries(display.getInputEntries().get(1)).markInput());
            widgets.add(Widgets.createLabel(new Point(ox + 50, oy + 5), Component.literal("+")).noShadow().color(0x475569));
            widgets.add(Widgets.createSlot(new Point(ox + 56, oy)).entries(display.getInputEntries().get(2)).markInput());
            widgets.add(Widgets.createArrow(new Point(ox + 78, oy + 1)));
            widgets.add(Widgets.createSlot(new Point(ox + 108, oy)).entries(display.getOutputEntries().get(0)).markOutput());

            Font font = Minecraft.getInstance().font;
            List<FormattedCharSequence> lines = font.split(display.entry().description(), bounds.width - 14);
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                int y = oy + 24;
                for (FormattedCharSequence line : lines) {
                    if (y > bounds.getMaxY() - 10) {
                        break;
                    }
                    graphics.drawString(font, line, ox, y, 0x334155, false);
                    y += 10;
                }
            }));
            return widgets;
        }
    }
}
