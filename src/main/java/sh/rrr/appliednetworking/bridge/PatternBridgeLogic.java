package sh.rrr.appliednetworking.bridge;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import dan200.computercraft.api.lua.LuaException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * State and behaviour shared by the block and part forms of the ME Pattern Bridge.
 */
public class PatternBridgeLogic {
    private final PatternBridgeHost host;
    private final IManagedGridNode mainNode;
    private final PatternBridgePeripheral peripheral;

    public PatternBridgeLogic(IManagedGridNode mainNode, PatternBridgeHost host) {
        this.host = host;
        this.mainNode = mainNode
            .setFlags(GridFlags.REQUIRE_CHANNEL)
            .setIdlePowerUsage(1);
        this.peripheral = new PatternBridgePeripheral(this);
    }

    public PatternBridgeHost getHost() {
        return host;
    }

    public PatternBridgePeripheral getPeripheral() {
        return peripheral;
    }

    public boolean isConnected() {
        return mainNode.isActive();
    }

    /** The grid this bridge is on, or an error if it has no power or no channel. */
    public IGrid getActiveGrid() throws LuaException {
        IGrid grid = mainNode.getGrid();
        if (grid == null || !mainNode.isActive()) {
            throw new LuaException("Pattern bridge is not connected to an active ME network");
        }
        return grid;
    }

    @Nullable
    public IGrid getGrid() {
        return mainNode.getGrid();
    }

    public void onMainNodeStateChanged() {
    }

    public void writeToNBT(CompoundTag tag, HolderLookup.Provider registries) {
    }

    public void readFromNBT(CompoundTag tag, HolderLookup.Provider registries) {
    }
}
