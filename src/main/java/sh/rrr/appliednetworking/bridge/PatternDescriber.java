package sh.rrr.appliednetworking.bridge;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.crafting.pattern.AESmithingTablePattern;
import appeng.crafting.pattern.AEStonecuttingPattern;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns encoded patterns into Lua tables. */
public final class PatternDescriber {
    private PatternDescriber() {
    }

    /**
     * Describe an encoded pattern: {@code {type, inputs, outputs, primaryOutput, ...}}. Returns null for anything that
     * is not an encoded pattern; returns {@code {valid = false}} for an encoded pattern that cannot be decoded (for
     * example one whose recipe no longer exists).
     */
    @Nullable
    public static Map<String, Object> describe(ItemStack stack, Level level) {
        if (stack.isEmpty() || !PatternDetailsHelper.isEncodedPattern(stack)) return null;
        var details = PatternDetailsHelper.decodePattern(stack, level);
        Map<String, Object> result = new HashMap<>();
        result.put("item", StackSpecs.describe(stack));
        if (details == null) {
            result.put("valid", false);
            return result;
        }
        result.put("valid", true);
        describeInto(details, result);
        return result;
    }

    public static void describeInto(IPatternDetails details, Map<String, Object> result) {
        result.put("type", typeOf(details));

        List<Map<String, Object>> inputs = new ArrayList<>();
        for (var input : details.getInputs()) {
            var possible = input.getPossibleInputs();
            if (possible.length == 0) continue;
            var first = possible[0];
            var described = StackSpecs.describe(first.what(), first.amount() * input.getMultiplier());
            if (possible.length > 1) {
                List<Map<String, Object>> alternatives = new ArrayList<>();
                for (var alternative : possible) alternatives.add(StackSpecs.describe(alternative.what(), alternative.amount() * input.getMultiplier()));
                described.put("alternatives", alternatives);
            }
            inputs.add(described);
        }
        result.put("inputs", inputs);

        List<Map<String, Object>> outputs = new ArrayList<>();
        for (var output : details.getOutputs()) outputs.add(StackSpecs.describe(output));
        result.put("outputs", outputs);
        result.put("primaryOutput", StackSpecs.describe(details.getPrimaryOutput()));

        switch (details) {
            case AECraftingPattern crafting -> {
                result.put("substitutes", crafting.canSubstitute());
                result.put("fluidSubstitutes", crafting.canSubstituteFluids());
                result.put("grid", sparse(crafting.getSparseInputs()));
            }
            case AEProcessingPattern processing -> {
                result.put("sparseInputs", sparse(processing.getSparseInputs()));
                result.put("sparseOutputs", sparse(processing.getSparseOutputs()));
            }
            case AEStonecuttingPattern stonecutting -> result.put("substitutes", stonecutting.canSubstitute());
            case AESmithingTablePattern smithing -> result.put("substitutes", smithing.canSubstitute());
            default -> {
            }
        }
    }

    /** A list with holes, as a Lua table keyed by slot number. */
    private static Map<Integer, Object> sparse(List<GenericStack> stacks) {
        Map<Integer, Object> result = new HashMap<>();
        for (int i = 0; i < stacks.size(); i++) {
            var stack = stacks.get(i);
            if (stack != null) result.put(i + 1, StackSpecs.describe(stack));
        }
        return result;
    }

    private static String typeOf(IPatternDetails details) {
        return switch (details) {
            case AECraftingPattern ignored -> "crafting";
            case AEProcessingPattern ignored -> "processing";
            case AEStonecuttingPattern ignored -> "stonecutting";
            case AESmithingTablePattern ignored -> "smithing";
            default -> "other";
        };
    }
}
