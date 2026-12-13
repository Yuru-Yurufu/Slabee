package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

/**
 * スニーク中にダブルハーフを壊すと、見ている側だけが壊れる動きの回帰テスト。
 *
 * <p>壊す側は、サーバーがプレイヤーの目の位置と向きから選ぶ（{@code BreakTargeting}）。
 * テストではプレイヤーを置いて、壊したい側に向かせてから壊す。
 */
public class HalfBreakGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    /** 上半分（上の面）を見てスニーク破壊 → 上（オーク）が消え、下の石が下付きハーフとして残る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sneakBreakUpperHalf(TestContext context) {
        placeStoneUnderOak(context);

        sneakBreak(context, new Vec3d(0.5, 2.6, -0.8), new Vec3d(0.5, 1.0, 0.5));

        expectState(context, POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        context.complete();
    }

    /** 下半分（北の面の下側）を見てスニーク破壊 → 下（石）が消え、上のオークが上付きハーフとして残る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sneakBreakLowerHalf(TestContext context) {
        placeStoneUnderOak(context);

        sneakBreak(context, new Vec3d(0.5, 1.2, -1.5), new Vec3d(0.5, 0.25, 0.0));

        expectState(context, POS, Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        context.complete();
    }

    /** 縦（X軸）で東半分を見てスニーク破壊 → 東（石）が消え、西のオークが西向きで残る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sneakBreakEasternHalf(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.WEST, new Vec3d(0.5, 0.5, 0.5));
        expectDouble(context, POS, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK);

        sneakBreak(context, new Vec3d(0.5, 1.5, -1.5), new Vec3d(0.75, 0.5, 0.0));

        context.expectBlock(ModBlocks.OAK_VERTICAL_SLAB, POS);
        context.assertTrue(context.getBlockState(POS).get(VerticalSlabBlock.FACING) == Direction.WEST, "西向きで残るはず");
        context.complete();
    }

    /** 同じセルの上を見ている別のプレイヤーがいても、採掘者が見ている下だけが壊れる。 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void serverUsesMinersOwnAim(TestContext context) {
        placeStoneUnderOak(context);
        ServerPlayerEntity miner = context.createMockCreativeServerPlayerInWorld();
        miner.setSneaking(true);
        aim(context, miner, new Vec3d(0.5, 1.2, -1.5), Vec3d.of(POS).add(0.5, 0.25, 0));
        ServerPlayerEntity observer = context.createMockCreativeServerPlayerInWorld();
        aim(context, observer, new Vec3d(0.5, 2.6, -0.8), Vec3d.of(POS).add(0.5, 1.0, 0.5));

        miner.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));
        expectState(context, POS, Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        context.complete();
    }

    /** スニークせずに壊すと、両方まとめて壊れる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void normalBreakRemovesBoth(TestContext context) {
        placeStoneUnderOak(context);

        ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
        player.setSneaking(false);
        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));

        context.expectBlock(Blocks.AIR, POS);
        context.complete();
    }

    private static void placeStoneUnderOak(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
        expectDouble(context, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
    }

    /** クリエイティブのプレイヤーを {@code eyeRel} に置き、{@code POS} のセルの {@code targetLocal} を見せてスニーク破壊する */
    private static void sneakBreak(TestContext context, Vec3d eyeRel, Vec3d targetLocal) {
        ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
        player.setSneaking(true);
        aim(context, player, eyeRel, Vec3d.of(POS).add(targetLocal));
        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));
    }

    /**
     * プレイヤーの目を {@code eyeRel} に置き、{@code targetRel} の点に向かせる（どちらもテスト構造の中の座標）。
     */
    static void aim(TestContext context, ServerPlayerEntity player, Vec3d eyeRel, Vec3d targetRel) {
        aimAt(player, context.getAbsolute(eyeRel), context.getAbsolute(targetRel));
    }

    static void aimAt(ServerPlayerEntity player, Vec3d eye, Vec3d target) {
        double eyeHeight = player.getEyeY() - player.getY();
        Vec3d d = target.subtract(eye);
        float yaw = (float) (MathHelper.atan2(d.z, d.x) * MathHelper.DEGREES_PER_RADIAN) - 90.0F;
        float pitch = (float) -(MathHelper.atan2(d.y, d.horizontalLength()) * MathHelper.DEGREES_PER_RADIAN);
        player.refreshPositionAndAngles(eye.x, eye.y - eyeHeight, eye.z, yaw, pitch);
        player.prevYaw = yaw;
        player.prevPitch = pitch;
        player.setHeadYaw(yaw);
    }
}
