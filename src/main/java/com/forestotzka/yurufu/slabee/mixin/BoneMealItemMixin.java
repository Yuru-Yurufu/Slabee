package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BoneMealItem.class)
abstract class BoneMealItemMixin {
    @WrapOperation(method = "useOnBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/item/BoneMealItem;useOnFertilizable(Lnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean fertilizeHit(ItemStack stack, World world, BlockPos pos, Operation<Boolean> original, ItemUsageContext context) {
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return original.call(stack, world, pos);
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return false;
        var selected = cell.get().selectByHit(context.getHitPos(), context.getSide());
        return SoilVegetation.withHit(selected, () -> original.call(stack, world, pos));
    }

    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void selectGrass(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)) return;
        ComponentLookup.resolve(world, pos, state).ifPresent(cell -> {
            var selected = cell.selectByHit(context.getHitPos(), context.getSide());
            if (!SoilVegetation.soil(selected.sourceBlock()) && cell.components().stream().anyMatch(ref -> ref.sourceBlock() == Blocks.GRASS_BLOCK)
                    && !GrassVegetation.grass(selected)) {
                cir.setReturnValue(ActionResult.PASS);
            }
        });
    }
}
