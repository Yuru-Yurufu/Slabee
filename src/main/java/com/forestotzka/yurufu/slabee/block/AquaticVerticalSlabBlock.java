package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.AquaticComponents;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

public class AquaticVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<AquaticVerticalSlabBlock> CODEC = createCodec(AquaticVerticalSlabBlock::new);

    public AquaticVerticalSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    public MapCodec<AquaticVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState old, boolean notify) {
        super.onBlockAdded(state, world, pos, old, notify);
        if (world instanceof ServerWorld server && (!old.isOf(this) || old.get(Properties.WATERLOGGED) != state.get(Properties.WATERLOGGED))) {
            boolean placed = !old.isOf(this);
            AquaticComponents.placed(server, pos, placed, false);
        }
    }

    @Override
    protected void neighborUpdate(BlockState state, World world, BlockPos pos, Block source, BlockPos sourcePos, boolean notify) {
        super.neighborUpdate(state, world, pos, source, sourcePos, notify);
        if (world instanceof ServerWorld server) AquaticComponents.neighborChanged(server, pos);
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction dir, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos adjacent) {
        if (world instanceof ServerWorld server && server.getBlockState(pos) == state) AquaticComponents.scheduleCoral(server, pos);
        return super.getStateForNeighborUpdate(state, dir, neighbor, world, pos, adjacent);
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        AquaticComponents.coralTick(world, pos);
    }
}
