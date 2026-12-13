package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Fire;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.BlockState;
import net.minecraft.block.FireBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(FireBlock.class)
abstract class FireTickMixin {
    @WrapMethod(method = "scheduledTick")
    private void measureFireTick(BlockState state, ServerWorld world, BlockPos pos, Random random, Operation<Void> tick) {
        B4Fire.scheduledTick(state, world, pos, random, tick);
    }
}
