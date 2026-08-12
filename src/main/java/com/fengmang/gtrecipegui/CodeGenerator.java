package com.fengmang.gtrecipegui;

import gregtech.api.recipes.RecipeMap;
import gregtech.integration.RecipeCompatUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates recipe code (ZenScript/CraftTweaker or GroovyScript) from the GUI state.
 */
public class CodeGenerator {

    // research types
    public static final int RESEARCH_NONE = 0;
    public static final int RESEARCH_SCANNER = 1;
    public static final int RESEARCH_STATION = 2;

    /**
     * GuiRecipeEditor variant: fluid inputs/outputs come as FluidTank arrays (JEI-dragged).
     *
     * @param inputOres           parallel to the filtered inputs; an element may be an ore dict name
     *                            (used instead of the concrete item) or null/empty (use the item)
     * @param inputNotConsumable  parallel to the filtered inputs; true marks the input as notConsumable
     * @param outputChances       parallel to the filtered outputs; 0 = normal output, >0 = chanced output
     *                            (GT chance is per-mille, 10000 = 100%), tier boost 0
     * @param groovy              true to generate GroovyScript code, false for ZenScript
     * @param cleanroom           "", "cleanroom" or "sterile_cleanroom"
     * @param researchType        RESEARCH_NONE / RESEARCH_SCANNER / RESEARCH_STATION
     * @param researchStack       research item (assembly line)
     * @param dataStack           data item (assembly line; must be an IDataItem, e.g. data stick/orb/module)
     * @param researchCWUtText    CWUt for station research (Groovy only)
     * @param researchEUtText     research EU/t (Groovy only)
     */
    public static String generateFromTanks(RecipeMap<?> map,
                                           List<ItemStack> inputs,
                                           List<ItemStack> outputs,
                                           List<String> inputOres,
                                           List<Boolean> inputNotConsumable,
                                           List<Integer> outputChances,
                                           List<FluidTank> fluidInputTanks,
                                           List<FluidTank> fluidOutputTanks,
                                           String euText,
                                           String durationText,
                                           String circuitText,
                                           boolean groovy,
                                           String cleanroom,
                                           int researchType,
                                           ItemStack researchStack,
                                           ItemStack dataStack,
                                           String researchCWUtText,
                                           String researchEUtText,
                                           String temperatureText,
                                           String startEuText,
                                           String dimensionText,
                                           boolean dimensionBlacklist) {
        StringBuilder sb = new StringBuilder();
        if (groovy) {
            sb.append("mods.gregtech.").append(map.unlocalizedName).append(".recipeBuilder()");
        } else {
            sb.append("<recipemap:").append(map.unlocalizedName).append(">.recipeBuilder()");
        }

        List<ItemStack> ins = new ArrayList<>();
        for (ItemStack s : inputs) if (!s.isEmpty()) ins.add(s);
        List<ItemStack> outs = new ArrayList<>();
        for (ItemStack s : outputs) if (!s.isEmpty()) outs.add(s);

        // ---------- item inputs (ore + notConsumable supported) ----------
        if (!ins.isEmpty()) {
            List<String> inputParts = new ArrayList<>();
            List<String> notConsumableParts = new ArrayList<>();
            for (int i = 0; i < ins.size(); i++) {
                String ore = inputOres != null && i < inputOres.size() ? inputOres.get(i) : null;
                boolean nc = inputNotConsumable != null && i < inputNotConsumable.size()
                        && Boolean.TRUE.equals(inputNotConsumable.get(i));
                String ing;
                if (ore != null && !ore.isEmpty()) {
                    ing = groovy ? "ore('" + ore + "')" : "<ore:" + ore + ">";
                } else {
                    ing = groovy ? itemToGrS(ins.get(i)) : itemToCT(ins.get(i));
                }
                if (nc) {
                    notConsumableParts.add(ing);
                } else {
                    inputParts.add(ing);
                }
            }
            if (!inputParts.isEmpty()) {
                sb.append(" .inputs([");
                for (int i = 0; i < inputParts.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(inputParts.get(i));
                }
                sb.append("])");
            }
            for (String nc : notConsumableParts) {
                sb.append(" .notConsumable(").append(nc).append(")");
            }
        }

        // ---------- item outputs (chanced output supported) ----------
        if (!outs.isEmpty()) {
            List<String> outputParts = new ArrayList<>();
            List<String> chancedParts = new ArrayList<>();
            for (int i = 0; i < outs.size(); i++) {
                int chance = outputChances != null && i < outputChances.size() ? outputChances.get(i) : 0;
                String item = groovy ? itemToGrS(outs.get(i)) : itemToCT(outs.get(i));
                if (chance > 0) {
                    // chanced output uses the concrete item (ore not supported by GT's chancedOutput)
                    int count = outs.get(i).getCount();
                    String stack = stripCount(item, count);
                    chancedParts.add(stack + ", " + chance + ", 0");
                } else {
                    outputParts.add(item);
                }
            }
            if (!outputParts.isEmpty()) {
                sb.append(" .outputs([");
                for (int i = 0; i < outputParts.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(outputParts.get(i));
                }
                sb.append("])");
            }
            for (String c : chancedParts) {
                sb.append(" .chancedOutput(").append(c).append(")");
            }
        }

        List<FluidStack> fin = new ArrayList<>();
        for (FluidTank t : fluidInputTanks) if (t.getFluid() != null) fin.add(t.getFluid());
        List<FluidStack> fout = new ArrayList<>();
        for (FluidTank t : fluidOutputTanks) if (t.getFluid() != null) fout.add(t.getFluid());

        if (!fin.isEmpty()) {
            sb.append(" .fluidInputs(");
            for (int i = 0; i < fin.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(groovy ? fluidToGrS(fin.get(i)) : fluidToCT(fin.get(i)));
            }
            sb.append(")");
        }
        if (!fout.isEmpty()) {
            sb.append(" .fluidOutputs(");
            for (int i = 0; i < fout.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(groovy ? fluidToGrS(fout.get(i)) : fluidToCT(fout.get(i)));
            }
            sb.append(")");
        }

        appendParams(sb, euText, durationText, circuitText, groovy);

        // cleanroom
        if (!cleanroom.isEmpty()) {
            if (groovy) {
                sb.append(" .property('cleanroom', '").append(cleanroom).append("')");
            } else {
                sb.append(" .property(\"cleanroom\", \"").append(cleanroom).append("\")");
            }
        }

        // machine-specific parameters (blast temperature / fusion start EU / gas collector dimension)
        if (!temperatureText.trim().isEmpty()) {
            try {
                int t = Integer.parseInt(temperatureText.trim());
                if (groovy) {
                    sb.append(" .blastFurnaceTemp(").append(t).append(")");
                } else {
                    sb.append(" .property(\"temperature\", ").append(t).append(")");
                }
            } catch (NumberFormatException ignored) {}
        }
        if (!startEuText.trim().isEmpty()) {
            try {
                long e = Long.parseLong(startEuText.trim());
                if (groovy) {
                    sb.append(" .EUToStart(").append(e).append(")");
                } else {
                    sb.append(" .property(\"eu_to_start\", ").append(e).append(")");
                }
            } catch (NumberFormatException ignored) {}
        }
        if (!dimensionText.trim().isEmpty()) {
            try {
                int d = Integer.parseInt(dimensionText.trim());
                if (groovy) {
                    sb.append(" .dimension(").append(d).append(", ").append(dimensionBlacklist).append(")");
                } else {
                    sb.append(" // 维度仅 GroovyScript 支持 (CT 无 dimension()), 请切到 GrS 输出");
                }
            } catch (NumberFormatException ignored) {}
        }

        // assembly line research
        if (researchType != RESEARCH_NONE && researchStack != null && !researchStack.isEmpty()) {
            if (groovy) {
                if (researchType == RESEARCH_STATION) {
                    sb.append(" .stationResearch { it.researchStack(").append(itemToGrS(researchStack)).append(")");
                    if (dataStack != null && !dataStack.isEmpty()) {
                        sb.append(".dataStack(").append(itemToGrS(dataStack)).append(")");
                    }
                    try {
                        sb.append(".CWUt(").append(Integer.parseInt(researchCWUtText.trim())).append(")");
                    } catch (NumberFormatException ignored) {}
                    try {
                        sb.append(".EUt(").append(Long.parseLong(researchEUtText.trim())).append(")");
                    } catch (NumberFormatException ignored) {}
                    sb.append(" }");
                } else {
                    sb.append(" .scannerResearch { it.researchStack(").append(itemToGrS(researchStack)).append(")");
                    if (dataStack != null && !dataStack.isEmpty()) {
                        sb.append(".dataStack(").append(itemToGrS(dataStack)).append(")");
                    }
                    try {
                        sb.append(".EUt(").append(Long.parseLong(researchEUtText.trim())).append(")");
                    } catch (NumberFormatException ignored) {}
                    sb.append(" }");
                }
            } else {
                sb.append(" .property(\"research\", ").append(itemToCT(researchStack)).append(")");
            }
        }

        if (groovy) {
            sb.append(".buildAndRegister()");
        } else {
            sb.append(" .buildAndRegister();");
        }
        return sb.toString();
    }

    /** Removes a " * N" count suffix so the item can be used inside chancedOutput(stack, chance, boost). */
    private static String stripCount(String itemCode, int count) {
        String suffix = count > 1 ? " * " + count : "";
        if (!suffix.isEmpty() && itemCode.endsWith(suffix)) {
            return itemCode.substring(0, itemCode.length() - suffix.length());
        }
        return itemCode;
    }

    /** Backwards-compatible wrapper (ZenScript only, no cleanroom/research/ore/notConsumable/chance). */
    public static String generateFromTanks(RecipeMap<?> map,
                                           List<ItemStack> inputs,
                                           List<ItemStack> outputs,
                                           List<FluidTank> fluidInputTanks,
                                           List<FluidTank> fluidOutputTanks,
                                           String euText,
                                           String durationText,
                                           String circuitText) {
        return generateFromTanks(map, inputs, outputs, null, null, null,
                fluidInputTanks, fluidOutputTanks,
                euText, durationText, circuitText, false, "", RESEARCH_NONE, ItemStack.EMPTY, ItemStack.EMPTY, "", "",
                "", "", "", false);
    }

    /**
     * Vanilla-GUI variant: fluid inputs/outputs come as text strings ("1000xwater,500xlava").
     */
    public static String generateVanilla(RecipeMap<?> map,
                                         NonNullList<ItemStack> inputs,
                                         NonNullList<ItemStack> outputs,
                                         String fluidInputText,
                                         String fluidOutputText,
                                         String euText,
                                         String durationText,
                                         String circuitText) {
        StringBuilder sb = new StringBuilder();
        sb.append("<recipemap:").append(map.unlocalizedName).append(">.recipeBuilder()");

        List<ItemStack> ins = new ArrayList<>();
        for (ItemStack s : inputs) if (!s.isEmpty()) ins.add(s);
        List<ItemStack> outs = new ArrayList<>();
        for (ItemStack s : outputs) if (!s.isEmpty()) outs.add(s);

        if (!ins.isEmpty()) {
            sb.append(" .inputs([");
            for (int i = 0; i < ins.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(itemToCT(ins.get(i)));
            }
            sb.append("])");
        }
        if (!outs.isEmpty()) {
            sb.append(" .outputs([");
            for (int i = 0; i < outs.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(itemToCT(outs.get(i)));
            }
            sb.append("])");
        }

        List<String> fin = parseFluids(fluidInputText);
        if (!fin.isEmpty()) {
            sb.append(" .fluidInputs([");
            for (int i = 0; i < fin.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(fin.get(i));
            }
            sb.append("])");
        }
        List<String> fout = parseFluids(fluidOutputText);
        if (!fout.isEmpty()) {
            sb.append(" .fluidOutputs([");
            for (int i = 0; i < fout.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(fout.get(i));
            }
            sb.append("])");
        }

        appendParams(sb, euText, durationText, circuitText, false);
        return sb.toString();
    }

    /** ModularUI variant (kept for reference; not used by the vanilla GUI). */
    public static String generate(RecipeMap<?> map,
                                  NonNullList<ItemStack> inputs,
                                  NonNullList<ItemStack> outputs,
                                  FluidTank[] fluidInputTanks,
                                  FluidTank[] fluidOutputTanks,
                                  String euText,
                                  String durationText,
                                  String circuitText) {
        StringBuilder sb = new StringBuilder();
        sb.append("<recipemap:").append(map.unlocalizedName).append(">.recipeBuilder()");

        List<ItemStack> ins = new ArrayList<>();
        for (ItemStack s : inputs) if (!s.isEmpty()) ins.add(s);
        List<ItemStack> outs = new ArrayList<>();
        for (ItemStack s : outputs) if (!s.isEmpty()) outs.add(s);

        if (!ins.isEmpty()) {
            sb.append(" .inputs([");
            for (int i = 0; i < ins.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(itemToCT(ins.get(i)));
            }
            sb.append("])");
        }
        if (!outs.isEmpty()) {
            sb.append(" .outputs([");
            for (int i = 0; i < outs.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(itemToCT(outs.get(i)));
            }
            sb.append("])");
        }

        List<FluidStack> fin = new ArrayList<>();
        for (FluidTank t : fluidInputTanks) if (t.getFluid() != null) fin.add(t.getFluid());
        List<FluidStack> fout = new ArrayList<>();
        for (FluidTank t : fluidOutputTanks) if (t.getFluid() != null) fout.add(t.getFluid());

        if (!fin.isEmpty()) {
            sb.append(" .fluidInputs([");
            for (int i = 0; i < fin.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(fluidToCT(fin.get(i)));
            }
            sb.append("])");
        }
        if (!fout.isEmpty()) {
            sb.append(" .fluidOutputs([");
            for (int i = 0; i < fout.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(fluidToCT(fout.get(i)));
            }
            sb.append("])");
        }

        appendParams(sb, euText, durationText, circuitText, false);
        return sb.toString();
    }

    private static void appendParams(StringBuilder sb, String euText, String durationText, String circuitText, boolean groovy) {
        try {
            sb.append(" .EUt(").append(Long.parseLong(euText.trim())).append(")");
        } catch (NumberFormatException ignored) {}
        try {
            sb.append(" .duration(").append(Integer.parseInt(durationText.trim())).append(")");
        } catch (NumberFormatException ignored) {}
        String circuit = circuitText.trim();
        if (!circuit.isEmpty()) {
            try {
                sb.append(" .circuit(").append(Integer.parseInt(circuit)).append(")");
            } catch (NumberFormatException ignored) {}
        }
    }

    private static String itemToCT(ItemStack stack) {
        String reg = stack.getItem().getRegistryName().toString();
        int meta = stack.getMetadata();
        String ref = "<" + reg + (meta > 0 ? ":" + meta : "") + ">";
        int count = stack.getCount();
        return count > 1 ? ref + " * " + count : ref;
    }

    /** GroovyScript item: metaitem('...') if GT meta item, else item('mod:name'[, meta]). */
    private static String itemToGrS(ItemStack stack) {
        String metaId = RecipeCompatUtil.getMetaItemId(stack);
        String ref;
        if (metaId != null) {
            ref = "metaitem('" + metaId + "')";
        } else {
            String reg = stack.getItem().getRegistryName().toString();
            int meta = stack.getMetadata();
            ref = meta > 0 ? "item('" + reg + "', " + meta + ")" : "item('" + reg + "')";
        }
        int count = stack.getCount();
        return count > 1 ? ref + " * " + count : ref;
    }

    private static String fluidToCT(FluidStack stack) {
        String name = stack.getFluid().getName();
        int amount = stack.amount;
        return "<liquid:" + name + "> * " + amount;
    }

    private static String fluidToGrS(FluidStack stack) {
        String name = stack.getFluid().getName();
        int amount = stack.amount;
        return "fluid('" + name + "') * " + amount;
    }

    /** Parse "1000xwater, 500xlava" into CT liquid strings. */
    private static List<String> parseFluids(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) return out;
        for (String part : text.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            String[] kv = p.split("x");
            if (kv.length == 2) {
                String amount = kv[0].trim();
                String name = kv[1].trim();
                if (!amount.isEmpty() && !name.isEmpty()) {
                    out.add("<liquid:" + name + "> * " + amount);
                }
            } else if (kv.length == 1) {
                out.add("<liquid:" + p + ">");
            }
        }
        return out;
    }
}
