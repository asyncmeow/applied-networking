package sh.rrr.appliednetworking.bridge;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.StorageHelper;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.NotAttachedException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes the pattern bridge a pattern provider that computers serve.
 * <p>
 * The bridge holds patterns like a pattern provider. When AE2 pushes one of them, the bridge does not send the inputs
 * anywhere: it keeps them in a <em>job</em> and queues a {@code me_craft_request} event on every attached computer.
 * The computer then exports the inputs to an inventory, has them processed, puts the results back into the ME
 * network (any route works: AE2 hands inserted items to waiting crafting CPUs first), and finishes the job.
 */
public class VirtualProvider implements ICraftingProvider, InternalInventoryHost {
    private static final Logger LOG = LoggerFactory.getLogger(VirtualProvider.class);

    public static final int PATTERN_SLOTS = 36;
    public static final int DEFAULT_MAX_JOBS = 16;
    public static final String EVENT = "me_craft_request";

    private final PatternBridgeLogic logic;
    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final AppEngInternalInventory patternInventory = new AppEngInternalInventory(this, PATTERN_SLOTS, 1);
    private final List<IPatternDetails> patterns = new ArrayList<>();
    private final LinkedHashMap<Long, Job> jobs = new LinkedHashMap<>();
    private long nextJobId = 1;
    private int priority;
    private int maxJobs = DEFAULT_MAX_JOBS;

    /** A pushed pattern the computer has not finished yet, with the inputs it still holds. */
    public static final class Job {
        final long id;
        final AEItemKey definition;
        final long requestedAt;
        final LinkedHashMap<AEKey, Long> inputs;
        @Nullable IPatternDetails details;

        Job(long id, AEItemKey definition, @Nullable IPatternDetails details, LinkedHashMap<AEKey, Long> inputs, long requestedAt) {
            this.id = id;
            this.definition = definition;
            this.details = details;
            this.inputs = inputs;
            this.requestedAt = requestedAt;
        }

        public long id() {
            return id;
        }
    }

    VirtualProvider(PatternBridgeLogic logic, IManagedGridNode mainNode) {
        this.logic = logic;
        this.mainNode = mainNode;
        this.actionSource = IActionSource.ofMachine(mainNode::getNode);
    }

    public InternalInventory getPatternInventory() {
        return patternInventory;
    }

    // ---- ICraftingProvider ----

    @Override
    public List<IPatternDetails> getAvailablePatterns() {
        return patterns;
    }

    @Override
    public int getPatternPriority() {
        return priority;
    }

    @Override
    public boolean isBusy() {
        return logic.getPeripheral().getComputers().isEmpty() || jobs.size() >= maxJobs;
    }

    @Override
    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputHolder) {
        if (!mainNode.isActive() || isBusy() || !patterns.contains(details)) return false;

        var inputs = new LinkedHashMap<AEKey, Long>();
        details.pushInputsToExternalInventory(inputHolder, (what, amount) -> inputs.merge(what, amount, Long::sum));
        var level = logic.getHost().getHostLevel();
        var job = new Job(nextJobId++, details.getDefinition(), details, inputs, level == null ? 0 : level.getGameTime());
        jobs.put(job.id, job);
        logic.getHost().saveChanges();

        notifyComputers(job);
        return true;
    }

    /**
     * Queue the job's event once on each computer. A computer that sees the bridge under several names (directly and
     * through a modem, say) gets it once. Nothing here may throw: the job is already stored, and this runs inside
     * AE2's crafting CPU tick.
     */
    private void notifyComputers(Job job) {
        Map<String, Object> description;
        try {
            description = describe(job);
        } catch (RuntimeException e) {
            LOG.error("Could not describe pattern bridge job {}", job.id, e);
            return;
        }
        Set<Integer> notified = new HashSet<>();
        for (var computer : logic.getPeripheral().getComputers()) {
            try {
                if (!notified.add(computer.getID())) continue;
                computer.queueEvent(EVENT, computer.getAttachmentName(), job.id, description);
            } catch (NotAttachedException e) {
                // The computer detached while we were going through the list; it will see the job in getJobs().
            }
        }
    }

    // ---- Patterns ----

    public void updatePatterns() {
        patterns.clear();
        var level = logic.getHost().getHostLevel();
        if (level != null) {
            for (var stack : patternInventory) {
                var details = PatternDetailsHelper.decodePattern(stack, level);
                if (details != null) patterns.add(details);
            }
        }
        ICraftingProvider.requestUpdate(mainNode);
    }

    @Override
    public void saveChangedInventory(AppEngInternalInventory inv) {
        logic.getHost().saveChanges();
    }

    @Override
    public void onChangeInventory(AppEngInternalInventory inv, int slot) {
        updatePatterns();
    }

    @Override
    public boolean isClientSide() {
        var level = logic.getHost().getHostLevel();
        return level == null || level.isClientSide();
    }

    // ---- Settings ----

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
        logic.getHost().saveChanges();
        ICraftingProvider.requestUpdate(mainNode);
    }

    public int getMaxJobs() {
        return maxJobs;
    }

    public void setMaxJobs(int maxJobs) throws LuaException {
        if (maxJobs < 1) throw new LuaException("The job limit must be at least 1");
        this.maxJobs = maxJobs;
        logic.getHost().saveChanges();
    }

    // ---- Jobs ----

    public List<Map<String, Object>> describeJobs() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var job : jobs.values()) result.add(describe(job));
        return result;
    }

    @Nullable
    public Map<String, Object> describeJob(long id) {
        var job = jobs.get(id);
        return job == null ? null : describe(job);
    }

    private Map<String, Object> describe(Job job) {
        Map<String, Object> result = new HashMap<>();
        result.put("id", job.id);
        result.put("requestedAt", job.requestedAt);
        result.put("inputs", describeStacks(job.inputs));
        var details = details(job);
        if (details != null) {
            Map<String, Object> pattern = new HashMap<>();
            PatternDescriber.describeInto(details, pattern);
            result.put("pattern", pattern);
            List<Map<String, Object>> outputs = new ArrayList<>();
            for (var output : details.getOutputs()) outputs.add(StackSpecs.describe(output));
            result.put("outputs", outputs);
        }
        return result;
    }

    @Nullable
    private IPatternDetails details(Job job) {
        if (job.details == null) {
            var level = logic.getHost().getHostLevel();
            if (level != null) job.details = PatternDetailsHelper.decodePattern(job.definition, level);
        }
        return job.details;
    }

    private Job job(long id) throws LuaException {
        var job = jobs.get(id);
        if (job == null) throw new LuaException("No job " + id);
        return job;
    }

    /**
     * Move a job's inputs into an inventory and/or tank. Items go to {@code items}, fluids to {@code fluids}; what
     * does not fit stays in the job.
     *
     * @return the stacks that were moved.
     */
    public List<Map<String, Object>> exportInputs(long id, @Nullable IItemHandler items, @Nullable IFluidHandler fluids) throws LuaException {
        var job = job(id);
        var moved = new LinkedHashMap<AEKey, Long>();
        for (var entry : job.inputs.entrySet()) {
            var key = entry.getKey();
            long remaining = entry.getValue();
            if (key instanceof AEItemKey item && items != null) {
                while (remaining > 0) {
                    var stack = item.toStack((int) Math.min(remaining, item.getMaxStackSize()));
                    var rest = ItemHandlerHelper.insertItemStacked(items, stack, false);
                    int done = stack.getCount() - rest.getCount();
                    if (done <= 0) break;
                    remaining -= done;
                    moved.merge(key, (long) done, Long::sum);
                }
            } else if (key instanceof AEFluidKey fluid && fluids != null) {
                int done = fluids.fill(fluid.toStack((int) Math.min(remaining, Integer.MAX_VALUE)), IFluidHandler.FluidAction.EXECUTE);
                if (done > 0) {
                    remaining -= done;
                    moved.merge(key, (long) done, Long::sum);
                }
            }
            entry.setValue(remaining);
        }
        job.inputs.values().removeIf(amount -> amount <= 0);
        logic.getHost().saveChanges();
        return describeStacks(moved);
    }

    /** Forget a job whose inputs have all been exported. */
    public void finishJob(long id) throws LuaException {
        var job = job(id);
        if (!job.inputs.isEmpty()) {
            throw new LuaException("Job " + id + " still holds inputs; export them first, or cancel the job to return them to the network");
        }
        jobs.remove(id);
        logic.getHost().saveChanges();
    }

    /**
     * Return a job's remaining inputs to ME storage and forget it. If some do not fit, they stay in the job and this
     * fails.
     */
    public void cancelJob(long id) throws LuaException {
        var job = job(id);
        var grid = logic.getActiveGrid();
        var storage = grid.getStorageService().getInventory();
        var energy = grid.getEnergyService();
        for (var entry : job.inputs.entrySet()) {
            long inserted = StorageHelper.poweredInsert(energy, storage, entry.getKey(), entry.getValue(), actionSource, Actionable.MODULATE);
            entry.setValue(entry.getValue() - inserted);
        }
        job.inputs.values().removeIf(amount -> amount <= 0);
        logic.getHost().saveChanges();
        if (!job.inputs.isEmpty()) throw new LuaException("The network has no room for all of job " + id + "'s inputs");
        jobs.remove(id);
        logic.getHost().saveChanges();
    }

    /**
     * Move items (from every slot, or one) and fluids (when no slot is given) from an inventory/tank into ME storage.
     *
     * @return the stacks that were moved.
     */
    public List<Map<String, Object>> importToNetwork(@Nullable IItemHandler items, int slot, @Nullable IFluidHandler fluids) throws LuaException {
        var grid = logic.getActiveGrid();
        var storage = grid.getStorageService().getInventory();
        var energy = grid.getEnergyService();
        var moved = new LinkedHashMap<AEKey, Long>();

        if (items != null) {
            int from = slot >= 0 ? slot : 0;
            int to = slot >= 0 ? slot + 1 : items.getSlots();
            for (int i = from; i < to; i++) {
                var available = items.extractItem(i, Integer.MAX_VALUE, true);
                if (available.isEmpty()) continue;
                var key = AEItemKey.of(available);
                long fits = StorageHelper.poweredInsert(energy, storage, key, available.getCount(), actionSource, Actionable.SIMULATE);
                if (fits <= 0) continue;
                var extracted = items.extractItem(i, (int) fits, false);
                if (extracted.isEmpty()) continue;
                long inserted = StorageHelper.poweredInsert(energy, storage, key, extracted.getCount(), actionSource, Actionable.MODULATE);
                if (inserted < extracted.getCount()) {
                    // Should not happen after the simulation; put the rest back rather than lose it.
                    var rest = extracted.copyWithCount((int) (extracted.getCount() - inserted));
                    rest = items.insertItem(i, rest, false);
                    if (!rest.isEmpty()) rest = ItemHandlerHelper.insertItemStacked(items, rest, false);
                    var level = logic.getHost().getHostLevel();
                    if (!rest.isEmpty() && level != null) Inventories.dropAt(level, logic.getHost().getHostPos(), rest);
                }
                if (inserted > 0) moved.merge(key, inserted, Long::sum);
            }
        }

        if (fluids != null && slot < 0) {
            for (int tank = 0; tank < fluids.getTanks(); tank++) {
                var available = fluids.getFluidInTank(tank);
                if (available.isEmpty()) continue;
                var key = AEFluidKey.of(available);
                long fits = StorageHelper.poweredInsert(energy, storage, key, available.getAmount(), actionSource, Actionable.SIMULATE);
                if (fits <= 0) continue;
                var drained = fluids.drain(available.copyWithAmount((int) Math.min(fits, Integer.MAX_VALUE)), IFluidHandler.FluidAction.EXECUTE);
                if (drained.isEmpty()) continue;
                long inserted = StorageHelper.poweredInsert(energy, storage, key, drained.getAmount(), actionSource, Actionable.MODULATE);
                if (inserted < drained.getAmount()) {
                    fluids.fill(drained.copyWithAmount((int) (drained.getAmount() - inserted)), IFluidHandler.FluidAction.EXECUTE);
                }
                if (inserted > 0) moved.merge(key, inserted, Long::sum);
            }
        }
        return describeStacks(moved);
    }

    private static List<Map<String, Object>> describeStacks(Map<AEKey, Long> stacks) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var entry : stacks.entrySet()) result.add(StackSpecs.describe(entry.getKey(), entry.getValue()));
        return result;
    }

    public int getJobCount() {
        return jobs.size();
    }

    // ---- Saving and dropping ----

    public void writeToNBT(CompoundTag tag, HolderLookup.Provider registries) {
        patternInventory.writeToNBT(tag, "patterns", registries);
        tag.putInt("priority", priority);
        tag.putInt("maxJobs", maxJobs);
        tag.putLong("nextJobId", nextJobId);
        var jobList = new ListTag();
        for (var job : jobs.values()) {
            var jobTag = new CompoundTag();
            jobTag.putLong("id", job.id);
            jobTag.putLong("requestedAt", job.requestedAt);
            jobTag.put("pattern", job.definition.toTagGeneric(registries));
            var inputs = new ListTag();
            for (var input : job.inputs.entrySet()) inputs.add(GenericStack.writeTag(registries, new GenericStack(input.getKey(), input.getValue())));
            jobTag.put("inputs", inputs);
            jobList.add(jobTag);
        }
        tag.put("jobs", jobList);
    }

    public void readFromNBT(CompoundTag tag, HolderLookup.Provider registries) {
        // AE2 only writes the inventory when it has something in it, and only reads the slots it finds.
        for (int i = 0; i < patternInventory.size(); i++) patternInventory.setItemDirect(i, ItemStack.EMPTY);
        patternInventory.readFromNBT(tag, "patterns", registries);
        priority = tag.getInt("priority");
        maxJobs = tag.contains("maxJobs") ? Math.max(1, tag.getInt("maxJobs")) : DEFAULT_MAX_JOBS;
        nextJobId = Math.max(1, tag.getLong("nextJobId"));
        jobs.clear();
        for (var element : tag.getList("jobs", Tag.TAG_COMPOUND)) {
            var jobTag = (CompoundTag) element;
            if (!(AEKey.fromTagGeneric(registries, jobTag.getCompound("pattern")) instanceof AEItemKey definition)) {
                LOG.warn("Dropping pattern bridge job with an unreadable pattern: {}", jobTag);
                continue;
            }
            var inputs = new LinkedHashMap<AEKey, Long>();
            for (var inputElement : jobTag.getList("inputs", Tag.TAG_COMPOUND)) {
                var stack = GenericStack.readTag(registries, (CompoundTag) inputElement);
                if (stack != null) inputs.merge(stack.what(), stack.amount(), Long::sum);
            }
            long id = jobTag.getLong("id");
            jobs.put(id, new Job(id, definition, null, inputs, jobTag.getLong("requestedAt")));
            nextJobId = Math.max(nextJobId, id + 1);
        }
        // Loading into a bridge that is already in a world (not the usual case): refresh what AE2 sees.
        if (logic.getHost().getHostLevel() != null && !isClientSide()) updatePatterns();
    }

    /** Patterns and buffered item inputs drop when the bridge is broken. Buffered fluids are lost. */
    public void addDrops(List<ItemStack> drops) {
        for (var stack : patternInventory) drops.add(stack.copy());
        for (var job : jobs.values()) {
            for (var input : job.inputs.entrySet()) {
                if (input.getKey() instanceof AEItemKey item) {
                    long amount = input.getValue();
                    while (amount > 0) {
                        int count = (int) Math.min(amount, item.getMaxStackSize());
                        drops.add(item.toStack(count));
                        amount -= count;
                    }
                }
            }
        }
    }

    public void clearContent() {
        patternInventory.clear();
        jobs.clear();
    }
}
