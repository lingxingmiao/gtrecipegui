package com.fengmang.gtrecipegui;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.IntValue;
import com.cleanroommc.modularui.api.value.IIntValue;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.FluidSlotSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.cleanroommc.modularui.widgets.slot.FluidSlot;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.widgets.menu.DropdownWidget;
import gregtech.api.GTValues;
import gregtech.api.recipes.RecipeBuilder;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.builders.BlastRecipeBuilder;
import gregtech.api.recipes.builders.FusionRecipeBuilder;
import gregtech.api.unification.OreDictUnifier;
import gregtech.api.util.AssemblyLineManager;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;

/**
 * ModularUI holder for the GT recipe generator.
 * - Left: searchable/paged RecipeMap list (in-place refresh, no GUI reopen)
 * - Right: dynamic PhantomItemSlot / FluidSlot (JEI ghost drag built-in) + EU/duration/circuit
 * - Middle-click on a slot opens an amount dialog; cleanroom toggle; CT/GrS output toggle;
 *   assembly line research data UI
 */
public class RecipeEditorGuiHolder implements IGuiHolder<GuiData> {

    private final List<RecipeMap<?>> allMaps = new ArrayList<>();
    private final List<RecipeMap<?>> filteredMaps = new ArrayList<>();
    private String search = "";
    private int page = 0;
    private static final int PER_PAGE = 10;
    private int selectedMapIndex = -1;
    private ModularPanel panel;

    // amount dialog state
    private static final int KIND_ITEM_IN = 0;
    private static final int KIND_ITEM_OUT = 1;
    private static final int KIND_FLUID_IN = 2;
    private static final int KIND_FLUID_OUT = 3;
    private static final int KIND_RESEARCH = 4;
    private static final int KIND_DATA = 5;
    private IPanelHandler amountDialog;
    private final IntValue amountValue = new IntValue(1);
    private int amountKind = -1, amountIndex = -1;

    // per-slot item options (index 0..15)
    private final String[] inputOre = new String[16];
    private final String[] outputOre = new String[16];
    private final boolean[] inputNotConsumable = new boolean[16];
    private final int[] outputChance = new int[16]; // 0 = normal, >0 = per-mille chance (10000 = 100%)
    private final StringValue oreValue = new StringValue("");
    private final IntValue notConsumableValue = new IntValue(0);
    private final IntValue chanceValue = new IntValue(0);
    private final IntValue oreModeValue = new IntValue(0); // 0 = use item id, 1 = use ore dict name

    // recipe options
    private static final int CLEANROOM_NONE = 0;
    private static final int CLEANROOM_NORMAL = 1;
    private static final int CLEANROOM_STERILE = 2;
    private int cleanroomMode = CLEANROOM_NONE;
    private boolean groovy = false;

    // assembly line research
    private static final int RESEARCH_NONE = 0;
    private static final int RESEARCH_SCANNER = 1;
    private static final int RESEARCH_STATION = 2;
    private int researchType = RESEARCH_STATION;
    private final NonNullList<ItemStack> researchStack = NonNullList.withSize(1, ItemStack.EMPTY);
    private final ListHandler researchHandler = new ListHandler(researchStack);
    private final NonNullList<ItemStack> dataStackList = NonNullList.withSize(1, ItemStack.EMPTY);
    private final ListHandler dataStackHandler = new ListHandler(dataStackList);
    private final StringValue researchCWUtValue = new StringValue("16");
    private final StringValue researchEUtValue = new StringValue("30720");
    private boolean isAssemblyLine = false;

    private final NonNullList<ItemStack> inputs = NonNullList.withSize(16, ItemStack.EMPTY);
    private final NonNullList<ItemStack> outputs = NonNullList.withSize(16, ItemStack.EMPTY);
    private final ListHandler inputHandler = new ListHandler(inputs);
    private final ListHandler outputHandler = new ListHandler(outputs);

    private final FluidTank[] fluidInputTanks = new FluidTank[9];
    private final FluidTank[] fluidOutputTanks = new FluidTank[9];

    private final StringValue euValue = new StringValue("30");
    private final StringValue durationValue = new StringValue("100");
    private final StringValue circuitValue = new StringValue("");

    // EU tier dropdown (index into GTValues.VN/VA; -1 = custom)
    private int euTier = -1;
    private final IIntValue<Integer> euTierValue = new IntValue.Dynamic(
            () -> euTier,
            tier -> {
                euTier = tier;
                if (tier >= 0 && tier < GTValues.VA.length) {
                    euValue.setStringValue(String.valueOf(GTValues.VA[tier]));
                }
            });
    // duration unit: 0 = ticks (t), 1 = seconds (s)
    private int durationUnit = 0;
    // machine-specific params
    private final StringValue temperatureValue = new StringValue("1200");
    private final StringValue startEuValue = new StringValue("40000000");
    private final StringValue dimensionValue = new StringValue("");
    private final IntValue dimensionBlacklistValue = new IntValue(0);

    private RecipeMap<?> currentMap;

    public RecipeEditorGuiHolder() {
        for (int i = 0; i < fluidInputTanks.length; i++) {
            fluidInputTanks[i] = new FluidTank(64000);
            fluidOutputTanks[i] = new FluidTank(64000);
        }
        try {
            allMaps.addAll(RecipeMap.getRecipeMaps());
        } catch (Throwable t) {
            GTRecipeGUI.LOGGER.error("Failed to load recipe maps", t);
        }
        applyFilter();
        this.euTier = matchTier(this.euValue.getStringValue());
    }

    /** Returns the tier index whose recipe voltage equals the given string, or -1. */
    private static int matchTier(String s) {
        try {
            int v = Integer.parseInt(s.trim());
            for (int i = 0; i < GTValues.VA.length; i++) {
                if (GTValues.VA[i] == v) return i;
            }
        } catch (NumberFormatException ignored) {}
        return -1;
    }

    private void applyFilter() {
        filteredMaps.clear();
        String s = search.trim().toLowerCase();
        for (RecipeMap<?> m : allMaps) {
            if (s.isEmpty()) {
                filteredMaps.add(m);
            } else {
                // match both the unlocalized (English) and localized (Chinese) names
                boolean hit = m.unlocalizedName.toLowerCase().contains(s)
                        || localizedMapName(m).toLowerCase().contains(s);
                if (hit) {
                    filteredMaps.add(m);
                }
            }
        }
        int maxPage = Math.max(0, (filteredMaps.size() + PER_PAGE - 1) / PER_PAGE - 1);
        if (page > maxPage) page = maxPage;
        if (page < 0) page = 0;
        if (selectedMapIndex >= filteredMaps.size()) selectedMapIndex = -1;
        currentMap = (selectedMapIndex >= 0 && selectedMapIndex < filteredMaps.size()) ? filteredMaps.get(selectedMapIndex) : null;
    }

    private void prevPage() {
        if (page > 0) { page--; applyFilter(); }
    }

    private void nextPage() {
        int maxPage = Math.max(0, (filteredMaps.size() + PER_PAGE - 1) / PER_PAGE - 1);
        if (page < maxPage) { page++; applyFilter(); }
    }

    /**
     * In-place refresh: clears all children of the main panel and rebuilds them from the current fields.
     * The GUI stays open, so the mouse does not get reset. Runs on the client thread next tick.
     */
    private void refresh() {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            try {
                ModularPanel p = this.panel;
                if (p == null || p.getScreen() == null || !p.getScreen().isActive()) return;
                this.isAssemblyLine = currentMap != null && "assembly_line".equals(currentMap.unlocalizedName);
                int panelH = this.isAssemblyLine ? 360 : 300;
                p.size(500, panelH);
                p.removeAll();
                buildContent(p);
                p.scheduleResize();
            } catch (Throwable t) {
                GTRecipeGUI.LOGGER.error("Failed to refresh GUI", t);
            }
        });
    }

    @Override
    public ModularPanel buildUI(GuiData data, PanelSyncManager syncManager, UISettings settings) {
        this.isAssemblyLine = currentMap != null && "assembly_line".equals(currentMap.unlocalizedName);
        int panelH = this.isAssemblyLine ? 360 : 300;
        ModularPanel panel = ModularPanel.defaultPanel("gt_recipe_editor", 500, panelH);
        this.panel = panel;
        this.amountDialog = IPanelHandler.simple(panel, (parent, player) -> createAmountDialog(), true);
        buildContent(panel);
        return panel;
    }

    /** Builds all children of the main panel based on the current fields. */
    private void buildContent(ModularPanel panel) {
        // full-panel transparent click sink: prevents mouse events from passing through blank areas
        int sinkW = 500, sinkH = this.isAssemblyLine ? 360 : 300;
        panel.child(new ButtonWidget<>()
                .pos(0, 0).size(sinkW, sinkH)
                .background(IDrawable.EMPTY)
                .disableHoverBackground()
                .disableHoverThemeBackground(true)
                .onMousePressed(mb -> true));

        // ---------- left: search + paging + map list ----------
        panel.child(new ButtonWidget<>()
                .pos(8, 8).size(30, 16)
                .overlay(IKey.str("◀"))
                .onMousePressed(mb -> { if (mb == 0) { prevPage(); refresh(); return true; } return false; }));
        panel.child(new ButtonWidget<>()
                .pos(40, 8).size(30, 16)
                .overlay(IKey.str("▶"))
                .onMousePressed(mb -> { if (mb == 0) { nextPage(); refresh(); return true; } return false; }));

        StringValue searchValue = new StringValue(search);
        TextFieldWidget searchField = new TextFieldWidget()
                .pos(76, 8).size(120, 16)
                .value(searchValue)
                .autoUpdateOnChange(true)
                .setValidator(s -> { search = s == null ? "" : s; return search; });
        panel.child(searchField);
        panel.child(new ButtonWidget<>()
                .pos(200, 8).size(36, 16)
                .overlay(IKey.str("搜索"))
                .onMousePressed(mb -> { if (mb == 0) { page = 0; applyFilter(); refresh(); return true; } return false; }));

        // map list rows
        int start = page * PER_PAGE;
        int end = Math.min(filteredMaps.size(), start + PER_PAGE);
        for (int i = start; i < end; i++) {
            final int idx = i;
            int y = 32 + (i - start) * 20;
            String name = localizedMapName(filteredMaps.get(idx));
            panel.child(new ButtonWidget<>()
                    .pos(8, y).size(240, 18)
                    .background(new Rectangle().color(idx == selectedMapIndex ? 0x665555ff : 0x66333333))
                    .overlay(IKey.str(idx == selectedMapIndex ? "> " + name : "  " + name))
                    .onMousePressed(mb -> { if (mb == 0) { selectedMapIndex = idx; currentMap = filteredMaps.get(idx); refresh(); return true; } return false; }));
        }
        panel.child(new ButtonWidget<>()
                .pos(8, 240).size(240, 14)
                .overlay(IKey.dynamic(() -> "第 " + (page + 1) + "/" + Math.max(1, (filteredMaps.size() + PER_PAGE - 1) / PER_PAGE)
                        + " 页 | " + filteredMaps.size() + " 机器")));

        // ---------- right: editor ----------
        if (currentMap != null) {
            RecipeMap<?> map = currentMap;
            int rx = 260;

            int inCount = Math.max(1, Math.min(map.getMaxInputs(), 16));
            int outCount = Math.max(1, Math.min(map.getMaxOutputs(), 16));
            int finCount = Math.max(0, Math.min(map.getMaxFluidInputs(), 9));
            int foutCount = Math.max(0, Math.min(map.getMaxFluidOutputs(), 9));

            panel.child(new ButtonWidget<>().pos(rx, 6).size(230, 14)
                    .overlay(IKey.dynamic(() -> "机器: " + localizedMapName(map)
                            + " 入" + inCount + "/出" + outCount + " 液入" + finCount + "/出" + foutCount)));

            // item inputs (middle-click to set amount)
            panel.child(new ButtonWidget<>().pos(rx, 24).size(70, 12).overlay(IKey.str("物品输入(拖入)")));
            for (int i = 0; i < inCount; i++) {
                int col = i % 8, row = i / 8;
                panel.child(new AmountPhantomItemSlot(KIND_ITEM_IN, i)
                        .pos(rx + 76 + col * 20, 20 + row * 20)
                        .slot(new ModularSlot(inputHandler, i)));
            }
            // item outputs
            int outY = 20 + ((inCount + 7) / 8) * 20;
            panel.child(new ButtonWidget<>().pos(rx, outY + 4).size(70, 12).overlay(IKey.str("物品输出(拖入)")));
            for (int i = 0; i < outCount; i++) {
                int col = i % 8, row = i / 8;
                panel.child(new AmountPhantomItemSlot(KIND_ITEM_OUT, i)
                        .pos(rx + 76 + col * 20, outY + row * 20)
                        .slot(new ModularSlot(outputHandler, i)));
            }
            // fluid inputs (middle-click to set amount, scroll wheel also works)
            int fluidY = outY + ((outCount + 7) / 8) * 20 + 6;
            panel.child(new ButtonWidget<>().pos(rx, fluidY + 2).size(70, 12).overlay(IKey.str("流体输入(拖入)")));
            for (int i = 0; i < finCount; i++) {
                panel.child(new AmountFluidSlot(KIND_FLUID_IN, i)
                        .pos(rx + 76 + i * 22, fluidY)
                        .syncHandler(new FluidSlotSyncHandler(fluidInputTanks[i]).phantom(true).controlsAmount(true)));
            }
            // fluid outputs
            int foutY = fluidY + 22;
            panel.child(new ButtonWidget<>().pos(rx, foutY + 2).size(70, 12).overlay(IKey.str("流体输出(拖入)")));
            for (int i = 0; i < foutCount; i++) {
                panel.child(new AmountFluidSlot(KIND_FLUID_OUT, i)
                        .pos(rx + 76 + i * 22, foutY)
                        .syncHandler(new FluidSlotSyncHandler(fluidOutputTanks[i]).phantom(true).controlsAmount(true)));
            }

            // EU tier dropdown + EU/t, duration (+ unit toggle t/s)
            int paramY = Math.max(foutY + 22, 150);
            panel.child(buildEuTierDropdown(rx, paramY));
            panel.child(new TextFieldWidget().pos(rx + 84, paramY).size(50, 16).value(euValue));
            panel.child(new ButtonWidget<>().pos(rx + 138, paramY).size(28, 12).overlay(IKey.str("时长")));
            panel.child(new TextFieldWidget().pos(rx + 168, paramY).size(40, 16).value(durationValue));
            panel.child(new ButtonWidget<>()
                    .pos(rx + 210, paramY).size(20, 12)
                    .overlay(IKey.dynamic(() -> durationUnit == 0 ? "t" : "s"))
                    .onMousePressed(mb -> { if (mb == 0) { toggleDurationUnit(); return true; } return false; }));
            panel.child(new ButtonWidget<>().pos(rx, paramY + 18).size(50, 12).overlay(IKey.str("电路")));
            panel.child(new TextFieldWidget().pos(rx + 56, paramY + 18).size(70, 16).value(circuitValue));

            // cleanroom cycle + output language
            panel.child(new ButtonWidget<>()
                    .pos(rx + 130, paramY + 18).size(98, 16)
                    .overlay(IKey.dynamic(() -> {
                        switch (cleanroomMode) {
                            case CLEANROOM_NORMAL: return "超净间: 开";
                            case CLEANROOM_STERILE: return "超净间: 无菌";
                            default: return "超净间: 关";
                        }
                    }))
                    .onMousePressed(mb -> { if (mb == 0) { cleanroomMode = (cleanroomMode + 1) % 3; return true; } return false; }));
            panel.child(new ButtonWidget<>()
                    .pos(rx, paramY + 36).size(98, 16)
                    .overlay(IKey.dynamic(() -> groovy ? "输出: GroovyScript" : "输出: ZenScript"))
                    .onMousePressed(mb -> { if (mb == 0) { groovy = !groovy; return true; } return false; }));

            // machine-specific parameters (blast temperature / fusion start EU)
            boolean hasMachineParams = false;
            if (currentMap != null) {
                RecipeBuilder<?> rb = map.recipeBuilder();
                boolean isBlast = rb instanceof BlastRecipeBuilder;
                boolean isFusion = rb instanceof FusionRecipeBuilder;
                if (isBlast) {
                    hasMachineParams = true;
                    panel.child(new ButtonWidget<>().pos(rx, paramY + 54).size(36, 12).overlay(IKey.str("温度")));
                    panel.child(new TextFieldWidget().pos(rx + 40, paramY + 54).size(80, 16).value(temperatureValue));
                } else if (isFusion) {
                    hasMachineParams = true;
                    panel.child(new ButtonWidget<>().pos(rx, paramY + 54).size(46, 12).overlay(IKey.str("启动EU")));
                    panel.child(new TextFieldWidget().pos(rx + 50, paramY + 54).size(90, 16).value(startEuValue));
                }
            }
            // dimension row: available for every non-assembly-line machine (leave empty to skip)
            int dimRowY = paramY + 54;
            if (!this.isAssemblyLine) {
                if (hasMachineParams) dimRowY = paramY + 72;
                panel.child(new ButtonWidget<>().pos(rx, dimRowY).size(36, 12).overlay(IKey.str("维度")));
                panel.child(new TextFieldWidget().pos(rx + 40, dimRowY).size(56, 16).value(dimensionValue));
                panel.child(new ButtonWidget<>()
                        .pos(rx + 100, dimRowY).size(60, 12)
                        .overlay(IKey.dynamic(() -> dimensionBlacklistValue.getIntValue() == 1 ? "黑名单" : "仅此维"))
                        .onMousePressed(mb -> { if (mb == 0) { dimensionBlacklistValue.setIntValue(dimensionBlacklistValue.getIntValue() == 1 ? 0 : 1); return true; } return false; }));
            }

            int extraY = this.isAssemblyLine ? paramY + 92 : paramY + (hasMachineParams ? 90 : 72);
            if (this.isAssemblyLine) {
                // research type
                panel.child(new ButtonWidget<>()
                        .pos(rx + 100, paramY + 36).size(128, 16)
                        .overlay(IKey.dynamic(() -> {
                            switch (researchType) {
                                case RESEARCH_SCANNER: return "研究: 扫描仪";
                                case RESEARCH_STATION: return "研究: 研究站";
                                default: return "研究: 无";
                            }
                        }))
                        .onMousePressed(mb -> { if (mb == 0) { researchType = (researchType + 1) % 3; return true; } return false; }));
                // research item slot
                panel.child(new ButtonWidget<>().pos(rx, paramY + 56).size(70, 12).overlay(IKey.str("研究物品(拖入)")));
                panel.child(new AmountPhantomItemSlot(KIND_RESEARCH, 0)
                        .pos(rx + 76, paramY + 52)
                        .slot(new ModularSlot(researchHandler, 0)));
                // data item slot (data stick/orb/module only)
                panel.child(new ButtonWidget<>().pos(rx + 98, paramY + 56).size(70, 12).overlay(IKey.str("数据物品")));
                panel.child(new AmountPhantomItemSlot(KIND_DATA, 0)
                        .pos(rx + 174, paramY + 52)
                        .slot(new ModularSlot(dataStackHandler, 0).filter(s -> s == null || s.isEmpty() || AssemblyLineManager.isStackDataItem(s, true))));
                panel.child(new ButtonWidget<>().pos(rx, paramY + 72).size(50, 12).overlay(IKey.str("CWUt")));
                panel.child(new TextFieldWidget().pos(rx + 56, paramY + 72).size(70, 16).value(researchCWUtValue));
                panel.child(new ButtonWidget<>().pos(rx + 130, paramY + 72).size(40, 12).overlay(IKey.str("EUt")));
                panel.child(new TextFieldWidget().pos(rx + 176, paramY + 72).size(60, 16).value(researchEUtValue));
                extraY = paramY + 92;
            }

            // copy
            panel.child(new ButtonWidget<>()
                    .pos(rx, extraY).size(140, 18)
                    .overlay(IKey.str("复制代码到剪贴板"))
                    .onMousePressed(mb -> { if (mb == 0) { copyCode(map); return true; } return false; }));
        } else {
            panel.child(new ButtonWidget<>().pos(260, 40).size(200, 14)
                    .overlay(IKey.str(search.isEmpty() ? "请先点击左侧机器" : "无匹配: " + search)));
        }
    }

    /** Builds the ULV..MAX (+ custom) voltage tier dropdown that fills the EU/t field. */
    private DropdownWidget<Integer, ?> buildEuTierDropdown(int x, int y) {
        DropdownWidget<Integer, ?> dd = new DropdownWidget<>("eu_tier", Integer.class);
        dd.pos(x, y).size(80, 16)
                .value(euTierValue)
                .option(-1)
                .maxVerticalMenuSize(200)
                .optionToWidget((tier, forSelected) ->
                        IKey.str(tier < 0 ? "自定义" : GTValues.VN[tier]).asWidget());
        for (int i = 0; i < GTValues.VN.length; i++) dd.option(i);
        return dd;
    }

    /** Switches the duration unit between ticks (t) and seconds (s), converting the current value. */
    private void toggleDurationUnit() {
        try {
            int v = Integer.parseInt(durationValue.getStringValue().trim());
            if (durationUnit == 0) {
                durationUnit = 1; // tick -> second
                durationValue.setStringValue(String.valueOf(Math.max(1, v / 20)));
            } else {
                durationUnit = 0; // second -> tick
                durationValue.setStringValue(String.valueOf(Math.max(1, v * 20)));
            }
        } catch (NumberFormatException e) {
            durationUnit = durationUnit == 0 ? 1 : 0;
        }
    }

    /** Localized RecipeMap display name; falls back to the unlocalized name if no translation exists. */
    private static String localizedMapName(RecipeMap<?> map) {
        String loc = map.getLocalizedName();
        if (loc == null || loc.isEmpty() || loc.equals(map.getTranslationKey())) {
            return map.unlocalizedName;
        }
        return loc;
    }

    /** Build the shared "set amount" dialog (like AE2 craft amount / BogoSorter numeric input). */
    private ModularPanel createAmountDialog() {
        Dialog<Void> dialog = new Dialog<>("set_amount_dialog");
        dialog.setDraggable(true).setCloseOnOutOfBoundsClick(true);
        dialog.size(190, 130);
        // place near the editor area of the main panel so the mouse usually ends up inside the dialog
        if (this.panel != null) {
            dialog.pos(this.panel.getArea().x + 250, this.panel.getArea().y + 16);
        }
        // click sink covering the whole dialog: blank clicks inside are absorbed, never pass through or close the dialog
        dialog.child(new ButtonWidget<>()
                .pos(0, 0).size(190, 130)
                .background(IDrawable.EMPTY)
                .disableHoverBackground()
                .disableHoverThemeBackground(true)
                .onMousePressed(mb -> true));
        dialog.child(new ButtonWidget<>()
                .pos(10, 8).size(170, 12)
                .overlay(IKey.str("设置数量 (物品个/流体mB)")));
        dialog.child(new ButtonWidget<>().pos(10, 26).size(50, 12).overlay(IKey.str("数量")));
        dialog.child(new TextFieldWidget()
                .pos(66, 24).size(114, 16)
                .value(this.amountValue)
                .autoUpdateOnChange(true)
                .setNumbers(1, 999999999));

        // ore dict: mode toggle (item id / ore name) + auto-convert + editable field (item slots only)
        dialog.child(new ButtonWidget<>()
                .pos(10, 48).size(48, 12)
                .overlay(IKey.dynamic(() -> oreModeValue.getIntValue() == 1 ? "矿辞:开" : "矿辞:关"))
                .onMousePressed(mb -> { if (mb == 0) { oreModeValue.setIntValue(oreModeValue.getIntValue() == 1 ? 0 : 1); return true; } return false; }));
        dialog.child(new ButtonWidget<>()
                .pos(60, 48).size(40, 12)
                .overlay(IKey.str("自动矿辞"))
                .onMousePressed(mb -> { if (mb == 0) { autoOreFromSlot(); return true; } return false; }));
        dialog.child(new TextFieldWidget()
                .pos(104, 46).size(76, 16)
                .value(this.oreValue)
                .autoUpdateOnChange(true));

        // not consumable (item inputs only)
        dialog.child(new ButtonWidget<>()
                .pos(10, 70).size(80, 14)
                .overlay(IKey.dynamic(() -> notConsumableValue.getIntValue() == 1 ? "不消耗: 开" : "不消耗: 关"))
                .onMousePressed(mb -> { if (mb == 0) { notConsumableValue.setIntValue(notConsumableValue.getIntValue() == 1 ? 0 : 1); return true; } return false; }));
        // chanced output chance (item outputs only)
        dialog.child(new ButtonWidget<>().pos(96, 70).size(40, 12).overlay(IKey.str("概率‰")));
        dialog.child(new TextFieldWidget()
                .pos(140, 68).size(40, 16)
                .value(this.chanceValue)
                .autoUpdateOnChange(true)
                .setNumbers(0, 10000));

        dialog.child(new ButtonWidget<>()
                .pos(10, 100).size(170, 18)
                .overlay(IKey.str("确定"))
                .onMousePressed(mb -> { if (mb == 0) { applyAmount(); return true; } return false; }));
        return dialog;
    }

    /** Called from a slot's middle-click; remembers target then opens the amount dialog. */
    private void openAmountDialog(int kind, int index) {
        this.amountKind = kind;
        this.amountIndex = index;
        int current = 1;
        switch (kind) {
            case KIND_ITEM_IN:
                if (index >= 0 && index < inputs.size() && !inputs.get(index).isEmpty())
                    current = Math.max(1, inputs.get(index).getCount());
                break;
            case KIND_ITEM_OUT:
                if (index >= 0 && index < outputs.size() && !outputs.get(index).isEmpty())
                    current = Math.max(1, outputs.get(index).getCount());
                break;
            case KIND_FLUID_IN:
                if (index >= 0 && index < fluidInputTanks.length) {
                    FluidStack f = fluidInputTanks[index].getFluid();
                    if (f != null) current = Math.max(1, f.amount);
                }
                break;
            case KIND_FLUID_OUT:
                if (index >= 0 && index < fluidOutputTanks.length) {
                    FluidStack f = fluidOutputTanks[index].getFluid();
                    if (f != null) current = Math.max(1, f.amount);
                }
                break;
        }
        this.amountValue.setIntValue(current);
        // prefill per-slot options
        String ore = kind == KIND_ITEM_IN ? strOrEmpty(inputOre[index])
                : kind == KIND_ITEM_OUT ? strOrEmpty(outputOre[index]) : "";
        this.oreValue.setStringValue(ore);
        this.oreModeValue.setIntValue((kind == KIND_ITEM_IN || kind == KIND_ITEM_OUT) && !ore.isEmpty() ? 1 : 0);
        this.notConsumableValue.setIntValue(kind == KIND_ITEM_IN && index >= 0 && index < 16 && inputNotConsumable[index] ? 1 : 0);
        this.chanceValue.setIntValue(kind == KIND_ITEM_OUT && index >= 0 && index < 16 ? outputChance[index] : 0);
        if (this.amountDialog != null) {
            this.amountDialog.openPanel();
        }
    }

    private static String strOrEmpty(String s) {
        return s == null ? "" : s;
    }

    /** Auto-fills the ore dict field from the currently targeted item slot. */
    private void autoOreFromSlot() {
        ItemStack stack = ItemStack.EMPTY;
        if (this.amountKind == KIND_ITEM_IN && this.amountIndex >= 0 && this.amountIndex < inputs.size()) {
            stack = inputs.get(this.amountIndex);
        } else if (this.amountKind == KIND_ITEM_OUT && this.amountIndex >= 0 && this.amountIndex < outputs.size()) {
            stack = outputs.get(this.amountIndex);
        }
        if (stack.isEmpty()) return;
        java.util.Set<String> ores = OreDictUnifier.getOreDictionaryNames(stack);
        if (ores != null && !ores.isEmpty()) {
            this.oreValue.setStringValue(ores.iterator().next());
            this.oreModeValue.setIntValue(1);
        }
    }

    /** Applies the typed amount and per-slot options to the remembered target slot, then refreshes. */
    private void applyAmount() {
        int amount = Math.max(1, this.amountValue.getIntValue());
        boolean useOre = this.oreModeValue.getIntValue() == 1;
        String ore = useOre ? this.oreValue.getStringValue().trim() : "";
        switch (this.amountKind) {
            case KIND_ITEM_IN:
                if (this.amountIndex >= 0 && this.amountIndex < inputs.size() && !inputs.get(this.amountIndex).isEmpty()) {
                    ItemStack s = inputs.get(this.amountIndex).copy();
                    s.setCount(Math.min(amount, s.getMaxStackSize()));
                    inputs.set(this.amountIndex, s);
                }
                if (this.amountIndex >= 0 && this.amountIndex < 16) {
                    inputOre[this.amountIndex] = ore.isEmpty() ? null : ore;
                    inputNotConsumable[this.amountIndex] = notConsumableValue.getIntValue() == 1;
                }
                break;
            case KIND_ITEM_OUT:
                if (this.amountIndex >= 0 && this.amountIndex < outputs.size() && !outputs.get(this.amountIndex).isEmpty()) {
                    ItemStack s = outputs.get(this.amountIndex).copy();
                    s.setCount(Math.min(amount, s.getMaxStackSize()));
                    outputs.set(this.amountIndex, s);
                }
                if (this.amountIndex >= 0 && this.amountIndex < 16) {
                    outputOre[this.amountIndex] = ore.isEmpty() ? null : ore;
                    outputChance[this.amountIndex] = Math.max(0, Math.min(10000, chanceValue.getIntValue()));
                }
                break;
            case KIND_FLUID_IN:
                if (this.amountIndex >= 0 && this.amountIndex < fluidInputTanks.length) {
                    FluidTank tank = fluidInputTanks[this.amountIndex];
                    FluidStack f = tank.getFluid();
                    if (f != null) {
                        FluidStack nf = f.copy();
                        nf.amount = Math.min(amount, tank.getCapacity());
                        tank.setFluid(nf);
                    }
                }
                break;
            case KIND_FLUID_OUT:
                if (this.amountIndex >= 0 && this.amountIndex < fluidOutputTanks.length) {
                    FluidTank tank = fluidOutputTanks[this.amountIndex];
                    FluidStack f = tank.getFluid();
                    if (f != null) {
                        FluidStack nf = f.copy();
                        nf.amount = Math.min(amount, tank.getCapacity());
                        tank.setFluid(nf);
                    }
                }
                break;
        }
        if (this.amountDialog != null) {
            this.amountDialog.closePanel();
        }
        refresh();
    }

    /** PhantomItemSlot with fully local interaction (client-only GUI has no network sync handler). */
    public class AmountPhantomItemSlot extends PhantomItemSlot {
        private final int kind, index;

        public AmountPhantomItemSlot(int kind, int index) {
            this.kind = kind;
            this.index = index;
        }

        private ListHandler handler() {
            switch (kind) {
                case KIND_ITEM_IN: return inputHandler;
                case KIND_ITEM_OUT: return outputHandler;
                case KIND_RESEARCH: return researchHandler;
                case KIND_DATA: return dataStackHandler;
                default: return null;
            }
        }

        private void setLocal(ItemStack stack) {
            ListHandler h = handler();
            if (h != null) h.setStackInSlot(index, stack == null ? ItemStack.EMPTY : stack);
            refresh();
        }

        @Override
        public Interactable.Result onMousePressed(int mouseButton) {
            if (mouseButton == 2) {
                // open next tick so the current press/release sequence cannot immediately close the fresh dialog
                final int k = this.kind, i = this.index;
                Minecraft.getMinecraft().addScheduledTask(() -> openAmountDialog(k, i));
                return Interactable.Result.ACCEPT;
            }
            ItemStack cursor = Minecraft.getMinecraft().player.inventory.getItemStack();
            if (mouseButton == 0) {
                setLocal(cursor.isEmpty() ? ItemStack.EMPTY : cursor.copy());
                return Interactable.Result.ACCEPT;
            } else if (mouseButton == 1) {
                if (!cursor.isEmpty()) {
                    ItemStack one = cursor.copy();
                    one.setCount(1);
                    setLocal(one);
                } else {
                    setLocal(ItemStack.EMPTY);
                }
                return Interactable.Result.ACCEPT;
            }
            return Interactable.Result.ACCEPT;
        }

        @Override
        public boolean onMouseScroll(UpOrDown scrollDirection, int amount) {
            ListHandler h = handler();
            if (h == null) return false;
            ItemStack cur = h.getStackInSlot(index);
            if (cur.isEmpty()) return false;
            int delta = scrollDirection == UpOrDown.UP ? 1 : -1;
            if (Interactable.hasShiftDown()) delta *= 4;
            if (Interactable.hasControlDown()) delta *= 16;
            if (Interactable.hasAltDown()) delta *= 64;
            ItemStack s = cur.copy();
            s.grow(delta);
            if (s.getCount() <= 0) s = ItemStack.EMPTY;
            else s.setCount(Math.min(s.getCount(), s.getMaxStackSize()));
            h.setStackInSlot(index, s);
            refresh();
            return true;
        }

        // HEI/JEI ghost drag: write locally, never touch the (uninitialised) network sync handler
        @Override
        public void setGhostIngredient(ItemStack ingredient) {
            if (ingredient != null && !ingredient.isEmpty()) {
                setLocal(ingredient.copy());
            }
        }

        @Override
        public ItemStack castGhostIngredientIfValid(Object ingredient) {
            if (!areAncestorsEnabled()) return null;
            if (ingredient instanceof ItemStack) return ((ItemStack) ingredient).copy();
            return null;
        }
    }

    /** FluidSlot with fully local interaction (client-only GUI has no network sync handler). */
    public class AmountFluidSlot extends FluidSlot {
        private final int kind, index;

        public AmountFluidSlot(int kind, int index) {
            this.kind = kind;
            this.index = index;
        }

        private FluidTank tank() {
            if (kind == KIND_FLUID_IN && index >= 0 && index < fluidInputTanks.length) return fluidInputTanks[index];
            if (kind == KIND_FLUID_OUT && index >= 0 && index < fluidOutputTanks.length) return fluidOutputTanks[index];
            return null;
        }

        @Override
        public Interactable.Result onMousePressed(int mouseButton) {
            if (mouseButton == 2) {
                // open next tick so the current press/release sequence cannot immediately close the fresh dialog
                final int k = this.kind, i = this.index;
                Minecraft.getMinecraft().addScheduledTask(() -> openAmountDialog(k, i));
                return Interactable.Result.ACCEPT;
            }
            FluidTank tank = tank();
            if (tank == null) return Interactable.Result.ACCEPT;
            if (mouseButton == 0) {
                tank.setFluid(null);
                refresh();
            } else if (mouseButton == 1) {
                FluidStack f = tank.getFluid();
                if (f != null) {
                    FluidStack copy = f.copy();
                    copy.amount = Math.max(0, f.amount - 1000);
                    tank.setFluid(copy.amount <= 0 ? null : copy);
                    refresh();
                }
            }
            return Interactable.Result.ACCEPT;
        }

        @Override
        public boolean onMouseScroll(UpOrDown scrollDirection, int amount) {
            FluidTank tank = tank();
            if (tank == null || tank.getFluid() == null) return false;
            int delta = scrollDirection == UpOrDown.UP ? 1000 : -1000;
            if (Interactable.hasShiftDown()) delta *= 10;
            if (Interactable.hasControlDown()) delta *= 100;
            if (Interactable.hasAltDown()) delta *= 1000;
            FluidStack copy = tank.getFluid().copy();
            copy.amount = Math.max(0, Math.min(tank.getCapacity(), copy.amount + delta));
            tank.setFluid(copy.amount <= 0 ? null : copy);
            refresh();
            return true;
        }

        // HEI/JEI fluid ghost drag: write locally, never touch the (uninitialised) network sync handler
        @Override
        public void setGhostIngredient(FluidStack ingredient) {
            if (ingredient == null || ingredient.amount <= 0) return;
            FluidTank tank = tank();
            if (tank == null) return;
            FluidStack copy = ingredient.copy();
            copy.amount = Math.min(copy.amount, tank.getCapacity());
            tank.setFluid(copy);
            refresh();
        }

        @Override
        public FluidStack castGhostIngredientIfValid(Object ingredient) {
            if (!areAncestorsEnabled()) return null;
            if (ingredient instanceof FluidStack) return ((FluidStack) ingredient).copy();
            return null;
        }
    }

    private void copyCode(RecipeMap<?> map) {
        List<ItemStack> ins = new ArrayList<>();
        List<String> insOre = new ArrayList<>();
        List<Boolean> insNotConsumable = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            if (!inputs.get(i).isEmpty()) {
                ins.add(inputs.get(i));
                insOre.add(inputOre[i]);
                insNotConsumable.add(inputNotConsumable[i]);
            }
        }
        List<ItemStack> outs = new ArrayList<>();
        List<Integer> outsChance = new ArrayList<>();
        for (int i = 0; i < outputs.size(); i++) {
            if (!outputs.get(i).isEmpty()) {
                outs.add(outputs.get(i));
                outsChance.add(outputChance[i]);
            }
        }
        List<FluidTank> fin = new ArrayList<>();
        for (FluidTank t : fluidInputTanks) if (t != null) fin.add(t);
        List<FluidTank> fout = new ArrayList<>();
        for (FluidTank t : fluidOutputTanks) if (t != null) fout.add(t);

        String cleanroom = cleanroomMode == CLEANROOM_NORMAL ? "cleanroom"
                : cleanroomMode == CLEANROOM_STERILE ? "sterile_cleanroom" : "";
        int rType = (isAssemblyLine && researchType != RESEARCH_NONE && !researchStack.get(0).isEmpty())
                ? researchType : RESEARCH_NONE;
        ItemStack rStack = researchStack.get(0);

        // convert duration seconds -> ticks if needed (1 s = 20 t)
        String dur = durationValue.getStringValue();
        try {
            int d = Integer.parseInt(dur.trim());
            if (durationUnit == 1) d = Math.max(1, d * 20);
            dur = String.valueOf(d);
        } catch (NumberFormatException ignored) {}
        // machine-specific params, only for the matching machine type
        RecipeBuilder<?> rb = map.recipeBuilder();
        String tempText = rb instanceof BlastRecipeBuilder ? temperatureValue.getStringValue() : "";
        String startText = rb instanceof FusionRecipeBuilder ? startEuValue.getStringValue() : "";
        // dimension works on any machine (empty = not restricted)
        String dim = dimensionValue.getStringValue().trim();

        String code = CodeGenerator.generateFromTanks(map, ins, outs,
                insOre, insNotConsumable, outsChance,
                fin, fout,
                euValue.getStringValue(), dur, circuitValue.getStringValue(),
                groovy, cleanroom, rType, rStack, dataStackList.get(0),
                researchCWUtValue.getStringValue(), researchEUtValue.getStringValue(),
                tempText, startText, dim, dimensionBlacklistValue.getIntValue() == 1);
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(code), null);
            GTRecipeGUI.LOGGER.info("Copied recipe code:\n{}", code);
        } catch (Exception e) {
            GTRecipeGUI.LOGGER.error("Clipboard failed", e);
        }
    }

    /** IItemHandlerModifiable adapter over NonNullList<ItemStack>. */
    public static class ListHandler implements IItemHandlerModifiable {
        private final NonNullList<ItemStack> list;

        public ListHandler(NonNullList<ItemStack> list) {
            this.list = list;
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            list.set(slot, stack == null ? ItemStack.EMPTY : stack);
        }

        @Override
        public int getSlots() {
            return list.size();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return list.get(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            if (!simulate) list.set(slot, stack.copy());
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack s = list.get(slot);
            if (s.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            ItemStack out = s.copy();
            out.setCount(Math.min(amount, s.getCount()));
            if (!simulate) {
                s.shrink(out.getCount());
                if (s.getCount() <= 0) list.set(slot, ItemStack.EMPTY);
            }
            return out;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }
    }
}
