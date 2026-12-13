package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.LeafDistance;
import com.forestotzka.yurufu.slabee.component.LeafLoot;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

import java.util.List;

public class LeafVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<LeafVerticalSlabBlock> CODEC = createCodec(LeafVerticalSlabBlock::new);

    public LeafVerticalSlabBlock(Settings settings) {
        super(settings);
        // 設置由来を記録していない旧チャンクの葉も永続にする。
        setDefaultState(getDefaultState().with(Properties.PERSISTENT, true).with(Properties.DISTANCE_1_7, 7));
    }

    @Override
    public MapCodec<LeafVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(Properties.PERSISTENT, Properties.DISTANCE_1_7);
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState old, boolean notify) {
        super.onBlockAdded(state, world, pos, old, notify);
        if (!world.isClient) world.scheduleBlockTick(pos, this, 1);
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction dir, BlockState neighbor, WorldAccess world,
                                                    BlockPos pos, BlockPos adjacent) {
        if (!world.isClient()) world.scheduleBlockTick(pos, this, 1);
        return super.getStateForNeighborUpdate(state, dir, neighbor, world, pos, adjacent);
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        LeafDistance.update(world, pos);
    }

    @Override
    protected boolean hasRandomTicks(BlockState state) {
        return LeafDistance.canDecay(state);
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        LeafDistance.decay(world, pos);
    }

    @Override
    protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        return LeafLoot.getDroppedStacks(state, builder);
    }
}
