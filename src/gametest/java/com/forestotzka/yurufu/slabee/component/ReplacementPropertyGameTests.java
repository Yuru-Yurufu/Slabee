package com.forestotzka.yurufu.slabee.component;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class ReplacementPropertyGameTests implements FabricGameTest {
    /** 現在のハーフに固有 property はないため、B2 と同じくバニラの葉で引き継ぎ規則を検査する。 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void inheritOrExplicitlySetOwnedProperty(TestContext ctx) {
        var placed = Blocks.OAK_LEAVES.getDefaultState().with(Properties.PERSISTENT, true).with(Properties.DISTANCE_1_7, 2);
        var ref = new ComponentRef(BlockPos.ORIGIN, ContainerKind.SLAB, ComponentLocation.SINGLE, Direction.Axis.Y, Direction.UP, placed);
        var birch = new ComponentReplacement(ref, Blocks.BIRCH_LEAVES).componentState(Blocks.BIRCH_LEAVES);
        ctx.assertTrue(birch == Blocks.BIRCH_LEAVES.getDefaultState().with(Properties.PERSISTENT, true), "引き継いだ状態 " + birch);
        var keep = new ComponentReplacement(ref, Blocks.OAK_LEAVES).componentState(Blocks.OAK_LEAVES);
        ctx.assertTrue(keep.get(Properties.PERSISTENT), "素材だけを指定したときに固有状態が消えた");
        var explicit = new ComponentReplacement(ref, placed.with(Properties.PERSISTENT, false)).componentState(Blocks.OAK_LEAVES);
        ctx.assertTrue(explicit == Blocks.OAK_LEAVES.getDefaultState(), "明示的な変更 " + explicit);
        ctx.complete();
    }
}
