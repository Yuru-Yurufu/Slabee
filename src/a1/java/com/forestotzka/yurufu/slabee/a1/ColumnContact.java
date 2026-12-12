package com.forestotzka.yurufu.slabee.a1;

import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

import java.util.ArrayList;

/** Entity ごとに、その tick で触れた各高さ・各方向の最強の更新を保持する。 */
public final class ColumnContact {
    public interface Swimmer {
        ColumnContact a1$contact();
    }

    private long tick = Long.MIN_VALUE;
    private RegistryKey<World> dimension;
    private final ArrayList<Contact> contacts = new ArrayList<>(3);
    private int used;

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

    private static final class Contact {
        int cellY;
        double strength;
        boolean surface;
        double before, after;
    }

    private void touch(World world, BlockPos pos, ColumnField field, Entity entity, double strength, boolean surface) {
        if (dimension != world.getRegistryKey() || tick != world.getTime()) {
            dimension = world.getRegistryKey();
            tick = world.getTime();
            used = 0;
        }
        // 横のセルに移ると同じ高さを再訪する。高さと向きが一致した分だけをまとめる。
        for (int i = 0; i < used; i++) {
            Contact old = contacts.get(i);
            if (old.cellY != pos.getY() || Math.signum(old.strength) != Math.signum(strength)) continue;
            if (!stronger(strength, old.strength, surface && !old.surface)) return;
            if (outranked(world, pos, field, entity, strength, surface)) return;
            if (old.surface && !surface) entity.onLanding();
            old.strength = strength;
            old.surface = surface;
            upgrade(entity, i);
            return;
        }

        if (outranked(world, pos, field, entity, strength, surface)) return;
        if (used == contacts.size()) contacts.add(new Contact());
        Contact contact = contacts.get(used++);
        contact.cellY = pos.getY();
        contact.strength = strength;
        contact.surface = surface;
        var v = entity.getVelocity();
        contact.before = v.y;
        if (Math.abs(strength) == 1) {
            if (surface) entity.onBubbleColumnSurfaceCollision(strength < 0);
            else entity.onBubbleColumnCollision(strength < 0);
        } else {
            entity.setVelocity(v.x, endpoint(v.y, strength, surface), v.z);
            if (!surface) entity.onLanding();
        }
        contact.after = entity.getVelocity().y;
    }

    // 同一 tick 内の移動で強い柱に入り直した場合。後続の高さの速度上限も順に適用する。
    private void upgrade(Entity entity, int index) {
        double delta = 0;
        for (int i = index; i < used; i++) {
            Contact contact = contacts.get(i);
            contact.before += delta;
            double after = endpoint(contact.before, contact.strength, contact.surface);
            delta = after - contact.after;
            contact.after = after;
        }
        var v = entity.getVelocity();
        entity.setVelocity(v.x, v.y + delta, v.z);
    }

    // 同じ衝突走査内では最強のセルの順番で適用し、間にあるバニラ柱の速度上限も保つ。
    private static boolean outranked(World world, BlockPos pos, ColumnField field, Entity entity, double strength, boolean surface) {
        var box = entity.getBoundingBox();
        boolean weak = Math.abs(strength) < 1;
        if (!weak && surface) return false;
        int minX = MathHelper.floor(box.minX + 1e-7), maxX = MathHelper.floor(box.maxX - 1e-7);
        int minZ = MathHelper.floor(box.minZ + 1e-7), maxZ = MathHelper.floor(box.maxZ - 1e-7);
        if (minX == maxX && minZ == maxZ && (!weak || field.negative() == field.positive())) return false;
        int y = pos.getY();
        for (BlockPos at : BlockPos.iterate(minX, y, minZ, maxX, y, maxZ)) {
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
