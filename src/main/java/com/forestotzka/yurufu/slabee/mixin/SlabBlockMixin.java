package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabUtils;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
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
            if (oldState.get(TYPE) == SlabType.DOUBLE) {
                cir.setReturnValue(null);
                return;
            }
            BlockState added = ((BlockItem) ctx.getStack().getItem()).getBlock().getDefaultState()
                    .with(TYPE, oldState.get(TYPE) == SlabType.TOP ? SlabType.BOTTOM : SlabType.TOP);
            var properties = ctx.getStack().get(DataComponentTypes.BLOCK_STATE);
            if (properties != null) {
                added = properties.applyToState(added).with(TYPE, added.get(TYPE)).with(SlabBlock.WATERLOGGED, false);
            }
            if (!DoubleSlabUtils.canPlace(ctx, oldState, added)) {
                cir.setReturnValue(null);
                return;
            }
            if (VanillaDoubleSlabs.canCombine(oldState, added)) {
                cir.setReturnValue(oldState.with(TYPE, SlabType.DOUBLE).with(SlabBlock.WATERLOGGED, false));
                return;
            }
            cir.setReturnValue(AbstractDoubleSlabBlock.stack(world, pos, oldState, added,
                    oldState.get(TYPE) == SlabType.TOP, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()));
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
