package sh.rrr.appliednetworking.bridge;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.inventories.InternalInventory;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code me_pattern_bridge} peripheral. See the README for the full Lua API.
 * <p>
 * Inventories are named the same way as for {@code inventory.pushItems}: they must be peripherals the computer can
 * see. Every method runs on the server thread.
 */
public class PatternBridgePeripheral implements IPeripheral {
    public static final String TYPE = "me_pattern_bridge";

    private final PatternBridgeLogic logic;
    private final Set<IComputerAccess> computers = ConcurrentHashMap.newKeySet();

    public PatternBridgePeripheral(PatternBridgeLogic logic) {
        this.logic = logic;
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof PatternBridgePeripheral o && o.logic == logic;
    }

    @Override
    public void attach(IComputerAccess computer) {
        computers.add(computer);
    }

    @Override
    public void detach(IComputerAccess computer) {
        computers.remove(computer);
    }

    /** Computers this bridge is currently attached to. */
    public Set<IComputerAccess> getComputers() {
        return Collections.unmodifiableSet(computers);
    }

    private Level level() throws LuaException {
        var level = logic.getHost().getHostLevel();
        if (level == null) throw new LuaException("Pattern bridge is not in a world");
        return level;
    }

    // ---- Status ----

    /** Whether the bridge is powered and has a channel. Managing pattern providers needs this; encoding does not. */
    @LuaFunction(mainThread = true)
    public final boolean isConnected() {
        return logic.isConnected();
    }

    // ---- Encoding ----

    @LuaFunction(mainThread = true)
    public final MethodResult encodeProcessingPattern(IComputerAccess computer, Map<?, ?> args) throws LuaException {
        return finishEncoding(computer, args, PatternEncoder.processing(computer, args));
    }

    @LuaFunction(mainThread = true)
    public final MethodResult encodeCraftingPattern(IComputerAccess computer, Map<?, ?> args) throws LuaException {
        return finishEncoding(computer, args, PatternEncoder.crafting(computer, level(), args));
    }

    @LuaFunction(mainThread = true)
    public final MethodResult encodeStonecuttingPattern(IComputerAccess computer, Map<?, ?> args) throws LuaException {
        return finishEncoding(computer, args, PatternEncoder.stonecutting(computer, level(), args));
    }

    @LuaFunction(mainThread = true)
    public final MethodResult encodeSmithingPattern(IComputerAccess computer, Map<?, ?> args) throws LuaException {
        return finishEncoding(computer, args, PatternEncoder.smithing(computer, level(), args));
    }

    private MethodResult finishEncoding(IComputerAccess computer, Map<?, ?> args, ItemStack encoded) throws LuaException {
        var description = PatternDescriber.describe(encoded, level());
        int slot = PatternEncoder.writeToBlank(computer, level(), logic.getHost().getHostPos(), args, encoded);
        return MethodResult.of(slot, description);
    }

    /** Describe the encoded pattern in a slot of an inventory, or return nil if there is none. */
    @LuaFunction(mainThread = true)
    public final @Nullable Map<String, Object> decodePattern(IComputerAccess computer, String inventory, int slot) throws LuaException {
        var handler = Inventories.get(computer, inventory);
        return PatternDescriber.describe(handler.getStackInSlot(Inventories.slot(handler, slot, "Slot")), level());
    }

    // ---- Pattern providers ----

    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getPatternProviders() throws LuaException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var provider : PatternProviders.list(logic.getActiveGrid())) result.add(provider.describe());
        return result;
    }

    /** The patterns in a provider, as a table keyed by slot. */
    @LuaFunction(mainThread = true)
    public final Map<Integer, Map<String, Object>> getPatterns(String providerId) throws LuaException {
        var provider = PatternProviders.find(logic.getActiveGrid(), providerId);
        var inventory = provider.container().getTerminalPatternInventory();
        Map<Integer, Map<String, Object>> result = new HashMap<>();
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            var description = PatternDescriber.describe(stack, provider.level());
            if (description == null) {
                description = new HashMap<>();
                description.put("item", StackSpecs.describe(stack));
                description.put("valid", false);
            }
            description.put("slot", i + 1);
            result.put(i + 1, description);
        }
        return result;
    }

    /** Move an encoded pattern from an inventory into a provider. Returns the provider slot it went into. */
    @LuaFunction(mainThread = true)
    public final int insertPattern(IComputerAccess computer, String providerId, String inventory, int slot, Optional<Integer> providerSlot) throws LuaException {
        var provider = PatternProviders.find(logic.getActiveGrid(), providerId);
        var patterns = provider.container().getTerminalPatternInventory();
        var source = Inventories.get(computer, inventory);
        int sourceSlot = Inventories.slot(source, slot, "Slot");

        var stack = source.extractItem(sourceSlot, 1, true);
        if (stack.isEmpty()) throw new LuaException("Slot " + slot + " of '" + inventory + "' is empty");
        if (!PatternDetailsHelper.isEncodedPattern(stack)) throw new LuaException("Slot " + slot + " of '" + inventory + "' is not an encoded pattern");

        int target = freeSlot(patterns, stack, providerSlot, providerId);
        stack = source.extractItem(sourceSlot, 1, false);
        var rest = patterns.insertItem(target, stack, false);
        if (!rest.isEmpty()) {
            putBack(source.insertItem(sourceSlot, rest, false));
            throw new LuaException("Pattern provider '" + providerId + "' refused the pattern");
        }
        return target + 1;
    }

    /** Move a pattern out of a provider into an inventory. Returns the inventory slot it went into. */
    @LuaFunction(mainThread = true)
    public final int extractPattern(IComputerAccess computer, String providerId, int providerSlot, String inventory, Optional<Integer> slot) throws LuaException {
        var provider = PatternProviders.find(logic.getActiveGrid(), providerId);
        var patterns = provider.container().getTerminalPatternInventory();
        int from = providerSlot(patterns, providerSlot);
        var destination = Inventories.get(computer, inventory);
        int to = slot.isPresent() ? Inventories.slot(destination, slot.get(), "Slot") : -1;

        var stack = patterns.getStackInSlot(from);
        if (stack.isEmpty()) throw new LuaException("Slot " + providerSlot + " of pattern provider '" + providerId + "' is empty");
        var single = stack.copyWithCount(1);
        int inserted = Inventories.insertWhole(destination, single, to);
        if (inserted < 0) throw new LuaException("No room for the pattern in '" + inventory + "'");
        patterns.extractItem(from, 1, false);
        return inserted + 1;
    }

    /** Move a pattern from one provider to another (or to another slot of the same one). Returns the target slot. */
    @LuaFunction(mainThread = true)
    public final int movePattern(String fromProviderId, int fromSlot, String toProviderId, Optional<Integer> toSlot) throws LuaException {
        var grid = logic.getActiveGrid();
        var from = PatternProviders.find(grid, fromProviderId).container().getTerminalPatternInventory();
        var to = PatternProviders.find(grid, toProviderId).container().getTerminalPatternInventory();
        int fromIndex = providerSlot(from, fromSlot);

        var stack = from.getStackInSlot(fromIndex);
        if (stack.isEmpty()) throw new LuaException("Slot " + fromSlot + " of pattern provider '" + fromProviderId + "' is empty");
        if (from == to && toSlot.isPresent() && toSlot.get() == fromSlot) return fromSlot;

        var single = stack.copyWithCount(1);
        int target = freeSlot(to, single, toSlot, toProviderId);
        var extracted = from.extractItem(fromIndex, 1, false);
        var rest = to.insertItem(target, extracted, false);
        if (!rest.isEmpty()) {
            putBack(from.insertItem(fromIndex, rest, false));
            throw new LuaException("Pattern provider '" + toProviderId + "' refused the pattern");
        }
        return target + 1;
    }

    /** Drop whatever could not be put back where it came from, rather than lose it. */
    private void putBack(ItemStack rest) throws LuaException {
        Inventories.dropAt(level(), logic.getHost().getHostPos(), rest);
    }

    private static int providerSlot(InternalInventory patterns, int slot) throws LuaException {
        if (slot < 1 || slot > patterns.size()) throw new LuaException("Provider slot out of range (" + slot + ")");
        return slot - 1;
    }

    /** An empty slot of a provider that takes the pattern: the requested one, or the first. */
    private static int freeSlot(InternalInventory patterns, ItemStack pattern, Optional<Integer> requested, String providerId) throws LuaException {
        var single = pattern.copyWithCount(1);
        if (requested.isPresent()) {
            int slot = providerSlot(patterns, requested.get());
            if (!patterns.getStackInSlot(slot).isEmpty()) {
                throw new LuaException("Slot " + requested.get() + " of pattern provider '" + providerId + "' is not empty");
            }
            if (!patterns.insertItem(slot, single, true).isEmpty()) {
                throw new LuaException("Pattern provider '" + providerId + "' does not accept this pattern");
            }
            return slot;
        }
        for (int i = 0; i < patterns.size(); i++) {
            if (patterns.getStackInSlot(i).isEmpty() && patterns.insertItem(i, single, true).isEmpty()) return i;
        }
        throw new LuaException("Pattern provider '" + providerId + "' is full");
    }

    // ---- Virtual pattern provider ----

    /** This bridge's own id, for {@code insertPattern} and friends: it holds patterns like a pattern provider. */
    @LuaFunction(mainThread = true)
    public final String getProviderId() throws LuaException {
        var grid = logic.getActiveGrid();
        for (var provider : PatternProviders.list(grid)) {
            if (provider.container() == logic.getHost()) return provider.id();
        }
        throw new LuaException("Pattern bridge is not on the network yet");
    }

    @LuaFunction(mainThread = true)
    public final int getPriority() {
        return logic.getVirtualProvider().getPriority();
    }

    @LuaFunction(mainThread = true)
    public final void setPriority(int priority) {
        logic.getVirtualProvider().setPriority(priority);
    }

    /** How many unfinished jobs the bridge takes before it tells AE2 it is busy. */
    @LuaFunction(mainThread = true)
    public final int getMaxJobs() {
        return logic.getVirtualProvider().getMaxJobs();
    }

    @LuaFunction(mainThread = true)
    public final void setMaxJobs(int maxJobs) throws LuaException {
        logic.getVirtualProvider().setMaxJobs(maxJobs);
    }

    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getJobs() {
        return logic.getVirtualProvider().describeJobs();
    }

    @LuaFunction(mainThread = true)
    public final @Nullable Map<String, Object> getJob(long id) {
        return logic.getVirtualProvider().describeJob(id);
    }

    /** Move a job's inputs into an inventory (items) and/or tank (fluids). Returns the stacks moved. */
    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> exportInputs(IComputerAccess computer, long id, String target) throws LuaException {
        var storage = Inventories.getStorage(computer, target);
        return logic.getVirtualProvider().exportInputs(id, storage.items(), storage.fluids());
    }

    /** Mark a job done. Its inputs must all have been exported. */
    @LuaFunction(mainThread = true)
    public final void finishJob(long id) throws LuaException {
        logic.getVirtualProvider().finishJob(id);
    }

    /** Return a job's remaining inputs to the ME network and forget the job. */
    @LuaFunction(mainThread = true)
    public final void cancelJob(long id) throws LuaException {
        logic.getVirtualProvider().cancelJob(id);
    }

    /**
     * Move items (from every slot, or just {@code slot}) and fluids from an inventory or tank into the ME network.
     * Crafting results that a crafting CPU is waiting for go to that CPU. Returns the stacks moved.
     */
    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> importToNetwork(IComputerAccess computer, String source, Optional<Integer> slot) throws LuaException {
        var storage = Inventories.getStorage(computer, source);
        int index = -1;
        if (slot.isPresent()) {
            if (storage.items() == null) throw new LuaException("'" + source + "' has no slots");
            index = Inventories.slot(storage.items(), slot.get(), "Slot");
        }
        return logic.getVirtualProvider().importToNetwork(storage.items(), index, storage.fluids());
    }
}
