package sh.rrr.appliednetworking.bridge;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEItems;
import appeng.crafting.pattern.AEProcessingPattern;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Encodes patterns the way AE2's Pattern Encoding Terminal does, from a description given by a computer. The encoded
 * pattern is written onto a blank pattern taken from an inventory.
 */
public final class PatternEncoder {
    private PatternEncoder() {
    }

    public static ItemStack processing(IComputerAccess computer, Map<?, ?> args) throws LuaException {
        List<GenericStack> inputs = StackSpecs.parseList(computer, args.get("inputs"), AEProcessingPattern.MAX_INPUT_SLOTS, "inputs");
        List<GenericStack> outputs = StackSpecs.parseList(computer, args.get("outputs"), AEProcessingPattern.MAX_OUTPUT_SLOTS, "outputs");
        if (inputs.stream().noneMatch(Objects::nonNull)) throw new LuaException("A processing pattern needs at least one input");
        if (outputs.isEmpty() || outputs.getFirst() == null) throw new LuaException("A processing pattern needs a first (primary) output");
        return PatternDetailsHelper.encodeProcessingPattern(inputs, outputs);
    }

    public static ItemStack crafting(IComputerAccess computer, Level level, Map<?, ?> args) throws LuaException {
        Object grid = args.get("grid");
        if (!(grid instanceof Map<?, ?> table)) throw new LuaException("grid: expected a table, got " + StackSpecs.typeName(grid));

        var items = NonNullList.withSize(9, ItemStack.EMPTY);
        for (var entry : table.entrySet()) {
            int index = StackSpecs.index(entry.getKey(), 9, "grid");
            items.set(index - 1, StackSpecs.parseItem(computer, entry.getValue(), "grid " + index).toStack());
        }
        if (items.stream().allMatch(ItemStack::isEmpty)) throw new LuaException("A crafting pattern needs at least one ingredient");

        var input = CraftingInput.of(3, 3, items);
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
            .orElseThrow(() -> new LuaException("No crafting recipe matches this grid"));
        var output = recipe.value().assemble(input, level.registryAccess());
        if (output.isEmpty()) throw new LuaException("The crafting recipe " + recipe.id() + " has no output");

        return PatternDetailsHelper.encodeCraftingPattern(
            recipe, items.toArray(new ItemStack[0]), output,
            optBoolean(args, "substitutes"), optBoolean(args, "fluidSubstitutes")
        );
    }

    public static ItemStack stonecutting(IComputerAccess computer, Level level, Map<?, ?> args) throws LuaException {
        AEItemKey input = StackSpecs.parseItem(computer, args.get("input"), "input");
        AEItemKey wanted = StackSpecs.parseItem(computer, args.get("output"), "output");

        var recipeInput = new SingleRecipeInput(input.toStack());
        for (var recipe : level.getRecipeManager().getRecipesFor(RecipeType.STONECUTTING, recipeInput, level)) {
            var output = recipe.value().assemble(recipeInput, level.registryAccess());
            if (!output.isEmpty() && wanted.matches(output)) {
                return PatternDetailsHelper.encodeStonecuttingPattern(recipe, input, AEItemKey.of(output), optBoolean(args, "substitutes"));
            }
        }
        throw new LuaException("No stonecutting recipe turns " + input.getId() + " into " + wanted.getId());
    }

    public static ItemStack smithing(IComputerAccess computer, Level level, Map<?, ?> args) throws LuaException {
        AEItemKey template = StackSpecs.parseItem(computer, args.get("template"), "template");
        AEItemKey base = StackSpecs.parseItem(computer, args.get("base"), "base");
        AEItemKey addition = StackSpecs.parseItem(computer, args.get("addition"), "addition");

        var input = new SmithingRecipeInput(template.toStack(), base.toStack(), addition.toStack());
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level)
            .orElseThrow(() -> new LuaException("No smithing recipe matches this template, base and addition"));
        var output = recipe.value().assemble(input, level.registryAccess());
        if (output.isEmpty()) throw new LuaException("The smithing recipe " + recipe.id() + " has no output");
        return PatternDetailsHelper.encodeSmithingTablePattern(recipe, template, base, addition, AEItemKey.of(output), optBoolean(args, "substitutes"));
    }

    /**
     * Swap one blank pattern from {@code source} for the given encoded pattern, which goes into {@code destination}
     * (the same inventory by default). Nothing changes if either step is impossible.
     *
     * @return the 1-based slot of {@code destination} the encoded pattern went into.
     */
    public static int writeToBlank(IComputerAccess computer, Level level, BlockPos pos, Map<?, ?> args, ItemStack encoded) throws LuaException {
        String sourceName = requireString(args, "source");
        Object destinationArg = args.get("destination");
        if (destinationArg != null && !(destinationArg instanceof String)) throw new LuaException("'destination' must be a string");
        String destinationName = destinationArg == null ? sourceName : (String) destinationArg;

        IItemHandler source = Inventories.get(computer, sourceName);
        IItemHandler destination = Inventories.get(computer, destinationName);
        int destinationSlot = -1;
        Object slotArg = args.get("destinationSlot");
        if (slotArg != null) {
            if (!(slotArg instanceof Number n) || n.doubleValue() != Math.floor(n.doubleValue())) {
                throw new LuaException("'destinationSlot' must be a whole number");
            }
            destinationSlot = Inventories.slot(destination, n.intValue(), "destinationSlot");
        }

        int blankSlot = findBlankPattern(source);
        if (blankSlot < 0) throw new LuaException("No blank patterns in '" + sourceName + "'");

        ItemStack blank = source.extractItem(blankSlot, 1, false);
        if (blank.isEmpty()) throw new LuaException("Could not take a blank pattern from '" + sourceName + "'");

        int inserted = Inventories.insertWhole(destination, encoded, destinationSlot);
        if (inserted < 0) {
            // Put the blank pattern back where it came from.
            var rest = source.insertItem(blankSlot, blank, false);
            if (!rest.isEmpty() && Inventories.insertWhole(source, rest, -1) < 0) {
                // The source changed under us; don't let the blank pattern vanish.
                Inventories.dropAt(level, pos, rest);
            }
            throw new LuaException("No room for the encoded pattern in '" + destinationName + "'");
        }
        return inserted + 1;
    }

    private static int findBlankPattern(IItemHandler inventory) {
        for (int i = 0; i < inventory.getSlots(); i++) {
            var stack = inventory.getStackInSlot(i);
            if (AEItems.BLANK_PATTERN.is(stack) && !inventory.extractItem(i, 1, true).isEmpty()) return i;
        }
        return -1;
    }

    private static String requireString(Map<?, ?> args, String key) throws LuaException {
        if (args.get(key) instanceof String s) return s;
        throw new LuaException("'" + key + "' must be a string");
    }

    private static boolean optBoolean(Map<?, ?> args, String key) throws LuaException {
        Object value = args.get(key);
        if (value == null) return false;
        if (value instanceof Boolean b) return b;
        throw new LuaException("'" + key + "' must be a boolean");
    }
}
