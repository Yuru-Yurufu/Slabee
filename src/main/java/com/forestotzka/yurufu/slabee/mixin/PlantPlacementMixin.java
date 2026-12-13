package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.SaplingBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractBlock.AbstractBlockState.class)
abstract class PlantPlacementMixin {
    @Shadow protected abstract BlockState asBlockState();

    @Inject(method = "canPlaceAt", at = @At("HEAD"), cancellable = true)
    private void grassSlabFloor(WorldView world, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState state = asBlockState();
        if (!LoweredPlants.grassOrFlower(state) && !(state.getBlock() instanceof PlantBlock && state.isIn(BlockTags.FLOWERS))
                && !(state.getBlock() instanceof SaplingBlock) && !state.isIn(BlockTags.SAPLINGS)) return;
        if (LoweredPlants.upper(state) || state.getOrEmpty(Properties.HANGING).orElse(false)) return;
        BlockState bed = world.getBlockState(pos.down());
        if (bed.isOf(ModBlocks.GRASS_SLAB) && LoweredPlants.floor(bed)) {
            cir.setReturnValue(LoweredPlants.supported(world, pos, state, bed));
        }
    }
}
