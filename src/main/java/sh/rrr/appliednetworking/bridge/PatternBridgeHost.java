package sh.rrr.appliednetworking.bridge;

import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.helpers.patternprovider.PatternContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Something that carries an ME Pattern Bridge: the full block or the cable part. Both share a
 * {@link PatternBridgeLogic}, in the same way AE2's pattern provider block and part share their logic.
 * <p>
 * Hosts are pattern containers: the bridge's own patterns show up in the Pattern Access Terminal and in
 * {@code getPatternProviders}.
 */
public interface PatternBridgeHost extends PatternContainer {
    PatternBridgeLogic getBridgeLogic();

    IManagedGridNode getMainNode();

    @Nullable
    Level getHostLevel();

    BlockPos getHostPos();

    /** Mark the host as changed, so it gets saved. */
    void saveChanges();

    /** The item that stands for this host in the Pattern Access Terminal. */
    ItemStack getHostItem();

    /** The name the Pattern Access Terminal shows. */
    Component getHostName();

    @Override
    @Nullable
    default IGrid getGrid() {
        return getBridgeLogic().getGrid();
    }

    @Override
    default InternalInventory getTerminalPatternInventory() {
        return getBridgeLogic().getVirtualProvider().getPatternInventory();
    }

    @Override
    default PatternContainerGroup getTerminalGroup() {
        return new PatternContainerGroup(AEItemKey.of(getHostItem()), getHostName(), List.of());
    }
}
