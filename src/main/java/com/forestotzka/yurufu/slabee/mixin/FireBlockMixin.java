package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.Flammability;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FireBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(FireBlock.class)
abstract class FireBlockMixin {
    @Shadow private int getBurnChance(BlockState state) { throw new AssertionError(); }
    @Shadow private int getSpreadChance(BlockState state) { throw new AssertionError(); }

    // 水没と Fabric のハーフ固有登録は先に判定される。表を引くときだけ元ブロックの現在値を使う。
    @ModifyExpressionValue(method = "getBurnChance(Lnet/minecraft/block/BlockState;)I", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/Object2IntMap;getInt(Ljava/lang/Object;)I", remap = false))
    private int singleBurnChance(int registered, BlockState state) {
        Block source = Flammability.singleSource(state.getBlock());
        return source == null ? registered : getBurnChance(source.getDefaultState());
    }

    @ModifyExpressionValue(method = "getSpreadChance", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/Object2IntMap;getInt(Ljava/lang/Object;)I", remap = false))
    private int singleSpreadChance(int registered, BlockState state) {
        Block source = Flammability.singleSource(state.getBlock());
        return source == null ? registered : getSpreadChance(source.getDefaultState());
    }

    @WrapOperation(method = "getBurnChance(Lnet/minecraft/world/WorldView;Lnet/minecraft/util/math/BlockPos;)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/block/FireBlock;getBurnChance(Lnet/minecraft/block/BlockState;)I"))
    private int adjacentBurnChance(FireBlock fire, BlockState state, Operation<Integer> original,
                                   WorldView world, BlockPos pos, @Local Direction direction) {
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return original.call(fire, state);
        return Flammability.burnChance(world, pos.offset(direction), state, direction.getOpposite());
    }

    // どちらのメソッドも offset の先がループ中の隣セル。床の先行チェックは別に扱う。
    @WrapOperation(method = {"areBlocksAroundFlammable", "getStateForPosition"},
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/util/math/BlockPos;offset(Lnet/minecraft/util/math/Direction;)Lnet/minecraft/util/math/BlockPos;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/block/FireBlock;isFlammable(Lnet/minecraft/block/BlockState;)Z"))
    private boolean adjacentFuel(FireBlock fire, BlockState state, Operation<Boolean> original,
                                 BlockView world, BlockPos pos, @Local Direction direction) {
        return slabee$hasFuel(fire, state, original, world, pos, direction);
    }

    @WrapOperation(method = "getStateForPosition", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/block/FireBlock;isFlammable(Lnet/minecraft/block/BlockState;)Z"))
    private boolean floorFuel(FireBlock fire, BlockState state, Operation<Boolean> original, BlockView world, BlockPos pos) {
        return slabee$hasFuel(fire, state, original, world, pos, Direction.DOWN);
    }

    @WrapOperation(method = "scheduledTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/FireBlock;isFlammable(Lnet/minecraft/block/BlockState;)Z"))
    private boolean agedFireFloor(FireBlock fire, BlockState state, Operation<Boolean> original,
                                  BlockState fireState, ServerWorld world, BlockPos pos) {
        return slabee$hasFuel(fire, state, original, world, pos, Direction.DOWN);
    }

    @Unique
    private static boolean slabee$hasFuel(FireBlock fire, BlockState state, Operation<Boolean> original,
                                          BlockView world, BlockPos pos, Direction direction) {
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return original.call(fire, state);
        return Flammability.burnChance(world, pos.offset(direction), state, direction.getOpposite()) > 0;
    }
}
