package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.Oxidizable;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;

public final class CopperOxidation {
    // Degradable.tickDegradation の初回抽選。その後の近傍判定と抽選は元の銅に任せる。
    private static final float ATTEMPT_CHANCE = 0.05688889F;

    private CopperOxidation() {}

    public static void tick(ServerWorld world, BlockPos pos, Random random) {
        var cell = ComponentLookup.resolve(world, pos).orElse(null);
        if (cell == null) return;
        var changes = new ArrayList<ComponentReplacement>(2);
        for (var half : cell.components()) {
            var material = half.sourceBlock();
            if (!(material instanceof Oxidizable copper) || copper.getDegradationLevel() == Oxidizable.OxidationLevel.OXIDIZED) continue;
            if (random.nextFloat() < ATTEMPT_CHANCE) {
                copper.tryDegrade(material.getDefaultState(), world, pos, random)
                        .ifPresent(next -> changes.add(new ComponentReplacement(half, next)));
            }
        }
        if (!changes.isEmpty()) ComponentMutations.replaceComponents(world, pos, changes, MutationCause.natural());
    }
}
