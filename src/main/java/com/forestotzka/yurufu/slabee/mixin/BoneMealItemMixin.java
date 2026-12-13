package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.Blocks;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BoneMealItem.class)
abstract class BoneMealItemMixin {
    @WrapMethod(method = "useOnBlock")
    private ActionResult fertilizeHit(ItemUsageContext context, Operation<ActionResult> original) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return original.call(context);
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return original.call(context);
        var selected = cell.get().selectByHit(context.getHitPos(), context.getSide());
        if (!SoilVegetation.soil(selected.sourceBlock()) && !GrassVegetation.grass(selected)
                && cell.get().components().stream().anyMatch(ref -> ref.sourceBlock() == Blocks.GRASS_BLOCK)) {
            return ActionResult.PASS;
        }
        return SoilVegetation.withHit(selected, () -> original.call(context));
    }
}
