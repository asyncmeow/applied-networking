package sh.rrr.appliednetworking.part;

import appeng.api.networking.IGridNodeListener;
import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartItem;
import appeng.api.parts.IPartModel;
import appeng.api.util.AECableType;
import appeng.core.AppEng;
import appeng.items.parts.PartModels;
import appeng.parts.AEBasePart;
import appeng.parts.PartModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import sh.rrr.appliednetworking.AppliedNetworking;
import sh.rrr.appliednetworking.bridge.PatternBridgeHost;
import sh.rrr.appliednetworking.bridge.PatternBridgeLogic;
import sh.rrr.appliednetworking.bridge.PatternBridgePeripheral;

/** Cable-part form of the ME Pattern Bridge. It is a peripheral on the face it is attached to. */
public class PatternBridgePart extends AEBasePart implements PatternBridgeHost {
    private static final net.minecraft.resources.ResourceLocation MODEL_BASE = AppliedNetworking.id("part/pattern_bridge_base");
    @PartModels
    public static final PartModel MODELS_OFF = new PartModel(MODEL_BASE, AppEng.makeId("part/interface_off"));
    @PartModels
    public static final PartModel MODELS_ON = new PartModel(MODEL_BASE, AppEng.makeId("part/interface_on"));
    @PartModels
    public static final PartModel MODELS_HAS_CHANNEL = new PartModel(MODEL_BASE, AppEng.makeId("part/interface_has_channel"));

    private final PatternBridgeLogic logic = new PatternBridgeLogic(getMainNode(), this);

    public PatternBridgePart(IPartItem<?> partItem) {
        super(partItem);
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
        var be = getBlockEntity();
        return be == null ? BlockPos.ZERO : be.getBlockPos();
    }

    @Override
    public void saveChanges() {
        getHost().markForSave();
    }

    @Override
    public ItemStack getHostItem() {
        return new ItemStack(getPartItem());
    }

    @Override
    public Component getHostName() {
        return getPartItem().asItem().getDescription();
    }

    @Override
    public void addToWorld() {
        super.addToWorld();
        logic.onReady();
    }

    @Override
    public void addAdditionalDrops(List<ItemStack> drops, boolean wrenched) {
        super.addAdditionalDrops(drops, wrenched);
        logic.addDrops(drops);
    }

    @Override
    public void clearContent() {
        super.clearContent();
        logic.clearContent();
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        logic.onMainNodeStateChanged();
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        logic.readFromNBT(data, registries);
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        logic.writeToNBT(data, registries);
    }

    @Override
    public void getBoxes(IPartCollisionHelper bch) {
        bch.addBox(2, 2, 14, 14, 14, 16);
        bch.addBox(5, 5, 12, 11, 11, 14);
    }

    @Override
    public float getCableConnectionLength(AECableType cable) {
        return 4;
    }

    @Override
    public IPartModel getStaticModels() {
        if (isActive() && isPowered()) return MODELS_HAS_CHANNEL;
        return isPowered() ? MODELS_ON : MODELS_OFF;
    }
}
