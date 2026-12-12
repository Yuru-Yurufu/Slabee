package com.forestotzka.yurufu.slabee.a1;

import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Entity ごとに、その tick で触れた各方向の最強の更新を保持する。 */
public final class ColumnContact {
    public interface Swimmer {
        ColumnContact a1$contact();
    }

    private long tick = Long.MIN_VALUE;
    private RegistryKey<World> dimension;
    private double up, down;
    private boolean upSurface, downSurface, upFirst;
    private double initialY;

    public static boolean apply(World world, BlockPos pos, Entity entity) {
        var field = ColumnField.read(world, pos);
        boolean surface = world.getBlockState(pos.up()).isAir();
        if (surface && entity instanceof SurfaceBoat boat) return boatSurface(world, pos, entity.getBoundingBox(), boat, field);
        if (field == null) return false;

        var box = entity.getBoundingBox();
        var contact = ((Swimmer)entity).a1$contact();
        boolean negative = field.negative() != 0 && field.area(pos, box, false) > 0;
        if (negative) contact.touch(world, pos, field, entity, field.negative(), surface);
        if ((!negative || field.negative() != field.positive()) && field.positive() != 0 && field.area(pos, box, true) > 0) {
            contact.touch(world, pos, field, entity, field.positive(), surface);
        }
        return true;
    }

    private void touch(World world, BlockPos pos, ColumnField field, Entity e, double strength, boolean surface) {
        double y = e.getVelocity().y;
        if (dimension != e.getWorld().getRegistryKey() || tick != e.getWorld().getTime()) {
            dimension = e.getWorld().getRegistryKey();
            tick = e.getWorld().getTime();
            up = down = 0;
        }
        boolean rising = strength > 0;
        double previous = rising ? up : down;
        boolean wasSurface = rising ? upSurface : downSurface;
        if (Math.abs(previous) > Math.abs(strength) || (previous == strength && (wasSurface || !surface))) return;

        if (outranked(world, pos, field, e, strength, surface)) return;
        if (up == 0 && down == 0) {
            initialY = y;
            upFirst = rising;
        }
        double oldResult = composed();
        if (rising) {
            up = strength;
            upSurface = surface;
        } else {
            down = strength;
            downSurface = surface;
        }
        // 最初の接触は現在速度にバニラの順で適用。後で強い側に触れたら差分だけ補う。
        if (previous == 0 && Math.abs(strength) == 1) {
            if (surface) e.onBubbleColumnSurfaceCollision(!rising);
            else e.onBubbleColumnCollision(!rising);
        } else {
            Vec3d v = e.getVelocity();
            double result = previous == 0 ? endpoint(y, strength, surface) : y + (composed() - oldResult);
            e.setVelocity(v.x, result, v.z);
            if (!surface) e.onLanding();
        }
    }

    // 同じ衝突走査内では最強のセルの順番で適用し、間にあるバニラ柱の速度上限も保つ。
    private static boolean outranked(World world, BlockPos pos, ColumnField field, Entity entity, double strength, boolean surface) {
        var box = entity.getBoundingBox();
        boolean weak = Math.abs(strength) < 1;
        if (!weak && (surface || box.maxY - 1e-7 < pos.getY() + 1)) return false;
        int minX = MathHelper.floor(box.minX + 1e-7), maxX = MathHelper.floor(box.maxX - 1e-7);
        int minZ = MathHelper.floor(box.minZ + 1e-7), maxZ = MathHelper.floor(box.maxZ - 1e-7);
        int minY = MathHelper.floor(box.minY + 1e-7), maxY = MathHelper.floor(box.maxY - 1e-7);
        if (minX == maxX && minZ == maxZ && minY == maxY && field.negative() == field.positive()) return false;
        for (BlockPos at : BlockPos.iterate(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (!world.isChunkLoaded(at) || !world.getBlockState(at).isOf(Blocks.BUBBLE_COLUMN)) continue;
            boolean atSurface = world.getBlockState(at.up()).isAir();
            if ((!weak && !atSurface) || (atSurface && entity instanceof SurfaceBoat)) continue;
            var other = at.equals(pos) ? field : ColumnField.read(world, at);
            if (other == null) continue;
            boolean preferSurface = atSurface && !surface;
            if (stronger(other.negative(), strength, preferSurface) && other.area(at, box, false) > 0) return true;
            if (stronger(other.positive(), strength, preferSurface) && other.area(at, box, true) > 0) return true;
        }
        return false;
    }

    private static boolean stronger(double other, double current, boolean atSurface) {
        return Math.signum(other) == Math.signum(current) && Math.abs(other) > Math.abs(current)
                || other == current && atSurface;
    }

    private double composed() {
        return upFirst ? endpoint(endpoint(initialY, up, upSurface), down, downSurface)
                : endpoint(endpoint(initialY, down, downSurface), up, upSurface);
    }

    private static double endpoint(double y, double strength, boolean surface) {
        if (strength > 0) return Math.min((surface ? 1.8 : .7) * strength, y + (surface ? .1 : .06) * strength);
        if (strength < 0) return Math.max((surface ? .9 : .3) * strength, y + .03 * strength);
        return y;
    }

    private static boolean boatSurface(World world, BlockPos pos, Box box, SurfaceBoat boat, ColumnField current) {
        // バニラと同じ走査順。面積が等しい場合は後の x、z、同一セルでは正側を採る。
        double best = 0;
        double strength = 0;
        boolean winnerHere = false, custom = false;
        var p = new BlockPos.Mutable();
        for (int x = MathHelper.floor(box.minX + 1e-7); x <= MathHelper.floor(box.maxX - 1e-7); x++) {
            for (int z = MathHelper.floor(box.minZ + 1e-7); z <= MathHelper.floor(box.maxZ - 1e-7); z++) {
                for (int y = MathHelper.floor(box.minY + 1e-7); y <= MathHelper.floor(box.maxY - 1e-7); y++) {
                    p.set(x, y, z);
                    if (!world.isChunkLoaded(p)) continue;
                    var state = world.getBlockState(p);
                    if (!state.isOf(Blocks.BUBBLE_COLUMN) || !world.getBlockState(p.up()).isAir()) continue;
                    boolean here = p.equals(pos);
                    var field = here ? current : ColumnField.read(world, p);
                    if (field == null) {
                        int sign = state.get(BubbleColumnBlock.DRAG) ? -1 : 1;
                        field = new ColumnField(true, true, sign, sign);
                    } else {
                        custom = true;
                    }
                    double n = field.area(p, box, false), s = field.area(p, box, true);
                    if (!field.whole() && n > 0 && n >= best && field.negative() != 0) {
                        best = n;
                        strength = field.negative();
                        winnerHere = here;
                    }
                    double area = field.whole() ? n + s : s;
                    double candidate = field.positive();
                    if (field.whole() && n > 0) {
                        candidate = field.negative();
                        // 同じ横ハーフの中で厚さが割れる場合の船速は未決定。両域に乗る間はバニラの速度。
                        if (s > 0 && candidate != field.positive()) candidate = Math.signum(candidate);
                    }
                    if (area > 0 && area >= best && candidate != 0) {
                        best = area;
                        strength = candidate;
                        winnerHere = here;
                    }
                }
            }
        }
        if (!custom) return false;
        if (winnerHere) {
            if (current == null) return false;
            boat.a1$surface(strength);
        }
        return true;
    }
}
