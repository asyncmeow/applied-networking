package sh.rrr.appliednetworking.gametest;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.util.AEColor;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.me.helpers.BaseActionSource;
import appeng.me.helpers.MachineSource;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.WorkMonitor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import sh.rrr.appliednetworking.AppliedNetworking;
import sh.rrr.appliednetworking.ModBlocks;
import sh.rrr.appliednetworking.ModItems;
import sh.rrr.appliednetworking.block.PatternBridgeBlockEntity;
import sh.rrr.appliednetworking.bridge.VirtualProvider;
import sh.rrr.appliednetworking.part.PatternBridgePart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@GameTestHolder(AppliedNetworking.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VirtualProviderTest {
    /**
     * A real AE2 crafting job served by Lua. Computer at (0,1,1) with chests above and below; east of it a cable bus
     * with the bridge part facing the computer, then a creative energy cell (with a 1k crafting storage on top, which
     * is a crafting CPU) and an ME drive with a 1k item cell. See {@code lua/virtual.lua}.
     */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 6000)
    public static void servesCraftingJobs(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        var bus = helper.absolutePos(new BlockPos(1, 1, 1));
        PartHelper.setPart(level, bus, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        PatternBridgePart bridge = PartHelper.setPart(level, bus, Direction.WEST, player, ModItems.CABLE_PATTERN_BRIDGE.get());
        helper.assertTrue(bridge != null, "Failed to place the bridge");
        helper.setBlock(new BlockPos(2, 1, 1), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(new BlockPos(2, 2, 1), AEBlocks.CRAFTING_STORAGE_1K.block());
        helper.setBlock(new BlockPos(3, 1, 1), AEBlocks.DRIVE.block());
        DriveBlockEntity drive = helper.getBlockEntity(new BlockPos(3, 1, 1));
        drive.getInternalInventory().insertItem(0, AEItems.ITEM_CELL_1K.stack(), false);

        var top = chest(helper, new BlockPos(0, 2, 1));
        chest(helper, new BlockPos(0, 0, 1));
        top.setItem(0, AEItems.BLANK_PATTERN.stack(4));
        top.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        for (int slot = 2; slot <= 4; slot++) top.setItem(slot, new ItemStack(Items.STONE));

        var computer = LuaComputer.start(helper, new BlockPos(0, 1, 1), "virtual.lua");
        var stone = AEItemKey.of(Items.STONE);
        var cobblestone = AEItemKey.of(Items.COBBLESTONE);
        Future<ICraftingPlan>[] plan = new Future[1];

        helper.startSequence()
            .thenWaitUntil(() -> computer.assertSignalled("ready.txt"))
            .thenWaitUntil(() -> {
                var grid = bridge.getMainNode().getGrid();
                helper.assertTrue(grid.getCraftingService().isCraftable(stone), "Stone not craftable yet");
                helper.assertTrue(!grid.getCraftingService().getCpus().isEmpty(), "No crafting CPU yet");
                var src = new MachineSource(grid::getPivot);
                ICraftingSimulationRequester requester = () -> src;
                plan[0] = grid.getCraftingService().beginCraftingCalculation(level, requester, stone, 4, CalculationStrategy.REPORT_MISSING_ITEMS);
            })
            .thenWaitUntil(() -> {
                ICraftingPlan result;
                try {
                    result = plan[0].get(0, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    throw new GameTestAssertException("Crafting plan not ready");
                } catch (InterruptedException | ExecutionException e) {
                    throw new GameTestAssertException("Crafting plan failed: " + e);
                }
                helper.assertFalse(result.simulation(), "Crafting plan is missing items: " + result.missingItems());
                var submitted = bridge.getMainNode().getGrid().getCraftingService().submitJob(result, null, null, true, new BaseActionSource());
                helper.assertTrue(submitted.successful(), "Could not submit the job: " + submitted.errorCode());
            })
            .thenWaitUntil(computer::assertFinished)
            .thenWaitUntil(() -> {
                computer.assertPassed();
                var grid = bridge.getMainNode().getGrid();
                var stored = grid.getStorageService().getInventory().getAvailableStacks();
                helper.assertTrue(stored.get(stone) == 3, "Network should hold the 3 stone made, holds " + stored.get(stone));
                helper.assertTrue(stored.get(cobblestone) == 1, "Network should hold the cancelled job's cobblestone, holds " + stored.get(cobblestone));
                // The crafting CPU still waits for the cancelled job's stone; cancel it in AE2 too.
                for (var cpu : grid.getCraftingService().getCpus()) {
                    if (cpu.isBusy()) cpu.cancelJob();
                }
            })
            .thenSucceed();
    }

    /** Without a computer attached, the bridge tells AE2 it is busy and refuses jobs. */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 200)
    public static void busyWithoutComputer(GameTestHelper helper) {
        var bridge = placePoweredBridge(helper, new BlockPos(1, 1, 1));
        var provider = bridge.getBridgeLogic().getVirtualProvider();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(bridge.getBridgeLogic().isConnected(), "Bridge not connected"))
            .thenExecute(() -> {
                addPattern(provider);
                helper.assertTrue(provider.isBusy(), "Busy without a computer");
                helper.assertFalse(push(provider, 1), "Pushed without a computer");

                var computer = new FakeComputer("left");
                bridge.getPeripheral().attach(computer);
                helper.assertFalse(provider.isBusy(), "Not busy with a computer");
                bridge.getPeripheral().detach(computer);
                helper.assertTrue(provider.isBusy(), "Busy again once the computer is gone");
            })
            .thenSucceed();
    }

    /** Jobs and their events, the job limit, saving and loading, and drops. */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 200)
    public static void persistsJobs(GameTestHelper helper) {
        var bridge = placePoweredBridge(helper, new BlockPos(1, 1, 1));
        var provider = bridge.getBridgeLogic().getVirtualProvider();
        var computer = new FakeComputer("top");
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(bridge.getBridgeLogic().isConnected(), "Bridge not connected"))
            .thenExecute(() -> {
                bridge.getPeripheral().attach(computer);
                // The same computer seeing the bridge under a second name (through a modem, say): one event only.
                var sameComputer = new FakeComputer("remote_bridge_0");
                bridge.getPeripheral().attach(sameComputer);
                addPattern(provider);
                helper.assertTrue(provider.getAvailablePatterns().size() == 1, "Pattern not picked up");

                helper.assertTrue(push(provider, 2), "First push refused");
                helper.assertTrue(computer.events.size() + sameComputer.events.size() == 1,
                    "Expected one event in total, got " + (computer.events.size() + sameComputer.events.size()));
                var event = (computer.events.isEmpty() ? sameComputer : computer).events.getFirst();
                bridge.getPeripheral().detach(sameComputer);
                helper.assertTrue(VirtualProvider.EVENT.equals(event[0]) && ("top".equals(event[1]) || "remote_bridge_0".equals(event[1])) && Long.valueOf(1).equals(event[2]), "Bad event " + List.of(event));
                var job = (Map<?, ?>) event[3];
                var inputs = (List<?>) job.get("inputs");
                var input = (Map<?, ?>) inputs.getFirst();
                helper.assertTrue("minecraft:cobblestone".equals(input.get("name")) && Long.valueOf(2).equals(input.get("count")), "Bad job inputs " + inputs);

                try {
                    provider.setMaxJobs(1);
                } catch (Exception e) {
                    throw new GameTestAssertException(e.toString());
                }
                provider.setPriority(7);
                helper.assertTrue(provider.isBusy(), "Busy at the job limit");
                helper.assertFalse(push(provider, 1), "Pushed past the job limit");

                List<ItemStack> drops = new ArrayList<>();
                bridge.addAdditionalDrops(helper.getLevel(), bridge.getBlockPos(), drops);
                helper.assertTrue(drops.stream().anyMatch(PatternDetailsHelper::isEncodedPattern), "Pattern not dropped: " + drops);
                helper.assertTrue(drops.stream().anyMatch(s -> s.is(Items.COBBLESTONE) && s.getCount() == 2), "Job inputs not dropped: " + drops);

                var tag = bridge.saveWithoutMetadata(helper.getLevel().registryAccess());
                var copy = placePoweredBridge(helper, new BlockPos(3, 1, 1));
                copy.loadCustomOnly(tag, helper.getLevel().registryAccess());
                var copyProvider = copy.getBridgeLogic().getVirtualProvider();
                helper.assertTrue(copyProvider.getJobCount() == 1, "Job not loaded");
                helper.assertTrue(copyProvider.getMaxJobs() == 1 && copyProvider.getPriority() == 7, "Settings not loaded");
                var loadedInputs = (List<?>) copyProvider.describeJob(1).get("inputs");
                helper.assertTrue(((Map<?, ?>) loadedInputs.getFirst()).get("count").equals(2L), "Job inputs not loaded: " + loadedInputs);
                helper.assertTrue(PatternDetailsHelper.isEncodedPattern(copyProvider.getPatternInventory().getStackInSlot(0)), "Pattern not loaded");
                helper.assertTrue(copyProvider.describeJob(1).get("pattern") != null, "Loaded job cannot decode its pattern");
                helper.assertTrue(copyProvider.getAvailablePatterns().size() == 1, "Loaded patterns not offered to AE2");

                // Loading data without patterns into a live bridge clears the old ones.
                var empty = new PatternBridgeBlockEntity(copy.getBlockPos(), copy.getBlockState()).saveWithoutMetadata(helper.getLevel().registryAccess());
                copy.loadCustomOnly(empty, helper.getLevel().registryAccess());
                helper.assertTrue(copyProvider.getPatternInventory().isEmpty(), "Stale patterns after loading");
                helper.assertTrue(copyProvider.getAvailablePatterns().isEmpty(), "Stale patterns offered to AE2");
            })
            .thenSucceed();
    }

    /** Exporting and importing fluids and items, finishing and cancelling, against a network with storage. */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 200)
    public static void movesFluidsAndItems(GameTestHelper helper) {
        var bridge = placePoweredBridge(helper, new BlockPos(1, 1, 1));
        // Next to the energy cell above the bridge.
        helper.setBlock(new BlockPos(2, 2, 1), AEBlocks.DRIVE.block());
        DriveBlockEntity drive = helper.getBlockEntity(new BlockPos(2, 2, 1));
        drive.getInternalInventory().insertItem(0, AEItems.ITEM_CELL_1K.stack(), false);
        drive.getInternalInventory().insertItem(1, AEItems.FLUID_CELL_1K.stack(), false);
        var provider = bridge.getBridgeLogic().getVirtualProvider();
        var water = AEFluidKey.of(Fluids.WATER);
        var cobblestone = AEItemKey.of(Items.COBBLESTONE);

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(bridge.getBridgeLogic().isConnected(), "Bridge not connected"))
            .thenWaitUntil(() -> {
                // The drive's cells join the network's storage a little after the drive joins the grid.
                var storage = bridge.getMainNode().getGrid().getStorageService().getInventory();
                var src = new BaseActionSource();
                helper.assertTrue(storage.insert(cobblestone, 1, Actionable.SIMULATE, src) == 1, "No item storage yet; drive cells: "
                    + drive.getInternalInventory().getStackInSlot(0) + ", " + drive.getInternalInventory().getStackInSlot(1));
                helper.assertTrue(storage.insert(water, 1, Actionable.SIMULATE, src) == 1, "No fluid storage yet; accepts " + storage.insert(water, 1000, Actionable.SIMULATE, src));
            })
            .thenExecute(() -> {
                bridge.getPeripheral().attach(new FakeComputer("top"));
                var pattern = PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(cobblestone, 1), new GenericStack(water, 1000)),
                    List.of(new GenericStack(AEItemKey.of(Items.STONE), 1)));
                provider.getPatternInventory().insertItem(0, pattern, false);
                var details = provider.getAvailablePatterns().getFirst();
                var inputs = new KeyCounter();
                inputs.add(cobblestone, 1);
                inputs.add(water, 1000);
                helper.assertTrue(provider.pushPattern(details, new KeyCounter[] {inputs}), "Push refused");

                // Half the water fits in the first tank; the rest stays in the job.
                var items = new ItemStackHandler(9);
                var tank = new FluidTank(500);
                var moved = call(() -> provider.exportInputs(1, items, tank));
                helper.assertTrue(moved.size() == 2, "Expected cobblestone and water to move, moved " + moved);
                helper.assertTrue(items.getStackInSlot(0).is(Items.COBBLESTONE), "Cobblestone not exported");
                helper.assertTrue(tank.getFluidAmount() == 500, "Tank should hold 500 mB, holds " + tank.getFluidAmount());
                var remaining = (List<?>) provider.describeJob(1).get("inputs");
                helper.assertTrue(remaining.size() == 1 && ((Map<?, ?>) remaining.getFirst()).get("amount").equals(500L), "Job should still hold 500 mB: " + remaining);
                expectError(() -> provider.finishJob(1), "still holds inputs");

                // Items only: the water cannot go anywhere.
                call(() -> provider.exportInputs(1, new ItemStackHandler(1), null));
                helper.assertTrue(((List<?>) provider.describeJob(1).get("inputs")).size() == 1, "Water should still be in the job");

                var tank2 = new FluidTank(1000);
                call(() -> provider.exportInputs(1, null, tank2));
                helper.assertTrue(tank2.getFluidAmount() == 500, "Second tank should hold 500 mB");
                call(() -> {
                    provider.finishJob(1);
                    return null;
                });
                helper.assertTrue(provider.getJobCount() == 0, "Job not finished");

                // Back into the network: fluids from tanks, items from slots.
                var importedFluid = call(() -> provider.importToNetwork(null, -1, tank));
                helper.assertTrue(importedFluid.size() == 1 && tank.isEmpty(), "Water not imported: " + importedFluid);
                var importedItems = call(() -> provider.importToNetwork(items, 0, null));
                helper.assertTrue(importedItems.size() == 1 && items.getStackInSlot(0).isEmpty(), "Cobblestone not imported: " + importedItems);
                var stored = bridge.getMainNode().getGrid().getStorageService().getInventory().getAvailableStacks();
                helper.assertTrue(stored.get(water) == 500 && stored.get(cobblestone) == 1, "Network should hold 500 mB water and 1 cobblestone");

                // Cancelling returns everything.
                var again = new KeyCounter();
                again.add(cobblestone, 1);
                again.add(water, 1000);
                helper.assertTrue(provider.pushPattern(details, new KeyCounter[] {again}), "Second push refused");
                call(() -> {
                    provider.cancelJob(2);
                    return null;
                });
                stored = bridge.getMainNode().getGrid().getStorageService().getInventory().getAvailableStacks();
                helper.assertTrue(stored.get(water) == 1500 && stored.get(cobblestone) == 2, "Cancelled inputs not returned");
                helper.assertTrue(provider.getJobCount() == 0, "Cancelled job still there");
                expectError(() -> provider.cancelJob(2), "No job 2");
            })
            .thenSucceed();
    }

    private interface LuaCall<T> {
        T call() throws LuaException;
    }

    private static <T> T call(LuaCall<T> call) {
        try {
            return call.call();
        } catch (LuaException e) {
            throw new GameTestAssertException("Unexpected error: " + e.getMessage());
        }
    }

    private interface LuaRunnable {
        void run() throws LuaException;
    }

    private static void expectError(LuaRunnable call, String text) {
        try {
            call.run();
        } catch (LuaException e) {
            if (e.getMessage() != null && e.getMessage().contains(text)) return;
            throw new GameTestAssertException("Expected an error containing '" + text + "', got '" + e.getMessage() + "'");
        }
        throw new GameTestAssertException("Expected an error containing '" + text + "'");
    }

    private static PatternBridgeBlockEntity placePoweredBridge(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos.above(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.PATTERN_BRIDGE.get());
        return helper.getBlockEntity(pos);
    }

    private static void addPattern(VirtualProvider provider) {
        var pattern = PatternDetailsHelper.encodeProcessingPattern(
            List.of(new GenericStack(AEItemKey.of(Items.COBBLESTONE), 2)),
            List.of(new GenericStack(AEItemKey.of(Items.STONE), 2)));
        provider.getPatternInventory().insertItem(0, pattern, false);
    }

    private static boolean push(VirtualProvider provider, long cobblestone) {
        var inputs = new KeyCounter();
        inputs.add(AEItemKey.of(Items.COBBLESTONE), cobblestone);
        var patterns = provider.getAvailablePatterns();
        if (patterns.isEmpty()) throw new GameTestAssertException("No patterns");
        return provider.pushPattern(patterns.getFirst(), new KeyCounter[] {inputs});
    }

    private static Container chest(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, Blocks.CHEST);
        return helper.getBlockEntity(pos);
    }

    /** Records the events queued on it. */
    private static final class FakeComputer implements IComputerAccess {
        final List<Object[]> events = new ArrayList<>();
        private final String name;
        private final int id;

        FakeComputer(String name) {
            this(name, 0);
        }

        FakeComputer(String name, int id) {
            this.name = name;
            this.id = id;
        }

        @Override
        public void queueEvent(String event, @Nullable Object... arguments) {
            var all = new Object[1 + (arguments == null ? 0 : arguments.length)];
            all[0] = event;
            if (arguments != null) System.arraycopy(arguments, 0, all, 1, arguments.length);
            events.add(all);
        }

        @Override
        public String getAttachmentName() {
            return name;
        }

        @Override
        public @Nullable String mount(String desiredLocation, Mount mount, String driveName) {
            return null;
        }

        @Override
        public @Nullable String mountWritable(String desiredLocation, WritableMount mount, String driveName) {
            return null;
        }

        @Override
        public void unmount(@Nullable String location) {
        }

        @Override
        public int getID() {
            return id;
        }

        @Override
        public Map<String, IPeripheral> getAvailablePeripherals() {
            return Map.of();
        }

        @Override
        public @Nullable IPeripheral getAvailablePeripheral(String name) {
            return null;
        }

        @Override
        public WorkMonitor getMainThreadMonitor() {
            throw new UnsupportedOperationException();
        }
    }
}
