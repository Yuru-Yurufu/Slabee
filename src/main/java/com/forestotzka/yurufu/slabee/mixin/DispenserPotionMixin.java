package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.block.dispenser.DispenserBehavior$10")
abstract class DispenserPotionMixin {
    @WrapOperation(method = "dispenseSilently", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isIn(Lnet/minecraft/registry/tag/TagKey;)Z"))
    private boolean pour(BlockState state, TagKey<Block> tag, Operation<Boolean> original,
                         @Local(argsOnly = true) BlockPointer pointer, @Local(argsOnly = true) ItemStack stack,
                         @Share("poured") LocalBooleanRef poured) {
        Direction facing = pointer.state().get(DispenserBlock.FACING);
        BlockPos pos = pointer.pos().offset(facing);
        var cell = ComponentLookup.resolve(pointer.world(), pos, state);
        if (cell.isEmpty()) return original.call(state, tag);
        Direction face = facing.getOpposite();
        var hit = Vec3d.ofCenter(pos).add(Vec3d.of(face.getVector()).multiply(.5));
        var half = cell.get().selectByHit(hit, face);
        poured.set(SoilConversions.pour(pointer.world(), half, MutationCause.pour(null, stack)));
        return poured.get();
    }

    @WrapOperation(method = "dispenseSilently", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;)Z"))
    private boolean keepPartner(ServerWorld world, BlockPos pos, BlockState mud, Operation<Boolean> original,
                                  @Share("poured") LocalBooleanRef poured) {
        return poured.get() || original.call(world, pos, mud);
    }
}
