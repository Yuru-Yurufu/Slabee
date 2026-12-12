package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.Flammability;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.fluid.LavaFluid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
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
