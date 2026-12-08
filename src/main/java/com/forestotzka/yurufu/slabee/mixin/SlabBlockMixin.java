package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabUtils;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SlabBlock.class)
public abstract class SlabBlockMixin extends BlockMixin {
    @Unique
    private static final EnumProperty<SlabType> TYPE = Properties.SLAB_TYPE;

    @Inject(method = "getPlacementState", at = @At("HEAD"), cancellable = true)
    private void getPlacementState(ItemPlacementContext ctx, CallbackInfoReturnable<BlockState> cir) {
        BlockPos pos = ctx.getBlockPos();
        World world = ctx.getWorld();
        BlockState oldState = world.getBlockState(pos);

        if (slabee$canStack(oldState, ctx.getStack())) {
            if (DoubleSlabUtils.canPlace(ctx, getCollisionShape(ctx.getStack(), oldState))) {
                BlockState added = ((BlockItem) ctx.getStack().getItem()).getBlock().getDefaultState();
                cir.setReturnValue(AbstractDoubleSlabBlock.stack(world, pos, oldState, added,
                        oldState.get(SlabBlock.TYPE) == SlabType.TOP, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()));
            } else {
                cir.setReturnValue(oldState);
            }
        }
    }

    /** 重ねるのは、{@code minecraft:slabs} タグの付いたハーフどうしだけ。それ以外はバニラの処理に任せる */
    @Unique
    private static boolean slabee$canStack(BlockState existing, ItemStack stack) {
        return slabee$isStackable(existing) && stack.getItem() instanceof BlockItem item
                && slabee$isStackable(item.getBlock().getDefaultState());
    }

    @Unique
    private static boolean slabee$isStackable(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.isIn(BlockTags.SLABS);
    }

    @Unique
    private static VoxelShape getCollisionShape(ItemStack itemStack, BlockState oldState) {
        if (oldState.get(TYPE) == SlabType.BOTTOM) {
            if (itemStack.isOf(ModBlocks.SOUL_SAND_SLAB.asItem())) return AbstractDoubleSlabBlock.getSoulSandCollisionShape();
            else if (itemStack.isOf(ModBlocks.DIRT_PATH_SLAB.asItem())) return AbstractDoubleSlabBlock.getDirtPathCollisionShape();
        } else {
            if (oldState.isOf(ModBlocks.SOUL_SAND_SLAB)) return AbstractDoubleSlabBlock.getSoulSandCollisionShape();
            else if (oldState.isOf(ModBlocks.DIRT_PATH_SLAB)) return AbstractDoubleSlabBlock.getDirtPathCollisionShape();
        }

        return VoxelShapes.fullCube();
    }

    @Inject(
            method = "canReplace",
            at = @At("HEAD"),
            cancellable = true
    )
    private void injectCanReplace(BlockState state, ItemPlacementContext ctx, CallbackInfoReturnable<Boolean> cir) {
        if (!slabee$canStack(state, ctx.getStack())) return;
        SlabType slabType = state.get(TYPE);

        if (slabType == SlabType.DOUBLE) {
            cir.setReturnValue(false);
        } else if (ctx.canReplaceExisting()) {
            boolean bl = ctx.getHitPos().y - (double)ctx.getBlockPos().getY() > 0.5;
            Direction direction = ctx.getSide();

            if (slabType == SlabType.BOTTOM) {
                cir.setReturnValue(direction == Direction.UP || bl && direction.getAxis().isHorizontal());
            } else {
                cir.setReturnValue(direction == Direction.DOWN || !bl && direction.getAxis().isHorizontal());
            }
        } else {
            cir.setReturnValue(true);
        }

        cir.cancel();
    }
}
