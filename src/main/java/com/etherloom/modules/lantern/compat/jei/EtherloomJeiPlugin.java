package com.etherloom.modules.lantern.compat.jei;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.compat.recipeviewer.EtherloomRecipeShowcase;
import com.etherloom.modules.lantern.item.LanternItems;
import com.etherloom.modules.weaving.WeavingItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.common.crafting.StrictNBTIngredient;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional JEI integration plugin for NeoForge 1.21.1.
 * Loaded solely by JEI when present; never class-loaded otherwise.
 */
@JeiPlugin
public final class EtherloomJeiPlugin implements IModPlugin {

    private static final ResourceLocation PLUGIN_ID = ModConstants.id("jei_plugin");

    public static final RecipeType<EtherloomRecipeShowcase.PedestalEntry> PEDESTAL_TYPE =
            RecipeType.create(ModConstants.MOD_ID, "pedestal_power", EtherloomRecipeShowcase.PedestalEntry.class);

    public static final RecipeType<EtherloomRecipeShowcase.UpgradeEntry> UPGRADE_TYPE =
            RecipeType.create(ModConstants.MOD_ID, "lantern_upgrade", EtherloomRecipeShowcase.UpgradeEntry.class);

    public static final RecipeType<EtherloomRecipeShowcase.LawExtractionEntry> LAW_EXTRACTION_TYPE =
            RecipeType.create(ModConstants.MOD_ID, "law_extraction", EtherloomRecipeShowcase.LawExtractionEntry.class);

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_ID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new PedestalCategory(guiHelper),
                new UpgradeCategory(guiHelper),
                new LawExtractionCategory(guiHelper)
        );
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // 1. Dynamic crafting recipes (Ether Amalgam, Auto-Refuel, Omni Fusions, Backpack Module, Crafting Fueling)
        List<CraftingRecipe> craftingShowcases = new ArrayList<>();
        for (EtherloomRecipeShowcase.DynamicCraftingEntry entry : EtherloomRecipeShowcase.buildDynamicCraftingRecipes()) {
            NonNullList<Ingredient> ingredients = NonNullList.create();
            for (List<ItemStack> variants : entry.inputs()) {
                if (variants.size() == 1 && variants.get(0).hasTag()) {
                    ingredients.add(StrictNBTIngredient.of(variants.get(0)));
                } else {
                    ingredients.add(Ingredient.of(variants.toArray(ItemStack[]::new)));
                }
            }
            ShapelessRecipe recipe = new ShapelessRecipe(
                    entry.id(),
                    "etherloom_showcase",
                    CraftingBookCategory.MISC,
                    entry.output().copy(),
                    ingredients
            );
            craftingShowcases.add(recipe);
        }
        registration.addRecipes(RecipeTypes.CRAFTING, craftingShowcases);

        // 2. Pedestal Power, Lantern Upgrade & Law Extraction custom categories
        registration.addRecipes(PEDESTAL_TYPE, EtherloomRecipeShowcase.buildPedestalEntries());
        registration.addRecipes(UPGRADE_TYPE, EtherloomRecipeShowcase.buildUpgradeEntries());
        registration.addRecipes(LAW_EXTRACTION_TYPE, EtherloomRecipeShowcase.buildLawExtractionEntries());

        // 3. Concise item info pages
        for (EtherloomRecipeShowcase.InfoEntry info : EtherloomRecipeShowcase.buildInfoEntries()) {
            registration.addItemStackInfo(info.targets(), info.lines().toArray(Component[]::new));
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(LanternItems.LANTERN_PEDESTAL.get()), PEDESTAL_TYPE);
        registration.addRecipeCatalyst(new ItemStack(LanternItems.OMNI_DOMAIN_LANTERN.get()), UPGRADE_TYPE);
        registration.addRecipeCatalyst(new ItemStack(LanternItems.SKY_DOMAIN_LANTERN.get()), UPGRADE_TYPE);
        registration.addRecipeCatalyst(new ItemStack(LanternItems.POTION_DOMAIN_LANTERN.get()), UPGRADE_TYPE);
        registration.addRecipeCatalyst(new ItemStack(LanternItems.VERDANT_DOMAIN_LANTERN.get()), UPGRADE_TYPE);
        registration.addRecipeCatalyst(new ItemStack(WeavingItems.LAW_SHUTTLE.get()), LAW_EXTRACTION_TYPE);
    }

    private static final class PedestalCategory implements IRecipeCategory<EtherloomRecipeShowcase.PedestalEntry> {

        private static final int WIDTH = 166;
        private static final int HEIGHT = 56;
        private final IDrawable background;
        private final IDrawable icon;
        private final IDrawable slotDrawable;

        PedestalCategory(IGuiHelper guiHelper) {
            this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
            this.icon = guiHelper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(LanternItems.LANTERN_PEDESTAL.get()));
            this.slotDrawable = guiHelper.getSlotDrawable();
        }

        @Override
        public RecipeType<EtherloomRecipeShowcase.PedestalEntry> getRecipeType() {
            return PEDESTAL_TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.pedestal");
        }

        @Override
        public IDrawable getBackground() {
            return background;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, EtherloomRecipeShowcase.PedestalEntry recipe, IFocusGroup focuses) {
            builder.addSlot(RecipeIngredientRole.INPUT, 6, 7).addItemStack(recipe.lantern());
            builder.addSlot(RecipeIngredientRole.CATALYST, 36, 7).addItemStack(new ItemStack(LanternItems.LANTERN_PEDESTAL.get()));
            builder.addSlot(RecipeIngredientRole.INPUT, 66, 7).addItemStack(recipe.core());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 140, 7).addItemStack(recipe.lantern());
        }

        @Override
        public void draw(EtherloomRecipeShowcase.PedestalEntry recipe, IRecipeSlotsView slotsView, GuiGraphics graphics, double mouseX, double mouseY) {
            slotDrawable.draw(graphics, 5, 6);
            slotDrawable.draw(graphics, 35, 6);
            slotDrawable.draw(graphics, 65, 6);
            slotDrawable.draw(graphics, 139, 6);

            Font font = Minecraft.getInstance().font;
            graphics.drawString(font, "+", 27, 11, 0x475569, false);
            graphics.drawString(font, "+", 57, 11, 0x475569, false);
            graphics.drawString(font, "→", 98, 11, 0x2563EB, false);
            graphics.drawString(font, Component.translatable("rv.etherloom.pedestal.permanent_badge"), 109, 11, 0xD97706, false);

            int y = 30;
            for (FormattedCharSequence line : font.split(recipe.description(), WIDTH - 8)) {
                if (y > HEIGHT - 8) {
                    break;
                }
                graphics.drawString(font, line, 4, y, 0x334155, false);
                y += 10;
            }
        }
    }

    private static final class UpgradeCategory implements IRecipeCategory<EtherloomRecipeShowcase.UpgradeEntry> {

        private static final int WIDTH = 166;
        private static final int HEIGHT = 60;
        private final IDrawable background;
        private final IDrawable icon;
        private final IDrawable slotDrawable;

        UpgradeCategory(IGuiHelper guiHelper) {
            this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
            this.icon = guiHelper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(LanternItems.ASTRAL_UPGRADE_CORE.get()));
            this.slotDrawable = guiHelper.getSlotDrawable();
        }

        @Override
        public RecipeType<EtherloomRecipeShowcase.UpgradeEntry> getRecipeType() {
            return UPGRADE_TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.upgrade");
        }

        @Override
        public IDrawable getBackground() {
            return background;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, EtherloomRecipeShowcase.UpgradeEntry recipe, IFocusGroup focuses) {
            builder.addSlot(RecipeIngredientRole.INPUT, 6, 7).addItemStacks(recipe.targetLanterns());
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 7).addItemStack(recipe.core());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 142, 7).addItemStacks(recipe.targetLanterns());
        }

        @Override
        public void draw(EtherloomRecipeShowcase.UpgradeEntry recipe, IRecipeSlotsView slotsView, GuiGraphics graphics, double mouseX, double mouseY) {
            slotDrawable.draw(graphics, 5, 6);
            slotDrawable.draw(graphics, 33, 6);
            slotDrawable.draw(graphics, 141, 6);

            Font font = Minecraft.getInstance().font;
            graphics.drawString(font, "+", 25, 11, 0x475569, false);
            graphics.drawString(font, recipe.title(), 56, 6, 0x1E293B, false);
            graphics.drawString(font, recipe.costSummary(), 56, 17, 0x2563EB, false);

            int y = 31;
            for (FormattedCharSequence line : font.split(recipe.description(), WIDTH - 8)) {
                if (y > HEIGHT - 8) {
                    break;
                }
                graphics.drawString(font, line, 4, y, 0x475569, false);
                y += 10;
            }
        }
    }

    private static final class LawExtractionCategory implements IRecipeCategory<EtherloomRecipeShowcase.LawExtractionEntry> {

        private static final int WIDTH = 166;
        private static final int HEIGHT = 56;
        private final IDrawable background;
        private final IDrawable icon;
        private final IDrawable slotDrawable;

        LawExtractionCategory(IGuiHelper guiHelper) {
            this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
            this.icon = guiHelper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(WeavingItems.LAW_SHUTTLE.get()));
            this.slotDrawable = guiHelper.getSlotDrawable();
        }

        @Override
        public RecipeType<EtherloomRecipeShowcase.LawExtractionEntry> getRecipeType() {
            return LAW_EXTRACTION_TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rv.etherloom.category.law_extraction");
        }

        @Override
        public IDrawable getBackground() {
            return background;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, EtherloomRecipeShowcase.LawExtractionEntry recipe, IFocusGroup focuses) {
            builder.addSlot(RecipeIngredientRole.CATALYST, 6, 7).addItemStacks(recipe.sourceBlocks());
            builder.addSlot(RecipeIngredientRole.CATALYST, 36, 7).addItemStack(recipe.shuttle());
            builder.addSlot(RecipeIngredientRole.INPUT, 66, 7).addItemStack(recipe.blankThread());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 122, 7).addItemStack(recipe.outputThread());
        }

        @Override
        public void draw(EtherloomRecipeShowcase.LawExtractionEntry recipe, IRecipeSlotsView slotsView, GuiGraphics graphics, double mouseX, double mouseY) {
            slotDrawable.draw(graphics, 5, 6);
            slotDrawable.draw(graphics, 35, 6);
            slotDrawable.draw(graphics, 65, 6);
            slotDrawable.draw(graphics, 121, 6);

            Font font = Minecraft.getInstance().font;
            graphics.drawString(font, "+", 27, 11, 0x475569, false);
            graphics.drawString(font, "+", 57, 11, 0x475569, false);
            graphics.drawString(font, "→", 98, 11, 0x7C3AED, false);

            int y = 30;
            for (FormattedCharSequence line : font.split(recipe.description(), WIDTH - 8)) {
                if (y > HEIGHT - 8) {
                    break;
                }
                graphics.drawString(font, line, 4, y, 0x334155, false);
                y += 10;
            }
        }
    }
}
