package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;
import net.minecraft.world.chunk.light.ChunkLightProvider;

/** 真上のセルと重なる範囲。横ダブルの内部の面は露出しない。 */
public final class SoilSurface {
    private SoilSurface() {}

    public static boolean exposed(ComponentRef ref) {
        return ref.isSingle() || ref.reachesCellFace(Direction.UP);
    }

    /** 設置に伴う隣更新で、未ロードのチャンクを読まない。 */
    static boolean neighborsLoaded(WorldView world, BlockPos pos) {
        int x = pos.getX();
        int z = pos.getZ();
        return world.isRegionLoaded(x - 1, z - 1, x + 1, z + 1);
    }

    private static VoxelShape footprint(BlockState state) {
        return state.getBlock() instanceof VerticalSlabBlock
                ? VoxelShapes.cuboid(ComponentGeometry.halfBox(state.get(Properties.HORIZONTAL_FACING))) : VoxelShapes.fullCube();
    }

    private static VoxelShape underside(BlockView world, BlockPos pos, ComponentContainer cover, boolean opaqueOnly) {
        VoxelShape shape = VoxelShapes.empty();
        for (var half : cover.components()) {
            if (!opaqueOnly || blocksSoilLight(world, pos, half)) {
                shape = VoxelShapes.union(shape, half.state().getCollisionShape(world, pos).getFace(Direction.DOWN));
            }
        }
        return shape;
    }

    private static boolean blocksSoilLight(BlockView world, BlockPos pos, ComponentRef cover) {
        Block source = cover.sourceBlock();
        if (source == null && cover.state().isOpaque()) return true;
        BlockState material = source == null ? cover.state() : source.getDefaultState();
        return ChunkLightProvider.getRealisticOpacity(world, Blocks.GRASS_BLOCK.getDefaultState(), pos.down(), material, pos,
                Direction.UP, material.getOpacity(world, pos)) >= world.getMaxLightLevel();
    }

    public static boolean pathSpace(BlockView world, BlockPos pos, BlockState half, boolean flatten) {
        BlockPos up = pos.up();
        BlockState above = world.getBlockState(up);
        if (above.isAir()) return true;
        var cover = ComponentLookup.resolve(world, up, above);
        if (cover.isPresent()) {
            return !VoxelShapes.matchesAnywhere(footprint(half), underside(world, up, cover.get(), false), BooleanBiFunction.AND);
        }
        return !flatten && (!above.isSolid() || above.getBlock() instanceof FenceGateBlock);
    }

    public static boolean farmlandCovered(BlockView world, BlockPos pos, BlockState soil) {
        if (soil.isOf(ModBlocks.FARMLAND_SLAB) && soil.get(SlabBlock.TYPE) == SlabType.BOTTOM) return false;
        BlockPos up = pos.up();
        BlockState above = world.getBlockState(up);
        if (above.isAir() || above.getBlock() instanceof FenceGateBlock || above.getBlock() instanceof PistonExtensionBlock) return false;
        var cover = ComponentLookup.resolve(world, up, above);
        VoxelShape area = soil.getBlock() instanceof VerticalSlabBlock && soil.get(VerticalSlabBlock.IS_DOUBLE)
                ? VoxelShapes.fullCube() : footprint(soil);
        if (cover.isEmpty()) {
            return above.isSolid() && !(above.getBlock() instanceof AbstractDoubleSlabBlock)
                    && VoxelShapes.matchesAnywhere(area, above.getCollisionShape(world, up).getFace(Direction.DOWN), BooleanBiFunction.AND);
        }
        for (var half : cover.get().components()) {
            BlockState material = half.sourceBlock() == null ? half.state() : half.sourceBlock().getDefaultState();
            if (material.isSolid() && VoxelShapes.matchesAnywhere(area,
                    half.state().getCollisionShape(world, up).getFace(Direction.DOWN), BooleanBiFunction.AND)) return true;
        }
        return false;
    }

    static boolean survives(WorldView world, BlockPos pos, BlockState soil, BlockState vanillaSoil) {
        BlockPos up = pos.up();
        BlockState above = world.getBlockState(up);
        if (above.isOf(Blocks.SNOW) && above.get(SnowBlock.LAYERS) == 1) return true;
        if (above.getFluidState().getLevel() == 8) return false;
        return lightPasses(world, pos, soil, vanillaSoil);
    }

    static boolean nyliumSurvives(WorldView world, ComponentContainer cell, ComponentRef soil) {
        BlockState material = soil.sourceBlock().getDefaultState();
        if (exposed(soil)) return lightPasses(world, cell.pos(), soil.state(), material);
        // For a buried lower half the actual cover is its partner. Glass transmits light here, too.
        var partner = cell.partnerOf(soil).orElseThrow();
        BlockState cover = partner.sourceBlock() == null ? partner.state() : partner.sourceBlock().getDefaultState();
        var pos = cell.pos();
        return ChunkLightProvider.getRealisticOpacity(world, material, pos, cover, pos.up(), Direction.UP,
                cover.getOpacity(world, pos)) < world.getMaxLightLevel();
    }

    static boolean lightPasses(WorldView world, BlockPos pos, BlockState soil, BlockState vanillaSoil) {
        BlockPos up = pos.up();
        BlockState above = world.getBlockState(up);
        // 単体の下付きでは直上に半マスの空気がある。雪の層だけは草の表面に載る。
        if (soil.getBlock() instanceof SlabBlock && soil.get(SlabBlock.TYPE) == SlabType.BOTTOM && !above.isOf(Blocks.SNOW)) return true;
        var cover = ComponentLookup.resolve(world, up, above);
        if (cover.isPresent()) {
            return VoxelShapes.matchesAnywhere(footprint(soil), underside(world, up, cover.get(), true), BooleanBiFunction.ONLY_FIRST);
        }
        return ChunkLightProvider.getRealisticOpacity(world, vanillaSoil, pos, above, up, Direction.UP,
                above.getOpacity(world, up)) < world.getMaxLightLevel();
    }

    public static boolean supportsSnow(BlockView world, ComponentContainer floor) {
        VoxelShape top = VoxelShapes.empty();
        for (var half : floor.components()) {
            boolean bottom = half.isSingle() && FireComponents.bottomSlab(half.state());
            if (!bottom && !half.reachesCellFace(Direction.UP)) continue;
            BlockState material = half.sourceBlock() == null ? half.state() : half.sourceBlock().getDefaultState();
            if (material.isIn(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)) continue;
            VoxelShape shape = half.state().getCollisionShape(world, floor.pos());
            VoxelShape support = material.isIn(BlockTags.SNOW_LAYER_CAN_SURVIVE_ON) ? footprint(half.state())
                    : (bottom ? shape.offset(0, .5, 0) : shape).getFace(Direction.UP);
            top = VoxelShapes.union(top, support);
        }
        return !VoxelShapes.matchesAnywhere(VoxelShapes.fullCube(), top, BooleanBiFunction.ONLY_FIRST);
    }
}
