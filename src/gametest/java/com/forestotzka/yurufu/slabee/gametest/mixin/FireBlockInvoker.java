package com.forestotzka.yurufu.slabee.gametest.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.FireBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FireBlock.class)
public interface FireBlockInvoker {
    @Invoker("isFlammable") boolean flammable(BlockState state);
    @Invoker("getSpreadChance") int spreadChance(BlockState state);
    @Invoker("getBurnChance") int airChance(WorldView world, BlockPos pos);
    @Invoker("trySpreadingFire") void burn(World world, BlockPos pos, int factor, Random random, int age);
}
