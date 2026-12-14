package com.forestotzka.yurufu.slabee.model;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;

@Environment(EnvType.CLIENT)
public class ModModelLoaders {
    public static void register() {
        ModelLoadingPlugin.register(new DoubleSlabBlockModelLoadingPlugin());
    }
}
