package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Burst;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractBlock.AbstractBlockState.class)
abstract class BurstNeighborMixin {
    @Inject(method = "neighborUpdate", at = @At("HEAD"))
    private void neighbor(World world, BlockPos pos, Block block, BlockPos from, boolean notify, CallbackInfo ci) {
        if (world instanceof ServerWorld server) B4Burst.neighbor(server, pos, from);
    }
}
