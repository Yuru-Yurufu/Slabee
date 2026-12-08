package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import com.forestotzka.yurufu.slabee.handler.PredictedPlantBreaks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.particle.BlockDustParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(ParticleManager.class)
public abstract class ParticleManagerMixin {
    @Shadow protected ClientWorld world;

    @Shadow public abstract void addParticle(Particle particle);

    @WrapOperation(method = "addBlockBreakParticles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;getOutlineShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape brokenPlantShape(BlockState state, BlockView view, BlockPos pos, Operation<VoxelShape> original) {
        VoxelShape shape = original.call(state, view, pos);
        return ((PredictedPlantBreaks)world).slabee$wasLowered(pos, state)
                ? shape.offset(0, -LoweredPlants.DROP, 0) : LoweredPlants.outline(view, pos, state, shape);
    }

    @WrapOperation(method = "addBlockBreakingParticles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;getOutlineShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape plantParticleShape(BlockState state, BlockView view, BlockPos pos, Operation<VoxelShape> original) {
        return LoweredPlants.outline(view, pos, state, original.call(state, view, pos));
    }

    @Inject(
            method = "addBlockBreakingParticles",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/ParticleManager;addParticle(Lnet/minecraft/client/particle/Particle;)V"
            ),
            cancellable = true,
            locals = LocalCapture.CAPTURE_FAILSOFT
    )
    private void addBlockBreakingParticles(BlockPos pos, Direction direction, CallbackInfo cir, BlockState blockState, int i, int j, int k, float f, Box box, double d, double e, double g) {
        if (SlabeeUtils.isDoubleSlab(blockState)) {
            BlockEntity blockEntity = world.getBlockEntity(pos);
            BlockState particleState;

            if (blockEntity instanceof DoubleSlabBlockEntity entity) {
                if ((e - j) > 0.5) {
                    particleState = entity.getPositiveSlabState();
                } else {
                    particleState = entity.getNegativeSlabState();
                }
            } else if (blockEntity instanceof DoubleVerticalSlabBlockEntity entity) {
                if ((blockState.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.X && (d - i) > 0.5) || (blockState.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.Z && (g - k) > 0.5)) {
                    particleState = entity.getPositiveSlabState();
                } else {
                    particleState = entity.getNegativeSlabState();
                }
            } else {
                return;
            }

            addParticle(new BlockDustParticle(this.world, d, e, g, 0.0, 0.0, 0.0, particleState, pos).move(0.2F).scale(0.6F));
            cir.cancel();
        }
    }
}
