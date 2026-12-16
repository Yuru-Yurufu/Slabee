package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.block.*;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.gen.feature.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

@Mixin(VegetationPatchFeature.class)
abstract class MossPatchMixin {
    @WrapOperation(method = "placeGroundAndGetPositions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isSideSolidFullSquare(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Direction;)Z"))
    private boolean mossSurface(BlockState floor, BlockView world, BlockPos pos, Direction side, Operation<Boolean> original,
                                @Local(argsOnly = true) VegetationPatchFeatureConfig config) {
        return original.call(floor, world, pos, side) || (world instanceof ServerWorld && side == Direction.UP
                && config.replaceable.equals(BlockTags.MOSS_REPLACEABLE) && SoilVegetation.exposed(world, pos, floor,
                b -> b != null && (b == Blocks.MOSS_BLOCK || b.getDefaultState().isIn(config.replaceable))));
    }

    @WrapOperation(method = "placeGround", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/StructureWorldAccess;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState mossMaterial(StructureWorldAccess world, BlockPos pos, Operation<BlockState> original,
                                    @Local(argsOnly = true) Predicate<BlockState> replaceable, @Local BlockState target,
                                    @Share("ground") LocalRef<ComponentRef> chosen) {
        var real = original.call(world, pos);
        chosen.set(null);
        if (!(world instanceof ServerWorld server) || !target.isOf(Blocks.MOSS_BLOCK)) return real;
        var cell = ComponentLookup.resolveHalves(world, pos, real);
        if (cell.isEmpty()) return real;
        // A patch starting on a mixed moss bed must keep the other half even if it is replaceable.
        var exposed = cell.get().components().stream().filter(SoilSurface::exposed).toList();
        for (var half : exposed) if (half.sourceBlock() == Blocks.MOSS_BLOCK) return target;
        var eligible = exposed.stream().filter(ref -> ref.sourceBlock() != null && replaceable.test(ref.sourceBlock().getDefaultState())).toList();
        if (eligible.isEmpty()) return Blocks.AIR.getDefaultState();
        var half = SpreadingSoil.select(server, pos, eligible);
        chosen.set(half);
        return half.sourceBlock().getDefaultState();
    }

    @WrapOperation(method = "placeGround", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/StructureWorldAccess;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;I)Z"))
    private boolean mossHalf(StructureWorldAccess world, BlockPos pos, BlockState state, int flags, Operation<Boolean> original,
                             @Share("ground") LocalRef<ComponentRef> chosen) {
        var half = chosen.get();
        return half == null ? original.call(world, pos, state, flags)
                : ComponentMutations.replaceComponent((ServerWorld)world, half, state.getBlock(), MutationCause.natural()).changed();
    }
}
