package com.forestotzka.yurufu.slabee.a1.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.Fluid;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlowableFluid.class)
abstract class ColumnSourceWater {
    // 高さの低いソウルサンドの上面から水が入り、発生源ごと消えるのを防ぐ。
    @Inject(method = "canFill", at = @At("HEAD"), cancellable = true)
    private void preserveSource(BlockView view, BlockPos pos, BlockState state, Fluid fluid, CallbackInfoReturnable<Boolean> ci) {
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock) || !fluid.isIn(FluidTags.WATER)) return;
        if (!view.getFluidState(pos.up()).isIn(FluidTags.WATER)) return;
        if (view.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity be) {
            BlockState top = be.getPositiveSlabState();
            BlockState other = be.getNegativeSlabState();
            if (top.isOf(ModBlocks.SOUL_SAND_SLAB) || top.isOf(ModBlocks.SOUL_SAND_VERTICAL_SLAB)
                    || other.isOf(ModBlocks.SOUL_SAND_VERTICAL_SLAB)) ci.setReturnValue(false);
        }
    }
}
