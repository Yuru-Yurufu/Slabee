package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PointedDripstoneBlock.class)
abstract class DripstoneSoilMixin {
    // The fluid record is also used by vanilla's drip particles. Keep its dimension and fluid checks.
    @WrapOperation(method = "method_33279", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private static BlockState sampleMud(World world, BlockPos pos, Operation<BlockState> original) {
        var real = original.call(world, pos);
        return SoilConversions.drainedMud(world, pos, real) == null ? real : Blocks.MUD.getDefaultState();
    }

    @Inject(method = "dripTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;)Z"),
            cancellable = true)
    private static void drainHalf(BlockState spike, ServerWorld world, BlockPos root, float roll, CallbackInfo ci,
                                  @Local(ordinal = 1) BlockPos tip) {
        // dripTick only runs this branch on the topmost stalactite, after locating a valid tip.
        BlockPos pos = root.up(2);
        var state = world.getBlockState(pos);
        if (state.isOf(Blocks.MUD)) return;
        var half = SoilConversions.drainedMud(world, pos, state);
        if (half != null) {
            var result = ComponentMutations.replaceComponent(world, half, Blocks.CLAY, MutationCause.natural());
            if (result.changed()) {
                Block.pushEntitiesUpBeforeBlockChange(half.state(), result.replaced().getFirst().state(), world, pos);
                world.syncWorldEvent(WorldEvents.POINTED_DRIPSTONE_DRIPS, tip, 0);
            }
        }
        ci.cancel();
    }
}
