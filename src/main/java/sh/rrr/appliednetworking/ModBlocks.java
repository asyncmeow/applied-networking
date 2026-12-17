package sh.rrr.appliednetworking;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import sh.rrr.appliednetworking.block.PatternBridgeBlock;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AppliedNetworking.MOD_ID);

    public static final DeferredBlock<PatternBridgeBlock> PATTERN_BRIDGE = BLOCKS.register("pattern_bridge", PatternBridgeBlock::new);

    public static final DeferredItem<BlockItem> PATTERN_BRIDGE_ITEM =
        ModItems.ITEMS.register("pattern_bridge", () -> new BlockItem(PATTERN_BRIDGE.get(), new Item.Properties()));

    private ModBlocks() {
    }
}
