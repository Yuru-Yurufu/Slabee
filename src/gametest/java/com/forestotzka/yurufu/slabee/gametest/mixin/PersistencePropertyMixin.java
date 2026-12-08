package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.block.DirtPathSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 実チャンクでも固有状態を検証するためのテスト用 property。配布するハーフには追加しない。 */
@Mixin(SlabBlock.class)
abstract class PersistencePropertyMixin {
    @Inject(method = "appendProperties", at = @At("TAIL"))
    private void addOwnedProperty(StateManager.Builder<Block, BlockState> builder, CallbackInfo ci) {
        if ((Object)this instanceof DirtPathSlabBlock) builder.add(Properties.PERSISTENT);
    }
}
