package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.component.BubbleBoat;
import com.forestotzka.yurufu.slabee.component.BubbleContact;
import com.forestotzka.yurufu.slabee.component.BubbleSource;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BubbleColumnBlock.class)
public abstract class BubbleColumnBlockMixin {
    // 保存済みのダブルを復元中なら柱を保ち、発生源の予約 tick で読み直す。
    @Inject(method = "update(Lnet/minecraft/world/WorldAccess;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/block/BlockState;)V",
            at = @At("HEAD"), cancellable = true)
    private static void slabee$waitForSource(WorldAccess world, BlockPos pos, BlockState water, BlockState base, CallbackInfo ci) {
        if (base.getBlock() instanceof AbstractDoubleSlabBlock && (water.isOf(Blocks.BUBBLE_COLUMN) || water.isOf(Blocks.WATER))
                && world.getBlockEntity(pos.down()) instanceof AbstractDoubleSlabBlockEntity be && be.hasPendingRead()) {
            world.scheduleBlockTick(pos.down(), base.getBlock(), 1);
            ci.cancel();
        }
    }

    @ModifyExpressionValue(method = "update(Lnet/minecraft/world/WorldAccess;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/block/BlockState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BubbleColumnBlock;getBubbleState(Lnet/minecraft/block/BlockState;)Lnet/minecraft/block/BlockState;"))
    private static BlockState slabee$bubbleState(BlockState vanilla, WorldAccess world, BlockPos pos, BlockState water, BlockState base) {
        var field = BubbleSource.atBase(world, pos.down(), base);
        if (field == null) return vanilla;
        if (!field.active()) return Blocks.WATER.getDefaultState();
        // 混在柱の代表状態は従来どおり上昇。各半面の力と描画は根元から求める。
        return Blocks.BUBBLE_COLUMN.getDefaultState().with(BubbleColumnBlock.DRAG, field.negative() <= 0 && field.positive() <= 0);
    }

    @ModifyReturnValue(method = "canPlaceAt", at = @At("RETURN"))
    private boolean slabee$supported(boolean vanilla, BlockState state, WorldView world, BlockPos pos) {
        if (vanilla) return true;
        var base = pos.down();
        var field = BubbleSource.atBase(world, base, world.getBlockState(base));
        return field != null && field.active();
    }

    @WrapMethod(method = "onEntityCollision")
    private void slabee$contact(BlockState state, World world, BlockPos pos, Entity entity, Operation<Void> vanilla) {
        if (BubbleContact.apply(world, pos, entity)) return;
        var history = ((BubbleContact.Swimmer)entity).slabee$contact(false);
        if (history == null || !history.tracking(world)) {
            vanilla.call(state, world, pos, entity);
            return;
        }
        boolean surface = world.getBlockState(pos.up()).isAir();
        double before = entity.getVelocity().y;
        vanilla.call(state, world, pos, entity);
        if (!(surface && entity instanceof BubbleBoat)) {
            history.recordVanilla(state.get(BubbleColumnBlock.DRAG), surface, before, entity.getVelocity().y);
        }
    }
}
