package com.forestotzka.yurufu.slabee;

import com.forestotzka.yurufu.slabee.datagen.ModRecipeProvider;
import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;

public class SlabeeDataGenerator implements DataGeneratorEntrypoint {
    @Override
    public String getEffectiveModId() {
        return Slabee.MOD_ID;
    }

    @Override
    public void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator) {
        FabricDataGenerator.Pack pack = fabricDataGenerator.createPack();
        pack.addProvider(ModRecipeProvider::new);
    }
}
