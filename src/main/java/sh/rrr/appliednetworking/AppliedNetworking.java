package sh.rrr.appliednetworking;

import appeng.api.AECapabilities;
import appeng.api.features.P2PTunnelAttunement;
import appeng.api.ids.AECreativeTabIds;
import appeng.api.parts.RegisterPartCapabilitiesEvent;
import dan200.computercraft.api.network.wired.WiredElementCapability;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import sh.rrr.appliednetworking.part.PatternBridgePart;
import sh.rrr.appliednetworking.part.WiredP2PTunnelPart;

@Mod(AppliedNetworking.MOD_ID)
public final class AppliedNetworking {
    public static final String MOD_ID = "appliednetworking";

    public AppliedNetworking(IEventBus modBus) {
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);

        modBus.addListener(AppliedNetworking::commonSetup);
        modBus.addListener(AppliedNetworking::registerPartCapabilities);
        modBus.addListener(AppliedNetworking::registerCapabilities);
        modBus.addListener(AppliedNetworking::buildCreativeTabs);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // Lets players attune an ME P2P tunnel by right-clicking it with anything in
        // #appliednetworking:p2p_attunements/wired_p2p_tunnel (CC cables and wired modems).
        event.enqueueWork(() -> {
            P2PTunnelAttunement.registerAttunementTag(ModItems.WIRED_P2P_TUNNEL);
            ModBlockEntities.linkToAe2();
        });
    }

    private static void registerPartCapabilities(RegisterPartCapabilitiesEvent event) {
        // Expose the tunnel's wired element on its face, so CC cables and modems connect to it.
        event.register(WiredElementCapability.get(), (part, side) -> part.getWiredElement(), WiredP2PTunnelPart.class);
        // The pattern bridge part is a peripheral on the face it is attached to.
        event.register(PeripheralCapability.get(), (part, side) -> part.getPeripheral(), PatternBridgePart.class);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // The pattern bridge block is a peripheral on every side.
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.PATTERN_BRIDGE.get(), (be, side) -> be.getPeripheral());
        // AE2 finds neighbouring grid nodes through this capability, and only registers it for its own block entities.
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST, ModBlockEntities.PATTERN_BRIDGE.get(), (be, context) -> be);
    }

    private static void buildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == AECreativeTabIds.MAIN) {
            event.accept(ModItems.WIRED_P2P_TUNNEL);
            event.accept(ModBlocks.PATTERN_BRIDGE_ITEM);
            event.accept(ModItems.CABLE_PATTERN_BRIDGE);
        }
    }
}
