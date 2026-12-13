package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.Degradable;
import net.minecraft.block.Oxidizable;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Degradable.class)
interface DegradableMixin {
    // 1セルにつき若い方の素材を返す。若い銅による中止も、バニラの走査順のまま。
    @WrapOperation(method = "tryDegrade", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState slabee$copperNeighbor(ServerWorld world, BlockPos pos, Operation<BlockState> original,
                                            @Share("split") LocalIntRef split) {
        if (!((Object)this instanceof Oxidizable source)) return original.call(world, pos);
        if (!world.isChunkLoaded(pos)) return Blocks.VOID_AIR.getDefaultState();
        var state = original.call(world, pos);
        if (state.getBlock() instanceof VerticalSlabBlock) {
            var material = ModBlockMap.verticalSlabToOriginal(state.getBlock());
            return material instanceof Oxidizable ? material.getDefaultState() : state;
        }
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return state;
        var cell = ComponentLookup.resolve(world, pos, state).orElse(null);
        if (cell == null) return state;
        var first = cell.components().getFirst().sourceBlock();
        var second = cell.components().getLast().sourceBlock();
        if (!(first instanceof Oxidizable a)) return second instanceof Oxidizable ? second.getDefaultState() : state;
        if (!(second instanceof Oxidizable b)) return first.getDefaultState();
        var ageA = a.getDegradationLevel();
        var ageB = b.getDegradationLevel();
        boolean firstYounger = ageA.compareTo(ageB) <= 0;
        var younger = firstYounger ? ageA : ageB;
        var older = firstYounger ? ageB : ageA;
        if (younger == source.getDegradationLevel() && older.compareTo(younger) > 0) split.set(split.get() + 1);
        return (firstYounger ? first : second).getDefaultState();
    }

    // 同段階と古い銅が1枚ずつのセルだけ、同段階として数えた1個のうち0.5個を古い側へ移す。
    @ModifyVariable(method = "tryDegrade", at = @At("STORE"), ordinal = 0)
    private float slabee$olderRatio(float vanilla, @Share("split") LocalIntRef split,
                                   @Local(ordinal = 1) int same, @Local(ordinal = 2) int older) {
        return split.get() == 0 ? vanilla : (older + 1 + .5F * split.get()) / (older + same + 1);
    }
}
