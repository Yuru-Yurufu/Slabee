package com.forestotzka.yurufu.slabee.gametest.mixin;

import net.minecraft.fluid.LavaFluid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LavaFluid.class)
public interface LavaFluidInvoker {
    @Invoker("canLightFire") boolean canLight(WorldView world, BlockPos pos);
}
