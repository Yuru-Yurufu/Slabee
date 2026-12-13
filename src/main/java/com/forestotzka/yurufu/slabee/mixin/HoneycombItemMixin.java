package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.ComponentToolActions;
import net.minecraft.item.HoneycombItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HoneycombItem.class)
abstract class HoneycombItemMixin {
    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void waxHalves(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var result = ComponentToolActions.wax(context);
        if (result.isAccepted()) cir.setReturnValue(result);
    }
}
