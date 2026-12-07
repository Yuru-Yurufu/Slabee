package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.*;
import net.minecraft.block.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.ShovelItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(ShovelItem.class)
abstract class ShovelItemMixin {
    @Shadow @Final protected static Map<Block, BlockState> PATH_STATES;

    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void flattenHalf(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        if (context.getSide() == Direction.DOWN) return;
        var cell = ComponentLookup.resolve(world, pos);
        if (cell.isEmpty()) return;
        var ref = cell.get().selectByHit(context.getHitPos(), context.getSide());
        if (ref.sourceBlock() == null || PATH_STATES.get(ref.sourceBlock()) != Blocks.DIRT_PATH.getDefaultState()
                || !SoilSurface.exposed(ref) || !SoilSurface.pathSpace(world, pos, ref.state(), true)) return;
        var player = context.getPlayer();
        if (world instanceof ServerWorld server) {
            if (!ComponentMutations.replaceComponent(server, ref, Blocks.DIRT_PATH, MutationCause.itemUse(player, context.getStack())).changed()) {
                cir.setReturnValue(ActionResult.PASS);
                return;
            }
            if (player != null) context.getStack().damage(1, player, LivingEntity.getSlotForHand(context.getHand()));
        }
        world.playSound(player, pos, SoundEvents.ITEM_SHOVEL_FLATTEN, SoundCategory.BLOCKS, 1, 1);
        cir.setReturnValue(ActionResult.success(world.isClient));
    }
}
