package sh.rrr.appliednetworking.block;

import appeng.block.AEBaseEntityBlock;

/** Full-block form of the ME Pattern Bridge. Connects to ME cables on every side and is a peripheral on every side. */
public class PatternBridgeBlock extends AEBaseEntityBlock<PatternBridgeBlockEntity> {
    public PatternBridgeBlock() {
        super(metalProps());
    }
}
