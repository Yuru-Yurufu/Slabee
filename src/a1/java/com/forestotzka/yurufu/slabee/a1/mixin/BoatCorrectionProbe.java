package com.forestotzka.yurufu.slabee.a1.mixin;

import com.forestotzka.yurufu.slabee.a1.BoatSample;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class BoatCorrectionProbe {
    @Inject(method = "onPlayerPositionLook", at = @At("RETURN"))
    private void positionCorrection(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        BoatSample.positionCorrection(MinecraftClient.getInstance());
    }
}
