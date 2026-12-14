package com.forestotzka.yurufu.slabee;

import com.forestotzka.yurufu.slabee.block.ModBlockEntities;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.Flammability;
import com.forestotzka.yurufu.slabee.component.HalfSourceLoot;
import com.forestotzka.yurufu.slabee.component.SoulSurfaceCondition;
import com.forestotzka.yurufu.slabee.handler.ModHandlers;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Slabee implements ModInitializer {
    public static final String MOD_ID = "slabee";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModBlocks.registerModBlocks();
        ModCreativeTabs.registerItemGroups();
        ModBlockEntities.registerModBlockEntities();
        HalfSourceLoot.register();
        Flammability.register();
        SoulSurfaceCondition.register();
        ModHandlers.register();
        ModConfig.load();
    }
}
