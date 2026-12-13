package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.CheckedRandom;

import java.util.List;

public class BurnRollGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void evaluationOrderAndWetCell(TestContext ctx) {
        var pos = ctx.getAbsolutePos(new BlockPos(2, 2, 2));
        var wood = new ComponentRef(pos, ContainerKind.DOUBLE_SLAB, ComponentLocation.POSITIVE,
                Direction.Axis.Y, Direction.UP, Blocks.OAK_SLAB.getDefaultState());
        var wool = new ComponentRef(pos, ContainerKind.DOUBLE_SLAB, ComponentLocation.NEGATIVE,
                Direction.Axis.Y, Direction.DOWN, ModBlocks.WHITE_WOOL_SLAB.getDefaultState());
        for (var order : List.of(List.of(wood, wool), List.of(wool, wood))) {
            var hits = FireComponents.roll(order, 100, new CheckedRandom(0) {
                int calls;
                @Override public int nextInt(int bound) {
                    return calls++ == 0 ? Flammability.rates(wood).getSpreadChance()
                            : Flammability.rates(wool).getSpreadChance() - 1;
                }
            });
            ctx.assertTrue(hits.equals(List.of(wool)), "抽選順と各素材のしきい値 " + order);
        }
        var world = ctx.getWorld();
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        world.setBlockState(pos, Blocks.WATER.getDefaultState());
        var zero = new CheckedRandom(0) {
            @Override public int nextInt(int bound) { return 0; }
        };
        ctx.assertTrue(FireComponents.afterBurn(world, pos, zero, 0).isAir(), "水中に火を選んだ");
        var stale = ComponentMutations.burnBoth(world, pos, List.of(wood, wool), Blocks.AIR.getDefaultState());
        ctx.assertTrue(!stale.changed() && world.getBlockState(pos).isOf(Blocks.WATER), "古い参照で水を消した");
        ctx.complete();
    }
}
