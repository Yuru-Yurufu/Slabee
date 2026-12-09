package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import com.forestotzka.yurufu.slabee.model.LoweredPlantModel;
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
abstract class PlantModelsMixin {
    @Unique private final Map<BakedModel, LoweredPlantModel> wrappedPlants = Collections.synchronizedMap(new IdentityHashMap<>());

    // 花タグはワールドごとに異なるので、モデルの焼き込み後に対象を選ぶ。
    @ModifyReturnValue(method = "getModel", at = @At("RETURN"))
    private BakedModel plantModel(BakedModel original, BlockState state) {
        return LoweredPlants.candidate(state) ? wrappedPlants.computeIfAbsent(original, LoweredPlantModel::new) : original;
    }

    @Inject(method = "setModels", at = @At("HEAD"))
    private void clearPlantModels(CallbackInfo ci) {
        wrappedPlants.clear();
    }
}
