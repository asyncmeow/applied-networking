package sh.rrr.appliednetworking.bridge;

import appeng.api.networking.IManagedGridNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Something that carries an ME Pattern Bridge: the full block or the cable part. Both share a
 * {@link PatternBridgeLogic}, in the same way AE2's pattern provider block and part share their logic.
 */
public interface PatternBridgeHost {
    PatternBridgeLogic getBridgeLogic();

    IManagedGridNode getMainNode();

    @Nullable
    Level getHostLevel();

    BlockPos getHostPos();

    /** Mark the host as changed, so it gets saved. */
    void saveChanges();
}
