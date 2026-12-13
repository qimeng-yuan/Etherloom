package com.etherloom.modules.lantern.compat.emi;

import com.etherloom.modules.lantern.compat.recipeviewer.EtherloomRecipeShowcase;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.weaving.WeavingItems;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiInfoRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional EMI integration plugin for NeoForge 1.21.1.
 * Discovered by EMI via {@link EmiEntrypoint}; never class-loaded unless EMI is installed.
 */
@EmiEntrypoint
public final class EtherloomEmiPlugin implements EmiPlugin {

    public static final EmiRecipeCategory PEDESTAL_CATEGORY = new EmiRecipeCategory(
            EtherloomRecipeShowcase.PEDESTAL_CATEGORY_ID,
            EmiStack.of(LanternItems.LANTERN_PEDESTAL.get())
    );

    public static final EmiRecipeCategory UPGRADE_CATEGORY = new EmiRecipeCategory(
            EtherloomRecipeShowcase.UPGRADE_CATEGORY_ID,
            EmiStack.of(LanternItems.ASTRAL_UPGRADE_CORE.get())
    );

    public static final EmiRecipeCategory LAW_EXTRACTION_CATEGORY = new EmiRecipeCategory(
            EtherloomRecipeShowcase.LAW_EXTRACTION_CATEGORY_ID,
            EmiStack.of(WeavingItems.LAW_SHUTTLE.get())
    );

    @Override
    public void register(EmiRegistry registry) {
        // 1. Custom categories & workstations
        registry.addCategory(PEDESTAL_CATEGORY);
        registry.addWorkstation(PEDESTAL_CATEGORY, EmiStack.of(LanternItems.LANTERN_PEDESTAL.get()));

        registry.addCategory(UPGRADE_CATEGORY);
        registry.addWorkstation(UPGRADE_CATEGORY, EmiStack.of(LanternItems.OMNI_DOMAIN_LANTERN.get()));
        registry.addWorkstation(UPGRADE_CATEGORY, EmiStack.of(LanternItems.SKY_DOMAIN_LANTERN.get()));
        registry.addWorkstation(UPGRADE_CATEGORY, EmiStack.of(LanternItems.POTION_DOMAIN_LANTERN.get()));
        registry.addWorkstation(UPGRADE_CATEGORY, EmiStack.of(LanternItems.VERDANT_DOMAIN_LANTERN.get()));

        registry.addCategory(LAW_EXTRACTION_CATEGORY);
        registry.addWorkstation(LAW_EXTRACTION_CATEGORY, EmiStack.of(WeavingItems.LAW_SHUTTLE.get()));

        // 2. Dynamic crafting showcases
        for (EtherloomRecipeShowcase.DynamicCraftingEntry entry : EtherloomRecipeShowcase.buildDynamicCraftingRecipes()) {
            List<EmiIngredient> inputs = new ArrayList<>();
            for (List<ItemStack> variants : entry.inputs()) {
                inputs.add(toEmiIngredient(variants));
            }
            registry.addRecipe(new EmiCraftingRecipe(inputs, EmiStack.of(entry.output()), entry.id(), true));
        }

        // 3. Pedestal Power & Lantern Upgrade custom recipes
        for (EtherloomRecipeShowcase.PedestalEntry entry : EtherloomRecipeShowcase.buildPedestalEntries()) {
            registry.addRecipe(new PedestalEmiRecipe(entry));
        }
        for (EtherloomRecipeShowcase.UpgradeEntry entry : EtherloomRecipeShowcase.buildUpgradeEntries()) {
            registry.addRecipe(new UpgradeEmiRecipe(entry));
        }
        for (EtherloomRecipeShowcase.LawExtractionEntry entry : EtherloomRecipeShowcase.buildLawExtractionEntries()) {
            registry.addRecipe(new LawExtractionEmiRecipe(entry));
        }

        // 4. In-game mechanics info recipes
        for (EtherloomRecipeShowcase.InfoEntry info : EtherloomRecipeShowcase.buildInfoEntries()) {
            List<EmiIngredient> targets = info.targets().stream()
                    .map(stack -> (EmiIngredient) EmiStack.of(stack))
                    .toList();
            registry.addRecipe(new EmiInfoRecipe(targets, info.lines(), info.id()));
        }
    }

    private static EmiIngredient toEmiIngredient(List<ItemStack> variants) {
        if (variants.size() == 1) {
            return EmiStack.of(variants.getFirst());
        }
        List<EmiStack> stacks = variants.stream().map(EmiStack::of).toList();
        return EmiIngredient.of(stacks);
    }

    private static final class PedestalEmiRecipe extends BasicEmiRecipe {

        private final EtherloomRecipeShowcase.PedestalEntry entry;
        private final EmiStack lanternStack;
        private final EmiStack pedestalStack;
        private final EmiStack coreStack;

        PedestalEmiRecipe(EtherloomRecipeShowcase.PedestalEntry entry) {
            super(PEDESTAL_CATEGORY, entry.id(), 166, 56);
            this.entry = entry;
            this.lanternStack = EmiStack.of(entry.lantern());
            this.pedestalStack = EmiStack.of(LanternItems.LANTERN_PEDESTAL.get());
            this.coreStack = EmiStack.of(entry.core());
            this.inputs.add(lanternStack);
            this.inputs.add(coreStack);
            this.catalysts.add(pedestalStack);
            this.outputs.add(lanternStack);
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addSlot(lanternStack, 4, 5);
            widgets.addText(Component.literal("+"), 25, 10, 0x475569, false);
            widgets.addSlot(pedestalStack, 34, 5).catalyst(true);
            widgets.addText(Component.literal("+"), 55, 10, 0x475569, false);
            widgets.addSlot(coreStack, 64, 5);
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 88, 6);
            widgets.addSlot(lanternStack, 118, 5).recipeContext(this);
            widgets.addText(Component.translatable("rv.etherloom.pedestal.permanent_badge"), 140, 10, 0xD97706, false);

            Font font = Minecraft.getInstance().font;
            int y = 29;
            for (FormattedCharSequence line : font.split(entry.description(), width - 8)) {
                if (y > height - 8) {
                    break;
                }
                widgets.addText(line, 4, y, 0x334155, false);
                y += 10;
            }
        }
    }

    private static final class UpgradeEmiRecipe extends BasicEmiRecipe {

        private final EtherloomRecipeShowcase.UpgradeEntry entry;
        private final EmiIngredient targetLanterns;
        private final EmiStack coreStack;

        UpgradeEmiRecipe(EtherloomRecipeShowcase.UpgradeEntry entry) {
            super(UPGRADE_CATEGORY, entry.id(), 166, 60);
            this.entry = entry;
            this.targetLanterns = toEmiIngredient(entry.targetLanterns());
            this.coreStack = EmiStack.of(entry.core());
            this.inputs.add(targetLanterns);
            this.inputs.add(coreStack);
            for (ItemStack target : entry.targetLanterns()) {
                this.outputs.add(EmiStack.of(target));
            }
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addSlot(targetLanterns, 4, 5);
            widgets.addText(Component.literal("+"), 25, 10, 0x475569, false);
            widgets.addSlot(coreStack, 34, 5);
            widgets.addText(entry.title(), 56, 5, 0x1E293B, false);
            widgets.addText(entry.costSummary(), 56, 16, 0x2563EB, false);
            widgets.addSlot(targetLanterns, 144, 5).recipeContext(this);

            Font font = Minecraft.getInstance().font;
            int y = 30;
            for (FormattedCharSequence line : font.split(entry.description(), width - 8)) {
                if (y > height - 8) {
                    break;
                }
                widgets.addText(line, 4, y, 0x475569, false);
                y += 10;
            }
        }
    }

    private static final class LawExtractionEmiRecipe extends BasicEmiRecipe {

        private final EtherloomRecipeShowcase.LawExtractionEntry entry;
        private final EmiIngredient sourceBlocks;
        private final EmiStack blankThread;
        private final EmiStack shuttle;
        private final EmiStack outputThread;

        LawExtractionEmiRecipe(EtherloomRecipeShowcase.LawExtractionEntry entry) {
            super(LAW_EXTRACTION_CATEGORY, entry.id(), 166, 56);
            this.entry = entry;
            this.sourceBlocks = toEmiIngredient(entry.sourceBlocks());
            this.blankThread = EmiStack.of(entry.blankThread());
            this.shuttle = EmiStack.of(entry.shuttle());
            this.outputThread = EmiStack.of(entry.outputThread());
            this.inputs.add(blankThread);
            this.catalysts.add(sourceBlocks);
            this.catalysts.add(shuttle);
            this.outputs.add(outputThread);
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addSlot(sourceBlocks, 4, 5).catalyst(true);
            widgets.addText(Component.literal("+"), 25, 10, 0x475569, false);
            widgets.addSlot(shuttle, 34, 5).catalyst(true);
            widgets.addText(Component.literal("+"), 55, 10, 0x475569, false);
            widgets.addSlot(blankThread, 64, 5);
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 88, 6);
            widgets.addSlot(outputThread, 118, 5).recipeContext(this);

            Font font = Minecraft.getInstance().font;
            int y = 29;
            for (FormattedCharSequence line : font.split(entry.description(), width - 8)) {
                if (y > height - 8) {
                    break;
                }
                widgets.addText(line, 4, y, 0x334155, false);
                y += 10;
            }
        }
    }
}
