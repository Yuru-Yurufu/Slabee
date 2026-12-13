package com.forestotzka.yurufu.slabee.handler;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.network.BreakOverlaySync;
import com.forestotzka.yurufu.slabee.block.DoubleSlabLoads;
import com.forestotzka.yurufu.slabee.component.LeafDistance;

public class ModHandlers {
    public static void register() {
        Slabee.LOGGER.info("Registering Mod Events for " + Slabee.MOD_ID);

        BreakOverlaySync.register();
        BreakBlockHandler.register();
        DoubleSlabLoads.register();
        LeafDistance.register();
    }
}
