package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.gametest.ReplacementProbe;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.advancement.criterion.ItemCriterion;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemCriterion.class)
abstract class ToolCriterionMixin {
    @Inject(method = "trigger", at = @At("HEAD"))
    private void count(ServerPlayerEntity player, BlockPos pos, ItemStack stack, CallbackInfo ci) {
        var probe = ReplacementProbe.at(player.getWorld(), pos);
        if (probe != null && (Object)this == Criteria.ITEM_USED_ON_BLOCK) probe.toolCriteria++;
    }
}
