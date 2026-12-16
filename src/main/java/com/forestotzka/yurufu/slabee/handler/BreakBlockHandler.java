package com.forestotzka.yurufu.slabee.handler;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.component.PlayerBreaks;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

/**
 * プレイヤーがダブルハーフを壊すとき、バニラの破壊の代わりに {@link PlayerBreaks} でハーフ単位に壊す。
 * バニラの破壊は止める（false を返す）ので、ピグリン・道具の耐久値・統計・満腹度も {@link PlayerBreaks} が扱う。
 */
public class BreakBlockHandler {
    public static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (VanillaDoubleSlabs.movingPair(blockEntity)) return false;
            if (!(blockEntity instanceof AbstractDoubleSlabBlockEntity) && !VanillaDoubleSlabs.contains(state)) {
                return true;
            }
            if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer) {
                PlayerBreaks.breakAsPlayer(serverWorld, serverPlayer, pos);
            }
            return false;
        });
    }
}
