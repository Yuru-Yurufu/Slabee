package com.forestotzka.yurufu.slabee.falling;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.component.*;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.WorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public final class ConcretePowderHardening {
    private static final Map<Block, Block> CONCRETE = concreteByHalf();

    private ConcretePowderHardening() {}

    private static Map<Block, Block> concreteByHalf() {
        Map<Block, Block> halves = new HashMap<>();
        for (var color : DyeColor.values()) {
            var powder = Registries.BLOCK.getOrEmpty(Identifier.ofVanilla(color.getName() + "_concrete_powder")).orElseThrow();
            var concrete = Registries.BLOCK.getOrEmpty(Identifier.ofVanilla(color.getName() + "_concrete")).orElseThrow();
            halves.put(ModBlockMap.toSlab(powder), ModBlockMap.toSlab(concrete));
            halves.put(ModBlockMap.toVerticalSlab(powder), ModBlockMap.toVerticalSlab(concrete));
        }
        return Map.copyOf(halves);
    }

    public static boolean isPowder(Block block) {
        return CONCRETE.containsKey(block);
    }

    /** The occupied half must reach the shared boundary, and the neighbor must expose its water. */
    public static BlockState onContact(WorldAccess world, BlockPos pos, BlockState state, Direction side, boolean cellWater) {
        var concrete = CONCRETE.get(state.getBlock());
        if (concrete == null) return state;
        if (cellWater || touchesNeighbor(world, pos, side)) return concrete.getStateWithProperties(state);
        return state;
    }

    private static boolean touchesNeighbor(WorldAccess world, BlockPos pos, Direction side) {
        for (var face : Direction.values()) {
            if (face == Direction.DOWN || face == side.getOpposite()) continue;
            var adjacent = pos.offset(face);
            if (!world.isChunkLoaded(adjacent)) continue;
            var neighbor = world.getBlockState(adjacent);
            if (neighbor.getFluidState().isIn(FluidTags.WATER) && !neighbor.isSideSolidFullSquare(world, adjacent, face.getOpposite())) return true;
        }
        return false;
    }

    public static @Nullable BlockState placement(ItemPlacementContext ctx, @Nullable BlockState state) {
        if (state == null || !isPowder(state.getBlock())) return state;
        var pos = ctx.getBlockPos();
        var previous = ctx.getWorld().getBlockState(pos);
        if (state == previous) return state; // A refused stack returns the existing half.
        return single(ctx.getWorld(), pos, state, previous.getFluidState().isIn(FluidTags.WATER));
    }

    public static void afterFill(WorldAccess world, BlockPos pos, Block block) {
        if (!(world instanceof ServerWorld server) || !isPowder(block)) return;
        var wet = server.getBlockState(pos);
        if (wet.isOf(block) && wet.getFluidState().isIn(FluidTags.WATER)) server.setBlockState(pos, single(server, pos, wet, true));
    }

    public static BlockState single(WorldAccess world, BlockPos pos, BlockState state, boolean cellWater) {
        if (!isPowder(state.getBlock())) return state;
        return ComponentLookup.resolve(world, pos, state).map(cell ->
                onContact(world, pos, state, cell.single().side(), cellWater || state.getFluidState().isIn(FluidTags.WATER))).orElse(state);
    }

    public static boolean harden(ServerWorld world, ComponentContainer cell) {
        var halves = cell.components();
        if (!isPowder(halves.getFirst().block()) && (!cell.isDouble() || !isPowder(halves.getLast().block()))) return false;
        var replacements = new ArrayList<ComponentReplacement>(2);
        for (var ref : halves) {
            var result = onContact(world, ref.pos(), ref.state(), ref.side(), ref.state().getFluidState().isIn(FluidTags.WATER));
            if (result != ref.state()) replacements.add(new ComponentReplacement(ref, result));
        }
        return !replacements.isEmpty() && ComponentMutations.replaceComponents(world, cell.pos(), replacements, MutationCause.natural()).changed();
    }

    /** Vanilla checks the endpoint for any water, but sweeps only sources on a fast step. */
    static @Nullable BlockPos enteredWater(ServerWorld world, FallingBlockEntity entity) {
        if (entity.getVelocity().lengthSquared() > 1) {
            var from = new Vec3d(entity.prevX, entity.prevY, entity.prevZ);
            var hit = world.raycast(new RaycastContext(from, entity.getPos(), RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.SOURCE_ONLY, entity));
            if (hit.getType() != HitResult.Type.MISS && world.getFluidState(hit.getBlockPos()).isIn(FluidTags.WATER)) return hit.getBlockPos();
        }
        return world.getFluidState(entity.getBlockPos()).isIn(FluidTags.WATER) ? entity.getBlockPos() : null;
    }
}
