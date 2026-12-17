package sh.rrr.appliednetworking.bridge;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;

/**
 * Finds inventories by peripheral name, with the same rules as CC's {@code inventory.pushItems}: the inventory must
 * be a peripheral the computer can see (attached directly or through wired modems).
 */
public final class Inventories {
    private Inventories() {
    }

    public static IItemHandler get(IComputerAccess computer, String name) throws LuaException {
        IPeripheral peripheral = computer.getAvailablePeripheral(name);
        if (peripheral == null) throw new LuaException("Inventory '" + name + "' does not exist");
        IItemHandler handler = getItemHandler(peripheral);
        if (handler == null) throw new LuaException("'" + name + "' is not an inventory");
        return handler;
    }

    /** An inventory and/or tank, by peripheral name. At least one of the two is set. */
    public record Storage(@Nullable IItemHandler items, @Nullable IFluidHandler fluids) {
    }

    public static Storage getStorage(IComputerAccess computer, String name) throws LuaException {
        IPeripheral peripheral = computer.getAvailablePeripheral(name);
        if (peripheral == null) throw new LuaException("Inventory '" + name + "' does not exist");
        var storage = new Storage(getItemHandler(peripheral), getFluidHandler(peripheral));
        if (storage.items() == null && storage.fluids() == null) throw new LuaException("'" + name + "' is not an inventory or tank");
        return storage;
    }

    @Nullable
    static IFluidHandler getFluidHandler(IPeripheral peripheral) {
        Object target = peripheral.getTarget();
        if (target instanceof BlockEntity be && be.getLevel() != null && !be.isRemoved()) {
            var level = be.getLevel();
            var handler = level.getCapability(Capabilities.FluidHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            if (handler != null) return handler;
            for (var side : Direction.values()) {
                handler = level.getCapability(Capabilities.FluidHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, side);
                if (handler != null) return handler;
            }
        }
        return target instanceof IFluidHandler handler ? handler : null;
    }

    @Nullable
    static IItemHandler getItemHandler(IPeripheral peripheral) {
        Object target = peripheral.getTarget();
        if (target instanceof BlockEntity be && be.getLevel() != null && !be.isRemoved()) {
            var level = be.getLevel();
            var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            if (handler != null) return handler;
            for (var side : Direction.values()) {
                handler = level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, side);
                if (handler != null) return handler;
            }
        }
        if (target instanceof IItemHandler handler) return handler;
        if (target instanceof Container container) return new InvWrapper(container);
        return null;
    }

    /** Last resort for an item that could not be put back where it came from: drop it at the bridge. */
    public static void dropAt(Level level, BlockPos pos, ItemStack stack) {
        if (!stack.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
    }

    /** Check a 1-based slot number and turn it into a 0-based index. */
    public static int slot(IItemHandler handler, int slot, String what) throws LuaException {
        if (slot < 1 || slot > handler.getSlots()) {
            throw new LuaException(what + " out of range (" + slot + ")");
        }
        return slot - 1;
    }

    /**
     * Insert a single item (patterns never come in bigger stacks here), into one slot if {@code slot >= 0} or the first slot that takes it otherwise.
     *
     * @return the 0-based slot the whole stack went into, or -1 if it did not fit in a single slot (nothing is
     * inserted then). Only the real insert counts, so an inventory whose simulation is wrong cannot make a caller
     * believe an item arrived when it did not.
     */
    public static int insertWhole(IItemHandler handler, ItemStack stack, int slot) {
        if (slot >= 0) {
            return handler.insertItem(slot, stack, true).isEmpty() && handler.insertItem(slot, stack, false).isEmpty() ? slot : -1;
        }
        // Prefer stacking onto existing stacks, as a player would, then empty slots.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < handler.getSlots(); i++) {
                if (handler.getStackInSlot(i).isEmpty() != (pass == 1)) continue;
                if (handler.insertItem(i, stack, true).isEmpty() && handler.insertItem(i, stack, false).isEmpty()) {
                    return i;
                }
            }
        }
        return -1;
    }
}
