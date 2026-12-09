package com.forestotzka.yurufu.slabee.a1.mixin;

import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.texture.SpriteAtlasTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ParticleManager.class)
public interface ParticleAtlas {
    @Accessor("particleAtlasTexture")
    SpriteAtlasTexture a1$atlas();
}
