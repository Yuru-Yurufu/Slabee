package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Sponge;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FluidBlock.class)
abstract class SpongeDrainMixin {
    @Inject(method = "tryDrainFluid", at = @At("HEAD"))
    private void countDrain(PlayerEntity player, WorldAccess world, BlockPos pos, BlockState state,
                            CallbackInfoReturnable<ItemStack> cir) {
        B4Sponge.drain(pos, true);
    }
}
