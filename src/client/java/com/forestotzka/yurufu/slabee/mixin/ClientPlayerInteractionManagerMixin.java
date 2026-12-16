package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.component.BreakTargeting;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import com.forestotzka.yurufu.slabee.handler.ClientBreakOverlays;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.SequencedPacketCreator;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin implements ClientPlayerInteractionManagerAccessor {
    @Shadow public abstract boolean breakBlock(BlockPos pos);

    @Shadow protected abstract void sendSequencedPacket(ClientWorld world, SequencedPacketCreator packetCreator);

    @Shadow public abstract int getBlockBreakingProgress();

    @Shadow protected abstract boolean isCurrentlyBreaking(BlockPos pos);

    @Shadow public abstract void cancelBlockBreaking();

    @Shadow public abstract boolean attackBlock(BlockPos pos, Direction direction);

    @Shadow private boolean breakingBlock;
    @Unique private BlockState slabee$miningPair;

    @Inject(method = "method_41930", at = @At("HEAD"))
    private void rememberPair(BlockState state, BlockPos pos, Direction side, int sequence,
                              CallbackInfoReturnable<Packet<?>> cir) {
        slabee$miningPair = ClientBreakOverlays.supportsVanillaPairs()
                && VanillaDoubleSlabs.tracksMining(state, client.world, pos) ? state : null;
    }

    @Shadow @Final private MinecraftClient client;

    @Inject(method = "updateBlockBreakingProgress", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerInteractionManager;syncSelectedSlot()V",
            shift = At.Shift.AFTER
    ), cancellable = true)
    private void updateBlockBreakingProgress(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        World world = client.world;
        if (world == null) return;

        BlockState blockState = world.getBlockState(pos);
        if (breakingBlock && slabee$miningPair != null && pos.equals(getCurrentBreakingPos()) && blockState != slabee$miningPair) {
            cancelBlockBreaking();
            slabee$miningPair = null;
            // Cancelling keeps the position, so vanilla would go on without telling the server about the new block.
            cir.setReturnValue(attackBlock(pos, direction));
            return;
        }
        if (SlabeeUtils.isDoubleSlab(blockState)) {
            BlockState topSlab;
            BlockState bottomSlab;
            if (world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity) {
                topSlab = Objects.requireNonNull(entity).getPositiveSlabState();
                bottomSlab = Objects.requireNonNull(entity).getNegativeSlabState();
            } else {
                return;
            }

            float blockBreakingSoundCooldown = this.getBlockBreakingSoundCooldown();
            int blockBreakingCooldown = this.getBlockBreakingCooldown();
            float currentBreakingProgress = this.getCurrentBreakingProgress();

            if (blockBreakingCooldown <= 0 && !(getGameMode().isCreative() && client.world.getWorldBorder().contains(pos)) && this.isCurrentlyBreaking(pos)) {
                currentBreakingProgress = currentBreakingProgress + blockState.calcBlockBreakingDelta(client.player, Objects.requireNonNull(client.player).getWorld(), pos);

                if (blockBreakingSoundCooldown % 4.0F == 0.0F) {
                    SoundManager soundManager = client.getSoundManager();

                    if (client.player.isSneaking()) {
                        ComponentLookup.resolve(world, pos, blockState).ifPresent(cell ->
                                playSound(soundManager, BreakTargeting.select(client.player, cell).state().getSoundGroup(), world, pos));
                    } else {
                        playSound(soundManager, topSlab.getSoundGroup(), world, pos);
                        if (topSlab.getBlock() != bottomSlab.getBlock()) {
                            playSound(soundManager, bottomSlab.getSoundGroup(), world, pos);
                        }
                    }
                }

                blockBreakingSoundCooldown++;
                client.getTutorialManager().onBlockBreaking(client.world, pos, blockState, MathHelper.clamp(currentBreakingProgress, 0.0F, 1.0F));
                if (currentBreakingProgress >= 1.0F) {
                    this.breakingBlock = false;
                    this.sendSequencedPacket(client.world, sequence -> {
                        this.breakBlock(pos);
                        return new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, pos, direction, sequence);
                    });
                    currentBreakingProgress = 0.0F;
                    blockBreakingSoundCooldown = 0.0F;
                    blockBreakingCooldown = 5;
                }

                setBlockBreakingSoundCooldown(blockBreakingSoundCooldown);
                setBlockBreakingCooldown(blockBreakingCooldown);
                setCurrentBreakingProgress(currentBreakingProgress);

                client.world.setBlockBreakingInfo(client.player.getId(), getCurrentBreakingPos(), this.getBlockBreakingProgress());

                cir.setReturnValue(true);
                cir.cancel();
            }
        }
    }

    @Unique
    private void playSound(SoundManager soundManager, BlockSoundGroup soundGroup, World world, BlockPos pos) {
        soundManager.play(new PositionedSoundInstance(
                soundGroup.getHitSound(),
                SoundCategory.BLOCKS,
                (soundGroup.getVolume() + 1.0F) / 8.0F,
                soundGroup.getPitch() * 0.5F,
                world.random,
                pos
        ));
    }

    @Inject(
            method = "breakBlock",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/block/Block;onBreak(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/entity/player/PlayerEntity;)Lnet/minecraft/block/BlockState;",
                    shift = At.Shift.BEFORE
            ),
            cancellable = true
    )
    private void onBreakBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        // スニーク中は、サーバーと同じ計算（BreakTargeting・stateAfterRemoval）で残る側を先に表示する
        World world = client.world;
        ClientPlayerEntity player = client.player;
        if (world == null || player == null) return;
        BlockState blockState = world.getBlockState(pos);
        if (blockState.isOf(Blocks.MOVING_PISTON) && ClientBreakOverlays.supportsVanillaPairs()
                && VanillaDoubleSlabs.movingPair(world.getBlockEntity(pos))) {
            cir.setReturnValue(false);
            return;
        }
        if (!ClientBreakOverlays.canSplit(blockState)) return;
        boolean vanillaPair = !blockState.hasBlockEntity();
        if (!vanillaPair && !player.isSneaking()) return;
        BlockState stayState = Blocks.AIR.getDefaultState();
        if (player.isSneaking()) {
            var cell = ComponentLookup.resolveHalves(world, pos, blockState).orElse(null);
            if (cell == null) return;
            stayState = ComponentMutations.stateAfterRemoval(world, cell, BreakTargeting.select(player, cell));
        }
        // The server sends the break sound and particles for the selected half (or both).
        if (!vanillaPair) blockState.getBlock().onBreak(world, pos, blockState, player);

        boolean bl = world.setBlockState(pos, stayState, 11);
        if (bl) {
            blockState.getBlock().onBroken(world, pos, blockState);
        }
        cir.setReturnValue(bl);
        cir.cancel();
    }
}
