package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.model.LoweredBlockModel;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.block.BlockModels;
import net.minecraft.client.render.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

@Mixin(BlockModels.class)
abstract class LoweredModelsMixin {
    @Unique private final Map<BakedModel, LoweredBlockModel> loweredModels = Collections.synchronizedMap(new IdentityHashMap<>());

    // 花タグはワールドごとに異なるので、モデルの焼き込み後に対象を選ぶ。
    @ModifyReturnValue(method = "getModel", at = @At("RETURN"))
    private BakedModel loweredModel(BakedModel original, BlockState state) {
        return LoweredBlocks.candidate(state) ? loweredModels.computeIfAbsent(original, LoweredBlockModel::new) : original;
    }

    @Inject(method = "setModels", at = @At("HEAD"))
    private void clearLoweredModels(CallbackInfo ci) {
        loweredModels.clear();
    }
}
