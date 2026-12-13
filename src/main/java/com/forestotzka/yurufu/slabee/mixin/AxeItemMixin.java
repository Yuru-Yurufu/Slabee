package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.ComponentToolActions;
import net.minecraft.block.Block;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(AxeItem.class)
abstract class AxeItemMixin {
    @Shadow @Final protected static Map<Block, Block> STRIPPED_BLOCKS;

    // 盾によるキャンセルを通過した操作だけ受け取る。
    @Inject(method = "useOnBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/item/AxeItem;tryStrip(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/block/BlockState;)Ljava/util/Optional;"), cancellable = true)
    private void useOnHalves(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var result = ComponentToolActions.axe(context, STRIPPED_BLOCKS);
        if (result.isAccepted()) cir.setReturnValue(result);
    }
}
