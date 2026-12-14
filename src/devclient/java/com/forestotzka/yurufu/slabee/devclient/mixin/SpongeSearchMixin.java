package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Sponge;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.Predicate;

@Mixin(BlockPos.class)
abstract class SpongeSearchMixin {
    @WrapOperation(method = "iterateRecursively", at = @At(value = "INVOKE",
            target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
    private static boolean countVisit(Predicate<?> predicate, Object pos, Operation<Boolean> test) {
        boolean accepted = test.call(predicate, pos);
        B4Sponge.visit((BlockPos) pos, accepted);
        return accepted;
    }
}
