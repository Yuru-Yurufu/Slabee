package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SpreadingSoil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpreadableBlock.class)
abstract class SpreadableBlockMixin {
    // バニラが抽選した座標をそのまま使う。通常の土にはバニラの判定が続く。
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/server/world/ServerWorld;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState sample(ServerWorld world, BlockPos target, Operation<BlockState> original,
                              BlockState source) {
        if (!source.isOf(Blocks.GRASS_BLOCK) && !source.isOf(Blocks.MYCELIUM)) return original.call(world, target);
        if (!world.isChunkLoaded(target)) return Blocks.VOID_AIR.getDefaultState();
        BlockState state = original.call(world, target);
        SpreadingSoil.spreadToHalf(world, target, state, source.getBlock());
        return state;
    }
}
