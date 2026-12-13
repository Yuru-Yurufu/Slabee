package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FarmlandCrops;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.particle.ParticleUtil;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ParticleUtil.class)
abstract class CropParticleMixin {
    // Bone meal scatters particles inside the unshifted vanilla outline.
    @ModifyVariable(method = "spawnParticlesAround(Lnet/minecraft/world/WorldAccess;Lnet/minecraft/util/math/BlockPos;IDDZLnet/minecraft/particle/ParticleEffect;)V",
            at = @At("STORE"), index = 21)
    private static double cropParticleHeight(double y, WorldAccess world, BlockPos pos, int count,
                                              double width, double height, boolean force, ParticleEffect effect) {
        return force && effect == ParticleTypes.HAPPY_VILLAGER && FarmlandCrops.lowered(world, pos, world.getBlockState(pos))
                ? y - LoweredBlocks.DROP : y;
    }
}
