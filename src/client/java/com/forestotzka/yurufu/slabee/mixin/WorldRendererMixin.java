package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.component.BreakTargeting;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentRef;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.handler.ClientBreakOverlays;
import com.forestotzka.yurufu.slabee.network.BreakOverlay;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilderStorage;
import net.minecraft.client.render.OverlayVertexConsumer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.ModelLoader;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.BlockBreakingInfo;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockRenderView;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.SortedSet;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Shadow
    private @Final MinecraftClient client;

    @Shadow @Nullable private ClientWorld world;

    @Shadow @Final private Long2ObjectMap<SortedSet<BlockBreakingInfo>> blockBreakingProgressions;
    @Shadow @Final private BufferBuilderStorage bufferBuilders;

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/block/BlockRenderManager;renderDamage(Lnet/minecraft/block/BlockState;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/BlockRenderView;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumer;)V"))
    private void drawHalfDamage(BlockRenderManager renderer, BlockState state, BlockPos pos, BlockRenderView view,
                                MatrixStack matrices, VertexConsumer vertices, Operation<Void> original) {
        if (SlabeeUtils.isDoubleSlab(state)) {
            ComponentContainer cell = ComponentLookup.resolve(view, pos, state).orElse(null);
            if (cell != null) {
                BreakOverlay.Stages stages = BreakOverlay.Stages.collect(blockBreakingProgressions.get(pos.asLong()),
                        info -> ClientBreakOverlays.side(client, info, cell));
                if (stages.split()) {
                    for (ComponentRef half : cell.components()) {
                        int stage = half.location() == ComponentLocation.POSITIVE ? stages.positive() : stages.negative();
                        if (stage < 0) continue;
                        var layer = ModelLoader.BLOCK_DESTRUCTION_RENDER_LAYERS.get(stage);
                        var buffer = bufferBuilders.getEffectVertexConsumers().getBuffer(layer);
                        var overlay = new OverlayVertexConsumer(buffer, matrices.peek(), 1.0F);
                        original.call(renderer, half.state(), pos, view, matrices, overlay);
                    }
                    return;
                }
            }
        }
        original.call(renderer, state, pos, view, matrices, vertices);
    }

    @ModifyExpressionValue(method = "drawBlockOutline", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;getOutlineShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/ShapeContext;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape loweredOutline(VoxelShape shape, MatrixStack matrices, VertexConsumer vertices, Entity entity,
                                    double cameraX, double cameraY, double cameraZ, BlockPos pos, BlockState state) {
        return LoweredBlocks.outline(world, pos, state, shape);
    }

    @Shadow public abstract void scheduleBlockRender(int x, int y, int z);

    @Inject(method = "scheduleBlockRerenderIfNeeded", at = @At("RETURN"))
    private void redrawLoweredSection(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        if (world == null) return;
        int height = LoweredBlocks.redrawHeight(world, pos, before, after);
        if (height == 0) return;
        int x = ChunkSectionPos.getSectionCoord(pos.getX());
        int z = ChunkSectionPos.getSectionCoord(pos.getZ());
        int root = ChunkSectionPos.getSectionCoord(pos.getY() + 1);
        int top = ChunkSectionPos.getSectionCoord(pos.getY() + height);
        scheduleBlockRender(x, root, z);
        if (top != root) scheduleBlockRender(x, top, z);
    }

    @Inject(method = "drawBlockOutline", at = @At("HEAD"), cancellable = true)
    private void onDrawBlockOutline(MatrixStack matrices, VertexConsumer vertexConsumer, Entity entity, double cameraX, double cameraY, double cameraZ, BlockPos pos, BlockState state, CallbackInfo ci) {
        PlayerEntity player = client.player;
        if (player != null && player.isSneaking() && SlabeeUtils.isDoubleSlab(state) && world != null) {
            ComponentContainer cell = ComponentLookup.resolve(world, pos, state).orElse(null);
            if (cell == null || !(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity halves)) return;
            ComponentRef target = BreakTargeting.select(player, cell);
            VoxelShape shape = target.location() == ComponentLocation.POSITIVE ? halves.getPositiveOutlineShape() : halves.getNegativeOutlineShape();
            WorldRendererAccessor.drawCuboidShapeOutline(matrices, vertexConsumer, shape, pos.getX() - cameraX, pos.getY() - cameraY, pos.getZ() - cameraZ, 0.0F, 0.0F, 0.0F, 0.4F);
            ci.cancel();
        }
    }
}
