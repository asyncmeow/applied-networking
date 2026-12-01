package sh.rrr.appliednetworking.part;

import appeng.api.networking.IGridNodeListener;
import appeng.api.parts.IPartItem;
import appeng.api.parts.IPartModel;
import appeng.items.parts.PartModels;
import appeng.parts.p2p.P2PModels;
import appeng.parts.p2p.P2PTunnelPart;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.network.wired.WiredElement;
import dan200.computercraft.api.network.wired.WiredElementCapability;
import dan200.computercraft.api.network.wired.WiredNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import sh.rrr.appliednetworking.AppliedNetworking;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A P2P tunnel that joins CC: Tweaked wired networks.
 * <p>
 * Each tunnel owns a {@link WiredNode}. The node is connected to whatever wired element sits in front of the
 * tunnel (a cable, a wired modem, ...) and, while the tunnel is active, to the nodes of the tunnels it is paired
 * with. Wired networks are undirected, so "input" and "output" only decide which tunnel the frequency comes from:
 * peripherals and modem messages flow both ways.
 */
public class WiredP2PTunnelPart extends P2PTunnelPart<WiredP2PTunnelPart> {
    private static final P2PModels MODELS = new P2PModels(AppliedNetworking.id("part/p2p/p2p_tunnel_wired"));

    private final TunnelElement element = new TunnelElement();
    private final WiredNode node = element.getNode();

    /** Nodes of other tunnels this tunnel's node is currently linked to. */
    private Set<WiredNode> tunnelLinks = new HashSet<>();
    /** Node of the wired element in front of this tunnel, if we are linked to one. */
    private @Nullable WiredNode neighbourLink;

    public WiredP2PTunnelPart(IPartItem<?> partItem) {
        super(partItem);
    }

    @PartModels
    public static List<IPartModel> getModels() {
        return MODELS.getModels();
    }

    @Override
    public IPartModel getStaticModels() {
        return MODELS.getModel(isPowered(), isActive());
    }

    public WiredElement getWiredElement() {
        return element;
    }

    @Override
    public void addToWorld() {
        super.addToWorld();
        if (isClientSide()) return;
        updateNeighbourLink();
        updateTunnelLinks();
    }

    @Override
    public void removeFromWorld() {
        super.removeFromWorld();
        if (isClientSide()) return;
        tunnelLinks = new HashSet<>();
        neighbourLink = null;
        node.remove();
    }

    @Override
    public void onNeighborChanged(BlockGetter level, BlockPos pos, BlockPos neighbor) {
        super.onNeighborChanged(level, pos, neighbor);
        if (isClientSide()) return;
        if (neighbor.equals(pos.relative(getSide()))) updateNeighbourLink();
    }

    @Override
    protected void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        if (!isClientSide()) updateTunnelLinks();
    }

    @Override
    public void onTunnelNetworkChange() {
        super.onTunnelNetworkChange();
        if (!isClientSide()) updateTunnelLinks();
    }

    /** Link to the wired element directly in front of the tunnel. */
    private void updateNeighbourLink() {
        var level = getLevel();
        var host = getBlockEntity();
        if (level == null || host == null) return;

        var side = getSide();
        var pos = host.getBlockPos().relative(side);
        WiredElement neighbour = level.isLoaded(pos)
            ? level.getCapability(WiredElementCapability.get(), pos, side.getOpposite())
            : null;
        var neighbourNode = neighbour == null ? null : neighbour.getNode();

        if (neighbourNode == neighbourLink) return;
        if (neighbourLink != null) node.disconnectFrom(neighbourLink);
        neighbourLink = neighbourNode;
        if (neighbourNode != null) node.connectTo(neighbourNode);
    }

    /**
     * Link to the tunnels on the other end. Inputs link to every active output and outputs link to an active input.
     * Both ends run this, and connecting/disconnecting nodes is idempotent, so the link exists exactly when both
     * tunnels are active and paired.
     */
    private void updateTunnelLinks() {
        Set<WiredNode> wanted = new HashSet<>();
        if (isActive()) {
            if (isOutput()) {
                var input = getInput();
                if (input != null && input.isActive()) wanted.add(input.node);
            } else {
                for (var output : getOutputs()) {
                    if (output.isActive()) wanted.add(output.node);
                }
            }
        }

        for (var old : tunnelLinks) {
            if (!wanted.contains(old)) node.disconnectFrom(old);
        }
        for (var target : wanted) {
            if (!tunnelLinks.contains(target)) node.connectTo(target);
        }
        tunnelLinks = wanted;
    }

    private final class TunnelElement implements WiredElement {
        private final WiredNode node = ComputerCraftAPI.createWiredNodeForElement(this);

        @Override
        public WiredNode getNode() {
            return node;
        }

        @Override
        public Level getLevel() {
            return WiredP2PTunnelPart.this.getLevel();
        }

        @Override
        public Vec3 getPosition() {
            var host = getBlockEntity();
            return host == null ? Vec3.ZERO : Vec3.atCenterOf(host.getBlockPos());
        }

        @Override
        public String getSenderID() {
            return AppliedNetworking.MOD_ID + ":wired_p2p_tunnel";
        }
    }
}
