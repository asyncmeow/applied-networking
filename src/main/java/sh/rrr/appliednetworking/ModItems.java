package sh.rrr.appliednetworking;

import appeng.api.parts.PartModels;
import appeng.items.parts.PartItem;
import appeng.items.parts.PartModelsHelper;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import sh.rrr.appliednetworking.part.WiredP2PTunnelPart;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AppliedNetworking.MOD_ID);

    public static final DeferredItem<PartItem<WiredP2PTunnelPart>> WIRED_P2P_TUNNEL = ITEMS.register("wired_p2p_tunnel", () -> {
        PartModels.registerModels(PartModelsHelper.createModels(WiredP2PTunnelPart.class));
        return new PartItem<>(new Item.Properties(), WiredP2PTunnelPart.class, WiredP2PTunnelPart::new);
    });

    private ModItems() {
    }
}
