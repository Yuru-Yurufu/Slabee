package com.forestotzka.yurufu.slabee.handler;

import com.forestotzka.yurufu.slabee.network.BreakOverlaySync;
import com.forestotzka.yurufu.slabee.block.DoubleSlabLoads;
import com.forestotzka.yurufu.slabee.component.LeafDistance;

public class ModHandlers {
    public static void register() {
        BreakOverlaySync.register();
        BreakBlockHandler.register();
        DoubleSlabLoads.register();
        LeafDistance.register();
    }
}
