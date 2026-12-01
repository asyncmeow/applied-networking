package sh.rrr.appliednetworking.gametest;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import appeng.me.service.P2PService;
import appeng.util.SettingsFrom;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.network.wired.WiredElement;
import dan200.computercraft.api.network.wired.WiredElementCapability;
import dan200.computercraft.api.network.wired.WiredNetworkChange;
import dan200.computercraft.api.network.wired.WiredNode;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import sh.rrr.appliednetworking.AppliedNetworking;
import sh.rrr.appliednetworking.ModItems;
import sh.rrr.appliednetworking.part.WiredP2PTunnelPart;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@GameTestHolder(AppliedNetworking.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredP2PTunnelTest {
    private static final String PERIPHERAL = "test_peripheral_0";

    /**
     * Layout along x: CC cable | cable bus (tunnel facing west) | creative energy cell | cable bus (tunnel facing
     * east) | CC cable. A test node on each CC cable checks that a peripheral on one side shows up on the other only
     * while the tunnels are linked and powered.
     */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 200)
    public static void bridgesWiredNetworks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.CREATIVE);

        var cableA = new BlockPos(0, 1, 1);
        var busA = new BlockPos(1, 1, 1);
        var cell = new BlockPos(2, 1, 1);
        var busB = new BlockPos(3, 1, 1);
        var cableB = new BlockPos(4, 1, 1);

        helper.setBlock(cell, AEBlocks.CREATIVE_ENERGY_CELL.block());
        var glassCable = AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT);
        PartHelper.setPart(level, helper.absolutePos(busA), null, player, glassCable);
        PartHelper.setPart(level, helper.absolutePos(busB), null, player, glassCable);
        WiredP2PTunnelPart input = PartHelper.setPart(level, helper.absolutePos(busA), Direction.WEST, player, ModItems.WIRED_P2P_TUNNEL.get());
        WiredP2PTunnelPart output = PartHelper.setPart(level, helper.absolutePos(busB), Direction.EAST, player, ModItems.WIRED_P2P_TUNNEL.get());
        helper.assertTrue(input != null && output != null, "Failed to place tunnels");

        var cableBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("computercraft", "cable"));
        var cableProperty = (BooleanProperty) cableBlock.getStateDefinition().getProperty("cable");
        helper.setBlock(cableA, cableBlock.defaultBlockState().setValue(cableProperty, true));
        helper.setBlock(cableB, cableBlock.defaultBlockState().setValue(cableProperty, true));

        var sideA = new TestElement(level, helper.absolutePos(cableA));
        var sideB = new TestElement(level, helper.absolutePos(cableB));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(input.isActive() && output.isActive(), "Tunnels not active yet"))
            .thenExecute(() -> {
                helper.assertTrue(sideA.attachTo(helper.absolutePos(cableA)), "No wired element on cable A");
                helper.assertTrue(sideB.attachTo(helper.absolutePos(cableB)), "No wired element on cable B");
                sideA.node.updatePeripherals(Map.of(PERIPHERAL, new TestPeripheral()));
            })
            .thenIdle(5)
            .thenExecute(() -> helper.assertFalse(sideB.peripherals.contains(PERIPHERAL), "Peripheral visible before tunnels were linked"))
            .thenExecute(() -> {
                var p2p = P2PService.get(input.getMainNode().getGrid());
                var frequency = p2p.newFrequency();
                p2p.updateFreq(input, frequency);
                output.importSettings(
                    SettingsFrom.MEMORY_CARD,
                    DataComponentMap.builder().set(AEComponents.EXPORTED_P2P_FREQUENCY, frequency).build(),
                    player
                );
                helper.assertTrue(output.isOutput() && output.getInput() == input, "Tunnels not paired");
            })
            .thenWaitUntil(() -> helper.assertTrue(sideB.peripherals.contains(PERIPHERAL), "Peripheral not visible through tunnel"))
            .thenExecute(() -> helper.setBlock(cell, Blocks.AIR))
            .thenWaitUntil(() -> helper.assertFalse(sideB.peripherals.contains(PERIPHERAL), "Peripheral still visible after tunnels lost power"))
            .thenExecute(() -> {
                sideA.node.remove();
                sideB.node.remove();
            })
            .thenSucceed();
    }

    private static final class TestElement implements WiredElement {
        final WiredNode node = ComputerCraftAPI.createWiredNodeForElement(this);
        final Set<String> peripherals = new HashSet<>();
        private final Level level;
        private final Vec3 position;

        TestElement(Level level, BlockPos pos) {
            this.level = level;
            this.position = Vec3.atCenterOf(pos);
        }

        boolean attachTo(BlockPos pos) {
            var element = level.getCapability(WiredElementCapability.get(), pos, null);
            if (element == null) return false;
            node.connectTo(element.getNode());
            return true;
        }

        @Override
        public WiredNode getNode() {
            return node;
        }

        @Override
        public Level getLevel() {
            return level;
        }

        @Override
        public Vec3 getPosition() {
            return position;
        }

        @Override
        public String getSenderID() {
            return "appliednetworking:test";
        }

        @Override
        public void networkChanged(WiredNetworkChange change) {
            peripherals.removeAll(change.peripheralsRemoved().keySet());
            peripherals.addAll(change.peripheralsAdded().keySet());
        }
    }

    private static final class TestPeripheral implements IPeripheral {
        @Override
        public String getType() {
            return "appliednetworking_test";
        }

        @Override
        public boolean equals(@Nullable IPeripheral other) {
            return other == this;
        }
    }
}
