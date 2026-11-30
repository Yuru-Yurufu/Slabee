package com.forestotzka.yurufu.slabee.component;

import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 1つのセルにあるハーフの一覧（読み取り時点の写し）。単体なら1つ、ダブルハーフなら POSITIVE・NEGATIVE の順に2つ。
 * どのハーフを対象にするかの選択（ヒット位置・点・エンティティの位置）もここで行い、各機能で正負の分岐を書かないようにする。
 */
public record ComponentContainer(BlockPos pos, ContainerKind kind, Direction.Axis axis, List<ComponentRef> components) {
    public ComponentContainer {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(axis, "axis");
        pos = pos.toImmutable();
        components = List.copyOf(components);
        int expected = kind.isDouble() ? 2 : 1;
        if (components.size() != expected) {
            throw new IllegalArgumentException(kind + " needs " + expected + " components, got " + components.size());
        }
        for (ComponentRef ref : components) {
            if (!ref.pos().equals(pos) || ref.kind() != kind || ref.axis() != axis) {
                throw new IllegalArgumentException("component " + ref + " does not belong to container at " + pos);
            }
        }
        if (kind.isDouble() && (components.get(0).location() != ComponentLocation.POSITIVE
                || components.get(1).location() != ComponentLocation.NEGATIVE)) {
            throw new IllegalArgumentException("double components must be ordered POSITIVE, NEGATIVE");
        }
    }

    public boolean isDouble() {
        return kind.isDouble();
    }

    public Optional<ComponentRef> get(ComponentLocation location) {
        for (ComponentRef ref : components) {
            if (ref.location() == location) {
                return Optional.of(ref);
            }
        }
        return Optional.empty();
    }

    /** 単体ならそのハーフ。ダブルハーフでは使えない */
    public ComponentRef single() {
        if (isDouble()) {
            throw new IllegalStateException("container at " + pos + " is a double");
        }
        return components.get(0);
    }

    /** {@code ref} の相方。単体には相方がない */
    public Optional<ComponentRef> partnerOf(ComponentRef ref) {
        if (!components.contains(ref) || ref.isSingle()) {
            return Optional.empty();
        }
        return get(ref.location().partner());
    }

    /**
     * プレイヤーがクリックした位置（{@code hitPos}、world 座標）と面（{@code hitSide}）から、対象のハーフを選ぶ。
     * 面の上の座標は内側へ少しずらしてから判定するので、上面・東面などの外側の面は、その面を持つハーフになる。
     * 境目ちょうど（例：横のダブルハーフの側面の y=0.5）は NEGATIVE。単体は常にそのハーフ。
     */
    public ComponentRef selectByHit(Vec3d hitPos, Direction hitSide) {
        if (!isDouble()) {
            return single();
        }
        double local = ComponentGeometry.along(hitPos, axis) - pos.getComponentAlongAxis(axis);
        if (hitSide.getAxis() == axis) {
            local -= hitSide.getDirection().offset() * ComponentGeometry.HIT_INSET;
        }
        return slotFor(local);
    }

    public ComponentRef selectByHit(BlockHitResult hit) {
        return selectByHit(hit.getPos(), hit.getSide());
    }

    /**
     * world 座標の点が、セルの軸の上でどちらのスロット側にあるかで選ぶ。セルの外の点は近い側になる
     * （横のダブルハーフの上に立つ足元 y=セル+1 は POSITIVE）。境目ちょうどは NEGATIVE。単体は常にそのハーフ。
     */
    public ComponentRef selectByPoint(Vec3d point) {
        if (!isDouble()) {
            return single();
        }
        return slotFor(ComponentGeometry.along(point, axis) - pos.getComponentAlongAxis(axis));
    }

    /** エンティティの位置（足元の中心）で選ぶ。{@link #selectByPoint(Vec3d)} と同じ規則 */
    public ComponentRef selectByEntity(Entity entity) {
        return selectByPoint(entity.getPos());
    }

    private ComponentRef slotFor(double local) {
        return components.get(ComponentGeometry.isPositive(local) ? 0 : 1);
    }
}
