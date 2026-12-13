package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.WaxAdvancement;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.predicate.BlockPredicate;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockPredicate.class)
abstract class WaxBlockPredicateMixin {
    @WrapOperation(method = "test(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/util/math/BlockPos;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/predicate/BlockPredicate;testState(Lnet/minecraft/block/BlockState;)Z"))
    private boolean testWaxSource(BlockPredicate predicate, BlockState state, Operation<Boolean> original,
                                  ServerWorld world, BlockPos pos) {
        var sources = WaxAdvancement.sourcesFor(predicate, world, pos);
        if (sources.isEmpty()) return original.call(predicate, state);
        for (var source : sources) {
            if (original.call(predicate, source.getDefaultState())) return true;
        }
        return false;
    }
}
