package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.MushroomFaces;
import net.minecraft.block.BlockState;
import net.minecraft.block.MushroomBlock;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MushroomBlock.class)
abstract class MushroomBlockMixin {
    @Inject(method = "getPlacementState", at = @At("RETURN"), cancellable = true)
    private void slabee$placeAgainstHalves(ItemPlacementContext ctx, CallbackInfoReturnable<BlockState> cir) {
        BlockState state = cir.getReturnValue();
        for (Direction face : Direction.values()) {
            BlockPos pos = ctx.getBlockPos().offset(face);
            BlockState neighbor = ctx.getWorld().getBlockState(pos);
            if (MushroomFaces.isHalf(neighbor.getBlock()) || neighbor.getBlock() instanceof AbstractDoubleSlabBlock) {
                state = MushroomFaces.contact(state, face, neighbor, ctx.getWorld(), pos);
            }
        }
        cir.setReturnValue(state);
    }

    @Inject(method = "getStateForNeighborUpdate", at = @At("RETURN"), cancellable = true)
    private void slabee$touchHalf(BlockState state, Direction face, BlockState neighbor, WorldAccess world,
                                 BlockPos pos, BlockPos neighborPos, CallbackInfoReturnable<BlockState> cir) {
        if (MushroomFaces.isHalf(neighbor.getBlock()) || neighbor.getBlock() instanceof AbstractDoubleSlabBlock) {
            cir.setReturnValue(MushroomFaces.contact(cir.getReturnValue(), face, neighbor, world, neighborPos));
        }
    }
}
