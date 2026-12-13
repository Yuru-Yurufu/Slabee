package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import com.forestotzka.yurufu.slabee.component.SoilSurface;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.HoeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HoeItem.class)
abstract class HoeItemMixin {
    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void tillHalf(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        var cell = ComponentLookup.resolve(world, pos);
        if (cell.isEmpty()) return;
        var half = cell.get().selectByHit(context.getHitPos(), context.getSide());
        Block source = half.sourceBlock();
        boolean rooted = source == Blocks.ROOTED_DIRT;
        Block target;
        if (rooted || source == Blocks.COARSE_DIRT) target = Blocks.DIRT;
        else if (source == Blocks.GRASS_BLOCK || source == Blocks.DIRT || source == Blocks.DIRT_PATH) target = Blocks.FARMLAND;
        else return;

        if (!rooted && (context.getSide() == Direction.DOWN || !SoilSurface.exposed(half)
                || !SoilSurface.pathSpace(world, pos, half.state(), true))) return;
        var player = context.getPlayer();
        if (world instanceof ServerWorld server) {
            var result = ComponentMutations.replaceComponent(server, half, target, MutationCause.itemUse(player, context.getStack()));
            if (!result.changed()) {
                cir.setReturnValue(ActionResult.PASS);
                return;
            }
            if (rooted) Block.dropStack(server, pos, context.getSide(), new ItemStack(Items.HANGING_ROOTS));
            if (player != null) context.getStack().damage(1, player, LivingEntity.getSlotForHand(context.getHand()));
        }
        world.playSound(player, pos, SoundEvents.ITEM_HOE_TILL, SoundCategory.BLOCKS, 1, 1);
        cir.setReturnValue(ActionResult.success(world.isClient));
    }
}
