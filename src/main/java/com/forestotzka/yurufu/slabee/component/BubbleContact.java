package com.forestotzka.yurufu.slabee.component;

import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;

/** Entity ごとに、その tick で触れた各セル・各方向の最強の更新を保持する。 */
public final class BubbleContact {
    public interface Swimmer {
        BubbleContact slabee$contact(boolean create);
    }

    private long tick = Long.MIN_VALUE;
    private RegistryKey<World> dimension;
    private final ArrayList<Contact> contacts = new ArrayList<>(3);
    private int used;

    public static boolean apply(World world, BlockPos pos, Entity entity) {
        var field = BubbleSource.read(world, pos);
        if (field == null) return false;
        var box = entity.getBoundingBox();
        double negative = field.negative() != 0 && field.touches(pos, box, false) ? field.negative() : 0;
        double positive = field.positive() != 0 && field.touches(pos, box, true) ? field.positive() : 0;
        if (negative == 0 && positive == 0) return true;

        boolean surface = world.getBlockState(pos.up()).isAir();
        if (surface && world instanceof ServerWorld server) surfaceParticles(server, pos, field, negative, positive);
        if (surface && entity instanceof BubbleBoat boat) {
            // セル間の上書き順はバニラの衝突走査に任せ、セル内では正側を最後にする。
            boat.slabee$surface(positive != 0 ? positive : negative);
            return true;
        }
        var contact = ((Swimmer)entity).slabee$contact(true);
        if (negative * positive > 0) {
            contact.touch(world, pos, entity, Math.abs(negative) > Math.abs(positive) ? negative : positive, surface);
        } else {
            if (negative != 0) contact.touch(world, pos, entity, negative, surface);
            if (positive != 0) contact.touch(world, pos, entity, positive, surface);
        }
        return true;
    }

    // バニラは水面のセルに触れるたびに、しぶきと小泡を2組ずつ送る。触れた発生源の半面の上にだけ出す。
    private static void surfaceParticles(ServerWorld world, BlockPos pos, BubbleSource field, double negative, double positive) {
        var random = world.getRandom();
        for (int i = 0; i < 2; i++) {
            Vec3d splash = surfacePoint(pos, field, negative, positive, random);
            world.spawnParticles(ParticleTypes.SPLASH, splash.x, splash.y, splash.z, 1, 0, 0, 0, 1);
            Vec3d bubble = surfacePoint(pos, field, negative, positive, random);
            world.spawnParticles(ParticleTypes.BUBBLE, bubble.x, bubble.y, bubble.z, 1, 0, .01, 0, .2);
        }
    }

    private static Vec3d surfacePoint(BlockPos pos, BubbleSource field, double negative, double positive, Random random) {
        double along = random.nextDouble(), across = random.nextDouble();
        if (negative == 0) along = .5 + along * .5;
        else if (positive == 0) along *= .5;
        return new Vec3d(pos.getX() + (field.alongX() ? along : across), pos.getY() + 1,
                pos.getZ() + (field.alongX() ? across : along));
    }

    private static final class Contact {
        long cell;
        boolean vanilla;
        double strength;
        boolean surface;
        double before, after;
    }

    private void touch(World world, BlockPos pos, Entity entity, double strength, boolean surface) {
        if (dimension != world.getRegistryKey() || tick != world.getTime()) {
            dimension = world.getRegistryKey();
            tick = world.getTime();
            used = 0;
        }
        long cell = pos.asLong();
        for (int i = 0; i < used; i++) {
            Contact old = contacts.get(i);
            if (old.vanilla || old.cell != cell || Math.signum(old.strength) != Math.signum(strength)) continue;
            if (!stronger(strength, old.strength, surface && !old.surface)) return;
            if (old.surface && !surface) entity.onLanding();
            old.strength = strength;
            old.surface = surface;
            upgrade(entity, i);
            return;
        }

        Contact contact = nextContact();
        contact.vanilla = false;
        contact.cell = cell;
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

    private Contact nextContact() {
        if (used == contacts.size()) contacts.add(new Contact());
        return contacts.get(used++);
    }

    public boolean tracking(World world) {
        return tick == world.getTime() && dimension == world.getRegistryKey();
    }

    // 強い半面に入り直したとき、途中で通ったバニラ柱の速度上限も保つ。
    public void recordVanilla(boolean drag, boolean surface, double before, double after) {
        Contact contact = nextContact();
        contact.vanilla = true;
        contact.strength = drag ? -1 : 1;
        contact.surface = surface;
        contact.before = before;
        contact.after = after;
    }

    // 同一 tick 内の移動で強い柱に入り直した場合。後続のセルの速度上限も順に適用する。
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

    private static boolean stronger(double other, double current, boolean atSurface) {
        return Math.signum(other) == Math.signum(current) && Math.abs(other) > Math.abs(current)
                || other == current && atSurface;
    }

    private static double endpoint(double y, double strength, boolean surface) {
        if (strength > 0) return Math.min((surface ? 1.8 : .7) * strength, y + (surface ? .1 : .06) * strength);
        if (strength < 0) return Math.max((surface ? .9 : .3) * strength, y + .03 * strength);
        return y;
    }
}
