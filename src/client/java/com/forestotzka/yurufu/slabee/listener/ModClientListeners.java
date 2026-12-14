package com.forestotzka.yurufu.slabee.listener;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class ModClientListeners {
    public static void register() {
        ResourceReloadListener.register();
    }
}
