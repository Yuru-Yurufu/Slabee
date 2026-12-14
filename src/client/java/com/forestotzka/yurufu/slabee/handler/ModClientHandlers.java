package com.forestotzka.yurufu.slabee.handler;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class ModClientHandlers {
    public static void register() {
        ParticleRenderHandler.register();
    }
}
