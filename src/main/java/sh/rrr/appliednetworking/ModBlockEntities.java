package sh.rrr.appliednetworking;

import appeng.blockentity.AEBaseBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import sh.rrr.appliednetworking.block.PatternBridgeBlockEntity;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AppliedNetworking.MOD_ID);

    @SuppressWarnings("DataFlowIssue") // Block entity types built without a datafixer type, as usual for mods.
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PatternBridgeBlockEntity>> PATTERN_BRIDGE =
        BLOCK_ENTITIES.register("pattern_bridge", () -> BlockEntityType.Builder
            .of(PatternBridgeBlockEntity::new, ModBlocks.PATTERN_BRIDGE.get())
            .build(null));

    private ModBlockEntities() {
    }

    /**
     * AE2 blocks look up their block entity type through the block, and AE2 block entities look up the item that
     * represents them (for grid node icons, names and drops). Both are plain fields AE2 fills in for its own blocks.
     */
    static void linkToAe2() {
        var type = PATTERN_BRIDGE.get();
        ModBlocks.PATTERN_BRIDGE.get().setBlockEntity(PatternBridgeBlockEntity.class, type, null, null);
        AEBaseBlockEntity.registerBlockEntityItem(type, ModBlocks.PATTERN_BRIDGE_ITEM.get());
    }
}
