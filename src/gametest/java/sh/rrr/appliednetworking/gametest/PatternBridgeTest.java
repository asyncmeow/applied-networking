package sh.rrr.appliednetworking.gametest;

import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.parts.crafting.PatternProviderPart;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import sh.rrr.appliednetworking.AppliedNetworking;
import sh.rrr.appliednetworking.ModBlocks;
import sh.rrr.appliednetworking.ModItems;
import sh.rrr.appliednetworking.block.PatternBridgeBlockEntity;
import sh.rrr.appliednetworking.part.PatternBridgePart;

@GameTestHolder(AppliedNetworking.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PatternBridgeTest {
    /**
     * Computer at (2,1,1) with the bridge block west of it, a chest of blank patterns below and an empty chest above.
     * No ME network: encoding must work without one. The checks are in {@code lua/encoding.lua}.
     */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 4000)
    public static void encodesPatterns(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.PATTERN_BRIDGE.get());
        var source = chest(helper, new BlockPos(2, 0, 1));
        chest(helper, new BlockPos(2, 2, 1));
        source.setItem(0, AEItems.BLANK_PATTERN.stack(8));
        var named = new ItemStack(Items.IRON_INGOT, 3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Special Ingot"));
        source.setItem(1, named);
        source.setItem(2, new ItemStack(Items.DIRT));

        var computer = LuaComputer.start(helper, new BlockPos(2, 1, 1), "encoding.lua");
        helper.startSequence()
            .thenWaitUntil(computer::assertFinished)
            .thenWaitUntil(computer::assertPassed)
            .thenSucceed();
    }

    /**
     * Computer at (0,1,1). East of it, a cable bus with the bridge part (facing the computer) and a pattern provider
     * part (facing south); then a pattern provider block and a creative energy cell. Chests above and below the
     * computer. The checks are in {@code lua/providers.lua}; afterwards we check that AE2's crafting service saw
     * the changes.
     */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 4000)
    public static void managesPatternProviders(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        var bus = helper.absolutePos(new BlockPos(1, 1, 1));

        PartHelper.setPart(level, bus, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        PatternBridgePart bridge = PartHelper.setPart(level, bus, Direction.WEST, player, ModItems.CABLE_PATTERN_BRIDGE.get());
        PatternProviderPart providerPart = PartHelper.setPart(level, bus, Direction.SOUTH, player, AEParts.PATTERN_PROVIDER.get());
        helper.assertTrue(bridge != null && providerPart != null, "Failed to place parts");
        helper.setBlock(new BlockPos(2, 1, 1), AEBlocks.PATTERN_PROVIDER.block());
        helper.setBlock(new BlockPos(3, 1, 1), AEBlocks.CREATIVE_ENERGY_CELL.block());

        var top = chest(helper, new BlockPos(0, 2, 1));
        chest(helper, new BlockPos(0, 0, 1));
        top.setItem(0, AEItems.BLANK_PATTERN.stack(16));
        top.setItem(1, new ItemStack(Items.DIRT));

        var computer = LuaComputer.start(helper, new BlockPos(0, 1, 1), "providers.lua");
        helper.startSequence()
            .thenWaitUntil(computer::assertFinished)
            .thenWaitUntil(() -> {
                computer.assertPassed();
                PatternProviderBlockEntity providerBlock = helper.getBlockEntity(new BlockPos(2, 1, 1));
                var patterns = providerBlock.getLogic().getAvailablePatterns();
                helper.assertTrue(patterns.size() == 1, "Block provider should have 1 pattern, has " + patterns.size());
                var partPatterns = providerPart.getLogic().getAvailablePatterns();
                helper.assertTrue(partPatterns.size() == 9, "Part provider should have 9 patterns, has " + partPatterns.size());
            })
            .thenWaitUntil(() -> {
                var crafting = bridge.getMainNode().getGrid().getCraftingService();
                helper.assertTrue(crafting.isCraftable(AEItemKey.of(Items.IRON_INGOT)), "Iron should be craftable");
                helper.assertTrue(crafting.isCraftable(AEItemKey.of(Items.FLINT)), "Flint should be craftable");
                helper.assertFalse(crafting.isCraftable(AEItemKey.of(Items.STONE)), "Stone pattern was taken out");
                helper.assertFalse(crafting.isCraftable(AEItemKey.of(Items.GOLD_INGOT)), "Gold pattern was never inserted");
            })
            .thenSucceed();
    }

    /** The block is a peripheral on every side; the part only on the face it is attached to. */
    @GameTest(template = "empty_5x3x3")
    public static void exposesPeripheral(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        var blockPos = helper.absolutePos(new BlockPos(1, 1, 1));
        var busPos = helper.absolutePos(new BlockPos(3, 1, 1));
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.PATTERN_BRIDGE.get());
        PartHelper.setPart(level, busPos, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        PartHelper.setPart(level, busPos, Direction.UP, player, ModItems.CABLE_PATTERN_BRIDGE.get());

        for (var side : Direction.values()) {
            var peripheral = level.getCapability(PeripheralCapability.get(), blockPos, side);
            helper.assertTrue(peripheral != null && "me_pattern_bridge".equals(peripheral.getType()), "Block has no peripheral on " + side);
            var partPeripheral = level.getCapability(PeripheralCapability.get(), busPos, side);
            if (side == Direction.UP) {
                helper.assertTrue(partPeripheral != null && "me_pattern_bridge".equals(partPeripheral.getType()), "Part has no peripheral on its face");
            } else {
                helper.assertTrue(partPeripheral == null, "Part should not be a peripheral on " + side);
            }
        }
        helper.succeed();
    }

    /**
     * AE2 cables placed next to an existing bridge block connect to it. This needs the bridge's in-world grid node
     * host capability: without it, only the bridge's own scan (when it is placed) finds neighbours.
     */
    @GameTest(template = "empty_5x3x3", timeoutTicks = 200)
    public static void connectsToCablePlacedLater(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.PATTERN_BRIDGE.get());
        PatternBridgeBlockEntity bridge = helper.getBlockEntity(new BlockPos(1, 1, 1));
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> {
                PartHelper.setPart(level, helper.absolutePos(new BlockPos(2, 1, 1)), null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                helper.setBlock(new BlockPos(3, 1, 1), AEBlocks.CREATIVE_ENERGY_CELL.block());
            })
            .thenWaitUntil(() -> helper.assertTrue(bridge.getBridgeLogic().isConnected(), "Bridge did not join the cable's network"))
            .thenSucceed();
    }

    /** The recipes and loot table load. */
    @GameTest(template = "empty_5x3x3")
    public static void dataLoads(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        for (var recipe : new String[] {"pattern_bridge", "cable_pattern_bridge", "pattern_bridge_from_part", "cable_pattern_bridge_from_block"}) {
            helper.assertTrue(server.getRecipeManager().byKey(AppliedNetworking.id(recipe)).isPresent(), "Missing recipe " + recipe);
        }
        var lootTable = server.reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
            net.minecraft.core.registries.Registries.LOOT_TABLE, AppliedNetworking.id("blocks/pattern_bridge")));
        helper.assertTrue(lootTable != net.minecraft.world.level.storage.loot.LootTable.EMPTY, "Missing loot table");
        helper.succeed();
    }

    private static Container chest(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, Blocks.CHEST);
        return helper.getBlockEntity(pos);
    }
}
