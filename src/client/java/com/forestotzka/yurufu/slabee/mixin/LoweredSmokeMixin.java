package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.block.WitherRoseBlock;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({WitherRoseBlock.class, AbstractFireBlock.class})
abstract class LoweredSmokeMixin {
    @WrapOperation(method = "randomDisplayTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;addParticle(Lnet/minecraft/particle/ParticleEffect;DDDDDD)V"))
    private void smokeHeight(World world, ParticleEffect effect, double x, double y, double z, double dx, double dy,
                             double dz, Operation<Void> spawn, @Local(argsOnly = true) BlockState state,
                             @Local(argsOnly = true) BlockPos pos) {
        double height = LoweredBlocks.lowered(world, pos, state) ? y - LoweredBlocks.DROP : y;
        spawn.call(world, effect, x, height, z, dx, dy, dz);
    }
}
