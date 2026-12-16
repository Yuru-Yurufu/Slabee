package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import com.forestotzka.yurufu.slabee.network.BreakOverlaySync;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.forestotzka.yurufu.slabee.component.WaxAdvancement;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.advancement.criterion.ItemCriterion;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerInteractionManager.class)
public class ServerPlayerInteractionManagerMixin {

    // アイテム使用成功時の既存の進捗判定に、変更前の銅を渡す。
    @WrapOperation(method = "interactBlock", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/advancement/criterion/ItemCriterion;trigger(Lnet/minecraft/server/network/ServerPlayerEntity;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/item/ItemStack;)V"))
    private void checkWaxAdvancement(ItemCriterion criterion, ServerPlayerEntity user, BlockPos pos, ItemStack stack,
                                     Operation<Void> original, @Local ItemUsageContext context) {
        var check = ((WaxAdvancement.Context) context).slabee$getWaxCheck();
        if (check == null) original.call(criterion, user, pos, stack);
        else check.run(() -> original.call(criterion, user, pos, stack));
    }

    @Shadow @Final protected ServerPlayerEntity player;
    @Shadow private boolean mining;
    @Shadow private BlockPos miningPos;
    @Shadow private boolean failedToMine;
    @Shadow private BlockPos failedMiningPos;
    @Shadow private int blockBreakingProgress;
    @Shadow private int startMiningTime;
    @Shadow private int tickCounter;

    @Unique private BlockState slabee$miningPair;
    @Unique private BlockState slabee$delayedPair;

    // Vanilla can finish a short mining attempt several ticks after receiving STOP.
    @Inject(method = "processBlockBreakingAction", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/network/ServerPlayerInteractionManager;failedMiningPos:Lnet/minecraft/util/math/BlockPos;"))
    private void rememberDelayedPair(BlockPos pos, PlayerActionC2SPacket.Action action, Direction direction,
                                     int height, int sequence, CallbackInfo ci) {
        slabee$delayedPair = slabee$miningPair;
    }

    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState checkMiningPair(ServerWorld world, BlockPos pos, Operation<BlockState> original) {
        BlockState actual = original.call(world, pos);
        BlockState expected = failedToMine ? slabee$delayedPair : slabee$miningPair;
        if (expected == null || actual == expected) return actual;
        // Let vanilla cancel this attempt as it does when the mined block disappears.
        if (failedToMine) world.setBlockBreakingInfo(player.getId(), pos, -1);
        return Blocks.AIR.getDefaultState();
    }

    // 採掘が受理されたときだけ、最初のバニラ進捗より先に側を届ける。
    @WrapOperation(method = "processBlockBreakingAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;setBlockBreakingInfo(ILnet/minecraft/util/math/BlockPos;I)V"))
    private void syncBreakAction(ServerWorld world, int miner, BlockPos pos, int stage, Operation<Void> original) {
        if (stage >= 0) {
            var state = world.getBlockState(pos);
            slabee$miningPair = VanillaDoubleSlabs.tracksMining(state, world, pos) ? state : null;
            BreakOverlaySync.start(player, pos, state);
            BreakOverlaySync.update(player, pos, stage);
        } else {
            BreakOverlaySync.end(player);
        }
        original.call(world, miner, pos, stage);
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void syncBreakTick(CallbackInfo ci) {
        BlockPos pos = failedToMine ? failedMiningPos : mining ? miningPos : null;
        BreakOverlaySync.update(player, pos, blockBreakingProgress);
    }

    @Inject(method = "setWorld", at = @At("HEAD"))
    private void endBreakOverlay(CallbackInfo ci) {
        BreakOverlaySync.end(player);
        slabee$miningPair = null;
        slabee$delayedPair = null;
    }

    @Unique
    private PlayerActionC2SPacket.Action currentAction = null;

    @Inject(method = "processBlockBreakingAction", at = @At("HEAD"))
    private void captureAction(BlockPos pos, PlayerActionC2SPacket.Action action, Direction direction, int worldHeight, int sequence, CallbackInfo ci) {
        this.currentAction = action;
    }

    // Run after vanilla's distance and height checks, before it credits time at the old position.
    @Inject(method = "processBlockBreakingAction", at = @At(value = "FIELD",
            target = "Lnet/minecraft/network/packet/c2s/play/PlayerActionC2SPacket$Action;STOP_DESTROY_BLOCK:Lnet/minecraft/network/packet/c2s/play/PlayerActionC2SPacket$Action;"),
            cancellable = true)
    private void rejectStaleStop(BlockPos pos, PlayerActionC2SPacket.Action action, Direction direction,
                                 int worldHeight, int sequence, CallbackInfo ci) {
        if (action == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK && slabee$miningPair != null && pos.equals(miningPos)
                && (!mining || player.getWorld().getBlockState(pos) != slabee$miningPair)) {
            mining = false;
            slabee$miningPair = null;
            startMiningTime = tickCounter;
            BreakOverlaySync.end(player);
            player.getServerWorld().setBlockBreakingInfo(player.getId(), pos, -1);
            player.networkHandler.sendPacket(new BlockUpdateS2CPacket(player.getWorld(), pos));
            ci.cancel();
        }
    }

    // While the button stays held, the client mines whatever comes next at this position without another START.
    @Inject(method = "processBlockBreakingAction", at = @At("RETURN"))
    private void forgetMiningPair(BlockPos pos, PlayerActionC2SPacket.Action action, Direction direction,
                                  int worldHeight, int sequence, CallbackInfo ci) {
        if (action == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK
                || action == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK) {
            slabee$miningPair = null;
        }
    }

    @Redirect(
            method = "processBlockBreakingAction",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/block/BlockState;calcBlockBreakingDelta(Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)F"
            )
    )
    private float redirectCalcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView world, BlockPos pos) {
        if (this.currentAction == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK && SlabeeUtils.isDoubleSlab(state)) {
            return 1.0F;
        } else {
            return state.calcBlockBreakingDelta(player, world, pos);
        }
    }
}
