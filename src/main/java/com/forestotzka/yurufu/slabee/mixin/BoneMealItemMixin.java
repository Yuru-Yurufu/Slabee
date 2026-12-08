package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import net.minecraft.block.Blocks;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BoneMealItem.class)
abstract class BoneMealItemMixin {
    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void selectGrass(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return;
        ComponentLookup.resolve(world, pos, state).ifPresent(cell -> {
            if (cell.components().stream().anyMatch(ref -> ref.sourceBlock() == Blocks.GRASS_BLOCK)
                    && !GrassVegetation.grass(cell.selectByHit(context.getHitPos(), context.getSide()))) {
                cir.setReturnValue(ActionResult.PASS);
            }
        });
    }
}
