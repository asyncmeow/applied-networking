package sh.rrr.appliednetworking;

import appeng.api.features.P2PTunnelAttunement;
import appeng.api.ids.AECreativeTabIds;
import appeng.api.parts.RegisterPartCapabilitiesEvent;
import dan200.computercraft.api.network.wired.WiredElementCapability;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import sh.rrr.appliednetworking.part.WiredP2PTunnelPart;

@Mod(AppliedNetworking.MOD_ID)
public final class AppliedNetworking {
    public static final String MOD_ID = "appliednetworking";

    public AppliedNetworking(IEventBus modBus) {
        ModItems.ITEMS.register(modBus);

        modBus.addListener(AppliedNetworking::commonSetup);
        modBus.addListener(AppliedNetworking::registerPartCapabilities);
        modBus.addListener(AppliedNetworking::buildCreativeTabs);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // Lets players attune an ME P2P tunnel by right-clicking it with anything in
        // #appliednetworking:p2p_attunements/wired_p2p_tunnel (CC cables and wired modems).
        event.enqueueWork(() -> P2PTunnelAttunement.registerAttunementTag(ModItems.WIRED_P2P_TUNNEL));
    }

    private static void registerPartCapabilities(RegisterPartCapabilitiesEvent event) {
        // Expose the tunnel's wired element on its face, so CC cables and modems connect to it.
        event.register(WiredElementCapability.get(), (part, side) -> part.getWiredElement(), WiredP2PTunnelPart.class);
    }

    private static void buildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == AECreativeTabIds.MAIN) {
            event.accept(ModItems.WIRED_P2P_TUNNEL);
        }
    }
}
