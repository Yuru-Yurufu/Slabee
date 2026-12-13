package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.forestotzka.yurufu.slabee.ClickPositionTracker;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.shape.VoxelShape;

import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.entity.Entity;
import com.forestotzka.yurufu.slabee.component.SupportContact;
import java.util.Objects;

import static com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock.AXIS;

@Mixin(Block.class)
public abstract class BlockMixin {

    @ModifyArg(method = "onLandedUpon", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;handleFallDamage(FFLnet/minecraft/entity/damage/DamageSource;)Z"), index = 1)
    private float hayLanding(float multiplier, @Local(argsOnly = true) BlockState state,
                             @Local(argsOnly = true) BlockPos pos,
                             @Local(argsOnly = true) Entity entity) {
        return SupportContact.landedOnHay(entity, pos, state) ? .2F : multiplier;
    }

    @Shadow
    public abstract BlockState getDefaultState();

    @WrapOperation(method = "pushEntitiesUpBeforeBlockChange", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;getCollisionShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/util/shape/VoxelShape;"))
    private static VoxelShape accumulatingSnowShape(BlockState state, BlockView world, BlockPos pos, Operation<VoxelShape> original) {
        var shape = original.call(state, world, pos);
        return state.isOf(Blocks.SNOW) ? LoweredBlocks.outline(world, pos, state, shape) : shape;
    }

    // A lowered layer cannot hide an adjacent face at its original grid height.
    @WrapOperation(method = "shouldDrawSide", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isOpaque()Z"))
    private static boolean coverOcclusion(BlockState neighbor, Operation<Boolean> original, BlockState state,
                                          BlockView world, BlockPos pos, Direction side, BlockPos otherPos) {
        if (!original.call(neighbor)) return false;
        // A Double's cached outer state cannot describe the visible strip above its mud half.
        if (side != Direction.UP && neighbor.getBlock() instanceof AbstractDoubleSlabBlock
                && world.getBlockEntityRenderData(otherPos) instanceof DoubleSlabRenderData halves && halves.exposesMud()) return false;
        return !(LoweredBlocks.cover(neighbor) && LoweredBlocks.lowered(world, otherPos, neighbor));
    }

    @Inject(method = "getPickStack", at= @At("HEAD"), cancellable = true)
    public void getPickStack(WorldView world, BlockPos pos, BlockState state, CallbackInfoReturnable<ItemStack> cir) {
        if (state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
            Identifier slabId;
            DoubleSlabBlockEntity blockEntity = (DoubleSlabBlockEntity) world.getBlockEntity(pos);
            if (ClickPositionTracker.clickUpperHalf) {
                slabId = Objects.requireNonNull(blockEntity).getPositiveSlabId();
            } else {
                slabId = Objects.requireNonNull(blockEntity).getNegativeSlabId();
            }
            cir.setReturnValue(new ItemStack(Registries.ITEM.get(slabId)));
            cir.cancel();
        } else if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            Identifier slabId;
            DoubleVerticalSlabBlockEntity blockEntity = (DoubleVerticalSlabBlockEntity) world.getBlockEntity(pos);
            if ((state.get(AXIS) == VerticalSlabAxis.X && ClickPositionTracker.clickEasternHalf) || (state.get(AXIS) == VerticalSlabAxis.Z && ClickPositionTracker.clickSouthernHalf)) {
                slabId = Objects.requireNonNull(blockEntity).getPositiveSlabId();
            } else {
                slabId = Objects.requireNonNull(blockEntity).getNegativeSlabId();
            }
            cir.setReturnValue(new ItemStack(Registries.ITEM.get(slabId)));
            cir.cancel();
        }
    }

    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true)
    private static void onShouldDrawSide(BlockState state, BlockView world, BlockPos pos, Direction side, BlockPos otherPos, CallbackInfoReturnable<Boolean> cir) {
        // ダブルハーフの中の片方のハーフについて、もう片方に接している内側の面を描くかどうか。
        // この判定はすべてのブロックの面で呼ばれるので、ハーフ以外はワールドを見る前にすぐ抜ける。
        Block block = state.getBlock();
        if (!(block instanceof SlabBlock) && !(block instanceof VerticalSlabBlock)) {
            return;
        }
        BlockState here = world.getBlockState(pos);
        if (!(here.getBlock() instanceof AbstractDoubleSlabBlock)) {
            return;
        }
        // チャンクの組み立て中にも呼ばれるので、Block Entity ではなく描画データを読む
        if (!(world.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData entity)) {
            return;
        }

        if (block instanceof SlabBlock && here.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
            SlabType slabType = state.get(Properties.SLAB_TYPE);
            if (slabType == SlabType.BOTTOM && side == Direction.UP) {
                cir.setReturnValue(DoubleSlabUtils.shouldDrawInnerFace(state, entity.getPositiveSlabState(), side));
            } else if (slabType == SlabType.TOP && side == Direction.DOWN) {
                cir.setReturnValue(DoubleSlabUtils.shouldDrawInnerFace(state, entity.getNegativeSlabState(), side));
            }
        } else if (block instanceof VerticalSlabBlock && here.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            Direction d = state.get(Properties.HORIZONTAL_FACING);
            if (d.getOpposite() == side) {
                if (d == Direction.EAST || d == Direction.SOUTH) {
                    cir.setReturnValue(DoubleSlabUtils.shouldDrawInnerFace(state, entity.getNegativeSlabState(), side));
                } else {
                    cir.setReturnValue(DoubleSlabUtils.shouldDrawInnerFace(state, entity.getPositiveSlabState(), side));
                }
            }
        }
    }
}
