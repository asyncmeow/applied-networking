package sh.rrr.appliednetworking.bridge;

import appeng.api.networking.IGrid;
import appeng.parts.AEBasePart;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import dan200.computercraft.api.lua.LuaException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the pattern containers (pattern providers, including addon ones) on a grid, the same set the Pattern Access
 * Terminal lists, and gives each one a stable id: {@code <dimension>/<x>,<y>,<z>} for blocks and
 * {@code <dimension>/<x>,<y>,<z>/<side>} for cable parts.
 */
public final class PatternProviders {
    private PatternProviders() {
    }

    public record Provider(PatternContainer container, Level level, BlockPos pos, @Nullable Direction side, boolean active) {
        public String id() {
            var id = level.dimension().location() + "/" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
            return side == null ? id : id + "/" + side.getSerializedName();
        }

        public Map<String, Object> describe() {
            Map<String, Object> result = new HashMap<>();
            result.put("id", id());
            result.put("dimension", level.dimension().location().toString());
            result.put("x", pos.getX());
            result.put("y", pos.getY());
            result.put("z", pos.getZ());
            if (side != null) result.put("side", side.getSerializedName());
            result.put("name", container.getTerminalGroup().name().getString());
            result.put("visibleInTerminal", container.isVisibleInTerminal());
            var inventory = container.getTerminalPatternInventory();
            result.put("slots", inventory.size());
            int patterns = 0;
            for (int i = 0; i < inventory.size(); i++) {
                if (!inventory.getStackInSlot(i).isEmpty()) patterns++;
            }
            result.put("patterns", patterns);
            result.put("active", active);
            result.put("bridge", container instanceof PatternBridgeHost);
            if (container instanceof PatternProviderLogicHost host) {
                result.put("priority", host.getLogic().getPriority());
            } else if (container instanceof PatternBridgeHost bridge) {
                result.put("priority", bridge.getBridgeLogic().getVirtualProvider().getPriority());
            }
            return result;
        }
    }

    public static List<Provider> list(IGrid grid) {
        List<Provider> result = new ArrayList<>();
        for (var machineClass : grid.getMachineClasses()) {
            if (!PatternContainer.class.isAssignableFrom(machineClass)) continue;
            var containerClass = machineClass.asSubclass(PatternContainer.class);
            Set<PatternContainer> active = Collections.newSetFromMap(new IdentityHashMap<>());
            grid.getActiveMachines(containerClass).forEach(active::add);
            for (var machine : grid.getMachines(containerClass)) {
                var provider = locate(machine, active.contains(machine));
                if (provider != null) result.add(provider);
            }
        }
        result.sort(Comparator.comparing(Provider::id));
        return result;
    }

    public static Provider find(IGrid grid, String id) throws LuaException {
        for (var provider : list(grid)) {
            if (provider.id().equals(id)) return provider;
        }
        throw new LuaException("No pattern provider '" + id + "' on this network");
    }

    @Nullable
    private static Provider locate(PatternContainer container, boolean active) {
        if (container instanceof AEBasePart part) {
            var be = part.getBlockEntity();
            if (be == null || be.getLevel() == null) return null;
            return new Provider(container, be.getLevel(), be.getBlockPos(), part.getSide(), active);
        }
        BlockEntity be = null;
        if (container instanceof BlockEntity blockEntity) be = blockEntity;
        else if (container instanceof PatternProviderLogicHost host) be = host.getBlockEntity();
        if (be == null || be.getLevel() == null) return null;
        return new Provider(container, be.getLevel(), be.getBlockPos(), null, active);
    }
}
