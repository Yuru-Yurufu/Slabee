package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * 1つのハーフ（virtual component）を指す、変更されない参照。
 * 作った時点のセルの写しで、world や Block Entity を変更しない。world が変わった後は {@link ComponentLookup} で取り直す。
 *
 * @param pos      セルの位置
 * @param kind     セルの種類（単体／ダブル、横／縦）
 * @param location {@link ComponentLocation#SINGLE}（単体）か、ダブルハーフの POSITIVE／NEGATIVE
 * @param axis     セルの軸。横は Y、縦は X か Z（縦のダブルハーフでは外側の BlockState の AXIS が正）
 * @param side     このハーフがセルのどちら側を占めるか（横は UP／DOWN、縦は EAST／WEST／SOUTH／NORTH）
 * @param state    単体のハーフとしての BlockState。ダブルハーフの中身は、スロットから決まる TYPE／FACING を入れ直し、
 *                 セル全体のもの（WATERLOGGED、IS_DOUBLE）を false にしたもの。単体はセルの BlockState そのもの
 */
public record ComponentRef(BlockPos pos, ContainerKind kind, ComponentLocation location,
                           Direction.Axis axis, Direction side, BlockState state) {
    public ComponentRef {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(state, "state");
        pos = pos.toImmutable();
        if (kind.isDouble() != location.isDoubleSlot()) {
            throw new IllegalArgumentException("location " + location + " does not match container " + kind);
        }
        if (side.getAxis() != axis) {
            throw new IllegalArgumentException("side " + side + " is not on axis " + axis);
        }
        if ((kind.shape() == ComponentShape.HORIZONTAL) != (axis == Direction.Axis.Y)) {
            throw new IllegalArgumentException("axis " + axis + " does not match shape " + kind.shape());
        }
    }

    public ComponentShape shape() {
        return kind.shape();
    }

    public boolean isSingle() {
        return location == ComponentLocation.SINGLE;
    }

    public Block block() {
        return state.getBlock();
    }

    /** 対応表の元のブロック（石のハーフなら石）。Slabee の対応表にないハーフ（他MODなど）は null */
    public @Nullable Block sourceBlock() {
        return ModBlockMap.toOriginal(state.getBlock());
    }

    /** このハーフの property の区分 */
    public PropertyOwnership ownershipOf(Property<?> property) {
        return PropertyOwnership.of(state.getBlock(), property);
    }

    /** セルの中でスロットが占める範囲（0〜1）。土の道のような低い形でも、スロット全体の半分を返す */
    public Box localBox() {
        return ComponentGeometry.halfBox(side);
    }

    /** {@link #localBox()} を world 座標にしたもの */
    public Box worldBox() {
        return localBox().offset(pos);
    }

    /** このハーフがセルの {@code direction} 側の面まで届いているか。反対側の面（相方との境目の向こう）だけ届かない */
    public boolean reachesCellFace(Direction direction) {
        return direction != side.getOpposite();
    }
}
