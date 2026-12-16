package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import java.util.List;

/**
 * プレイヤーが壊そうとしているハーフを、プレイヤーの目の位置と向きから選ぶ（beta.4 Stage 4）。
 *
 * <p>サーバーとクライアントで同じ計算をする。採掘速度・クライアントの先読み・サーバーの実際の破壊が、
 * 必ず同じハーフを選ぶようにするため（クライアントだけが知っている値をサーバーが読まない）。
 *
 * <p>視線をセル全体の立方体に当て、当たった点と面で {@link ComponentContainer#selectByHit} を使う。
 * 手前に別のブロックがあるかは見ない（壊す対象のセルはもう決まっているので）。
 * 視線がセルに当たらないとき（目がセルの中にある・向きが少しずれた）は、目の位置に近い側を選ぶ。
 */
public final class BreakTargeting {
    private static final List<Box> CELL = List.of(new Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0));

    private BreakTargeting() {}

    public static VoxelShape outline(BlockView world, BlockState outer, ComponentRef half) {
        if (outer.hasBlockEntity()
                && world.getBlockEntity(half.pos()) instanceof AbstractDoubleSlabBlockEntity entity) {
            return half.location() == ComponentLocation.POSITIVE ? entity.getPositiveOutlineShape() : entity.getNegativeOutlineShape();
        }
        return half.state().getOutlineShape(world, half.pos());
    }

    public static ComponentRef select(PlayerEntity player, ComponentContainer container) {
        if (!container.isDouble()) {
            return container.single();
        }
        Vec3d eye = player.getEyePos();
        double reach = eye.distanceTo(Vec3d.ofCenter(container.pos())) + 2.0;
        Vec3d end = eye.add(player.getRotationVec(1.0F).multiply(reach));
        BlockHitResult hit = Box.raycast(CELL, eye, end, container.pos());
        return hit != null ? container.selectByHit(hit) : container.selectByPoint(eye);
    }
}
