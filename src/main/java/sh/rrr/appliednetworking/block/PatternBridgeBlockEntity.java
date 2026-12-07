package sh.rrr.appliednetworking.block;

import appeng.api.networking.IGridNodeListener;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import sh.rrr.appliednetworking.ModBlockEntities;
import sh.rrr.appliednetworking.bridge.PatternBridgeHost;
import sh.rrr.appliednetworking.bridge.PatternBridgeLogic;
import sh.rrr.appliednetworking.bridge.PatternBridgePeripheral;

public class PatternBridgeBlockEntity extends AENetworkedBlockEntity implements PatternBridgeHost {
    private final PatternBridgeLogic logic = new PatternBridgeLogic(getMainNode(), this);

    public PatternBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PATTERN_BRIDGE.get(), pos, state);
    }

    public PatternBridgePeripheral getPeripheral() {
        return logic.getPeripheral();
    }

    @Override
    public PatternBridgeLogic getBridgeLogic() {
        return logic;
    }

    @Override
    public @Nullable Level getHostLevel() {
        return getLevel();
    }

    @Override
    public BlockPos getHostPos() {
        return getBlockPos();
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        logic.onMainNodeStateChanged();
    }

    @Override
    public void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        logic.writeToNBT(data, registries);
    }

    @Override
    public void loadTag(CompoundTag data, HolderLookup.Provider registries) {
        super.loadTag(data, registries);
        logic.readFromNBT(data, registries);
    }
}
