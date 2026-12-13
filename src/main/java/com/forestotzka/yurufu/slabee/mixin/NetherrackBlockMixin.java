package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.*;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NetherrackBlock.class)
abstract class NetherrackBlockMixin {
    @WrapOperation(method = "isFertilizable", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isIn(Lnet/minecraft/registry/tag/TagKey;)Z"))
    private boolean neighboringBed(BlockState state, TagKey<Block> tag, Operation<Boolean> original,
                                   @Local(argsOnly = true) WorldView world, @Local(ordinal = 1) BlockPos neighbor) {
        return original.call(state, tag) || SoilVegetation.exposed(world, neighbor, state, SoilVegetation::nylium);
    }

    @WrapOperation(method = "grow", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isOf(Lnet/minecraft/block/Block;)Z"))
    private boolean neighboringColor(BlockState state, Block color, Operation<Boolean> original,
                                     @Local(argsOnly = true) ServerWorld world, @Local(ordinal = 1) BlockPos neighbor) {
        return original.call(state, color) || SoilVegetation.exposed(world, neighbor, state, b -> b == color);
    }

    @WrapOperation(method = "grow", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;I)Z"))
    private boolean replaceHalf(ServerWorld world, BlockPos pos, BlockState color, int flags, Operation<Boolean> original) {
        var half = SoilVegetation.selectedAt(pos);
        if (half == null || half.sourceBlock() != Blocks.NETHERRACK) return original.call(world, pos, color, flags);
        return ComponentMutations.replaceComponent(world, half, color.getBlock(), MutationCause.natural()).changed();
    }
}
