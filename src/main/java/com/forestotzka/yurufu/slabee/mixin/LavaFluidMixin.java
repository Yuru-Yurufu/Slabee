package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.Flammability;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SoulFireBlock;
import net.minecraft.fluid.LavaFluid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LavaFluid.class)
abstract class LavaFluidMixin {
    @WrapOperation(method = "canLightFire", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/fluid/LavaFluid;hasBurnableBlock(Lnet/minecraft/world/WorldView;Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean adjacentFuel(LavaFluid lava, WorldView world, BlockPos target, Operation<Boolean> original,
                                 @Local Direction direction) {
        return slabee$hasFuel(lava, world, target, direction.getOpposite(), original);
    }

    @WrapOperation(method = "onRandomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/fluid/LavaFluid;hasBurnableBlock(Lnet/minecraft/world/WorldView;Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean fuelUnderAir(LavaFluid lava, WorldView world, BlockPos target, Operation<Boolean> original) {
        return slabee$hasFuel(lava, world, target, Direction.UP, original);
    }

    // 地表探索のバニラ呼び出しは床の座標を渡す。ハーフに載せる火は実際の設置座標で選ぶ。
    @WrapOperation(method = "onRandomTick", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/block/AbstractFireBlock;getState(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState fireAboveFuel(BlockView world, BlockPos base, Operation<BlockState> original) {
        var floor = world.getBlockState(base);
        var above = base.up();
        if (FireComponents.bottomSlab(floor) || floor.getBlock() instanceof AbstractDoubleSlabBlock
                || Flammability.singleSource(floor.getBlock()) != null || FireComponents.soulBase(world, above, floor)) {
            return original.call(world, above);
        }
        var fire = original.call(world, base);
        // 床の横だけにある縦ハーフを、一段上の火が触れたものとして扱わない。
        if (fire.isOf(Blocks.SOUL_FIRE) && !SoulFireBlock.isSoulBase(world.getBlockState(base.down()))) {
            return original.call(world, above);
        }
        return fire;
    }

    @Unique
    private static boolean slabee$hasFuel(LavaFluid lava, WorldView world, BlockPos pos, Direction face, Operation<Boolean> original) {
        if (world.isChunkLoaded(pos)) {
            var state = world.getBlockState(pos);
            if (state.getBlock() instanceof AbstractDoubleSlabBlock) return Flammability.lavaCanIgnite(world, pos, state, face);
            Block source = Flammability.singleSource(state.getBlock());
            if (source != null) return source.getDefaultState().isBurnable();
        }
        return original.call(lava, world, pos);
    }
}
