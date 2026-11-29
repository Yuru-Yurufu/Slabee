package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Probe;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.chunk.BlockEntityTickInvoker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** B4 の測定用：サーバー側で Block Entity の tick にかかった時間と、tick する Block Entity の数を数える（開発専用） */
@Mixin(World.class)
public abstract class WorldBlockEntityTickMixin {
    @Shadow @Final protected List<BlockEntityTickInvoker> blockEntityTickers;

    private long slabee$b4Start;

    @Inject(method = "tickBlockEntities", at = @At("HEAD"))
    private void slabee$b4Head(CallbackInfo ci) {
        if (B4Probe.enabled && (Object) this instanceof ServerWorld) {
            slabee$b4Start = System.nanoTime();
        }
    }

    @Inject(method = "tickBlockEntities", at = @At("RETURN"))
    private void slabee$b4Return(CallbackInfo ci) {
        if (B4Probe.enabled && (Object) this instanceof ServerWorld) {
            B4Probe.onBlockEntityTick(System.nanoTime() - slabee$b4Start, blockEntityTickers.size());
        }
    }
}
