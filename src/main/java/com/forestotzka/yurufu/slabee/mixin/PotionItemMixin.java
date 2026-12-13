package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PotionItem.class)
abstract class PotionItemMixin {
    @ModifyExpressionValue(method = "useOnBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState clickedSoil(BlockState state, ItemUsageContext ctx, @Share("soil") LocalRef<ComponentRef> soil) {
        var cell = ComponentLookup.resolve(ctx.getWorld(), ctx.getBlockPos(), state);
        if (cell.isEmpty()) return state;
        var half = cell.get().selectByHit(ctx.getHitPos(), ctx.getSide());
        soil.set(half);
        return half.sourceBlock() == null ? Blocks.AIR.getDefaultState() : half.sourceBlock().getDefaultState();
    }

    // Vanilla has checked the face, material tag and potion. Commit before exchanging the bottle.
    @ModifyExpressionValue(method = "useOnBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/component/type/PotionContentsComponent;matches(Lnet/minecraft/registry/entry/RegistryEntry;)Z"))
    private boolean commitSoil(boolean water, ItemUsageContext ctx, @Share("soil") LocalRef<ComponentRef> soil) {
        if (!water || soil.get() == null) return water;
        return ctx.getPlayer() != null && (!(ctx.getWorld() instanceof ServerWorld server)
                || SoilConversions.pour(server, soil.get(), MutationCause.pour(ctx.getPlayer(), ctx.getStack())));
    }

    @WrapOperation(method = "useOnBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;)Z"))
    private boolean keepPartner(World world, BlockPos pos, BlockState mud, Operation<Boolean> original,
                                  @Share("soil") LocalRef<ComponentRef> soil) {
        return soil.get() != null || original.call(world, pos, mud);
    }
}
