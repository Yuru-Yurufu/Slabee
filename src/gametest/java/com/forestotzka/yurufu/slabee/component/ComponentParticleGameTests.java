package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.CheckedRandom;

import java.util.ArrayList;
import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class ComponentParticleGameTests implements FabricGameTest {
    private record Emission(ParticleType<?> type, Vec3d point) {}

    private static List<Emission> sample(TestContext ctx, ComponentRef ref, Direction face, double fraction, boolean hit) {
        var emitted = new ArrayList<Emission>();
        var random = new CheckedRandom(37) {
            @Override public double nextDouble() { return fraction; }

            @Override public int nextInt(int bound) {
                return switch (bound) {
                    case 6 -> face.getId();
                    case 5, 10, 16 -> hit ? 0 : 1;
                    case 15 -> hit ? 1 : 0;
                    default -> throw new AssertionError("表示確率 " + bound);
                };
            }
        };
        ComponentParticles.sample(ref, ctx.getWorld(), random, (effect, p) -> {
            if (effect instanceof BlockStateParticleEffect dust)
                ctx.assertTrue(dust.getBlockState().isOf(ref.sourceBlock()), "砂ぼこりの色の元素材");
            emitted.add(new Emission(effect.getType(), p.subtract(Vec3d.of(ref.pos()))));
        });
        return emitted;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dripFacesAndPartialNeighbors(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(new BlockPos(2, 12, 2));
        for (Block source : List.of(Blocks.CRYING_OBSIDIAN, Blocks.WET_SPONGE)) {
            for (Direction side : Direction.values()) {
                var state = half(source, side);
                double q = side.getDirection() == Direction.AxisDirection.POSITIVE ? 0.75 : 0.25;
                for (boolean single : List.of(true, false)) {
                    if (single) world.setBlockState(pos, state, Block.FORCE_STATE);
                    else pair(world, pos, side, state, half(Blocks.STONE, side.getOpposite()));
                    var ref = ComponentLookup.resolve(world, pos).orElseThrow().components().stream()
                            .filter(c -> c.side() == side).findFirst().orElseThrow();
                    for (Direction face : Direction.values()) {
                        var drops = sample(ctx, ref, face, q, true);
                        boolean exposed = face != Direction.UP && (single || face != side.getOpposite());
                        ctx.assertTrue(drops.size() == (exposed ? 1 : 0), source + " " + side + "/" + face + "/" + single);
                        if (!exposed) continue;
                        double offset = source == Blocks.CRYING_OBSIDIAN ? 0.1 : 0.05;
                        var inside = drops.getFirst().point.offset(face, -offset - 1.e-5);
                        ctx.assertTrue(ref.localBox().contains(inside), "露出面の外から発生");
                        ctx.assertTrue(drops.getFirst().type == (source == Blocks.CRYING_OBSIDIAN
                                ? ParticleTypes.DRIPPING_OBSIDIAN_TEAR : ParticleTypes.DRIPPING_WATER), "粒子の種類");
                        if (side.getAxis() != face.getAxis())
                            ctx.assertTrue(sample(ctx, ref, face, 1-q, true).isEmpty(), "相方の面積");
                        if (ref.reachesCellFace(face)) {
                            world.setBlockState(pos.offset(face), Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
                            ctx.assertTrue(sample(ctx, ref, face, q, true).isEmpty(), "ふさがれた外面");
                            world.setBlockState(pos.offset(face), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
                        }
                    }
                    if (source == Blocks.CRYING_OBSIDIAN)
                        ctx.assertTrue(sample(ctx, ref, Direction.NORTH, q, false).isEmpty(), "黒曜石の1/5抽選");
                }
            }
        }
        world.setBlockState(pos, half(Blocks.CRYING_OBSIDIAN, Direction.EAST), Block.FORCE_STATE);
        world.setBlockState(pos.east(), half(Blocks.STONE, Direction.DOWN), Block.FORCE_STATE);
        var ref = ComponentLookup.get(world, pos, ComponentLocation.SINGLE).orElseThrow();
        ctx.assertTrue(sample(ctx, ref, Direction.EAST, 0.25, true).isEmpty()
                && sample(ctx, ref, Direction.EAST, 0.75, true).size() == 1, "隣の下半分だけが覆う面");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "material_particles")
    public void sporesRainPetalsAndFallingDust(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(new BlockPos(2, 15, 2));
        float rain = world.getRainGradient(1);
        int sources = 0;
        try {
            world.setRainGradient(1);
            ctx.assertTrue(world.hasRain(pos.up()), "葉の雨だれ用の雨");
            for (Block source : Registries.BLOCK) {
                if (ModBlockMap.originalToSlab(source) == null || !(source instanceof LeavesBlock
                        || source instanceof FallingBlock || source == Blocks.MYCELIUM)) continue;
                sources++;
                var face = source == Blocks.MYCELIUM ? Direction.UP : Direction.DOWN;
                var types = source instanceof LeavesBlock
                        ? (source == Blocks.CHERRY_LEAVES ? List.of(ParticleTypes.DRIPPING_WATER, ParticleTypes.CHERRY_LEAVES)
                            : List.of(ParticleTypes.DRIPPING_WATER))
                        : List.of(source == Blocks.MYCELIUM ? ParticleTypes.MYCELIUM : ParticleTypes.FALLING_DUST);
                for (Direction side : Direction.values()) {
                    for (boolean single : List.of(true, false)) {
                        var state = half(source, side);
                        if (single) world.setBlockState(pos, state, Block.FORCE_STATE);
                        else pair(world, pos, side, state, half(Blocks.STONE, side.getOpposite()));
                        var ref = ComponentLookup.resolve(world, pos).orElseThrow().components().stream()
                                .filter(c -> c.side() == side).findFirst().orElseThrow();
                        double q = side.getDirection() == Direction.AxisDirection.POSITIVE ? 0.75 : 0.25;
                        var found = sample(ctx, ref, face, q, true);
                        List<?> expected = single || face != side.getOpposite() ? types : List.of();
                        if (!single && side == Direction.DOWN && source instanceof LeavesBlock) {
                            expected = source == Blocks.CHERRY_LEAVES ? List.of(ParticleTypes.CHERRY_LEAVES) : List.of();
                        }
                        ctx.assertTrue(found.stream().map(Emission::type).toList().equals(expected), source + " " + side + "/" + single);
                        for (var particle : found) {
                            double offset = face == Direction.UP ? 0.1 : 0.05;
                            ctx.assertTrue(ref.localBox().contains(particle.point.offset(face, -offset - 1.e-5)), "発生面の高さ");
                        }
                        ctx.assertTrue(sample(ctx, ref, face, q, false).isEmpty(), "確率外の発生");
                    }
                }
            }
            pair(world, pos, Direction.DOWN, half(Blocks.OAK_LEAVES, Direction.DOWN), half(Blocks.OAK_LEAVES, Direction.UP));
            var bottom = ComponentLookup.get(world, pos, ComponentLocation.NEGATIVE).orElseThrow();
            ctx.assertTrue(sample(ctx, bottom, Direction.DOWN, 0.25, true).size() == 1, "葉だけのダブルの下面は雨だれ");
            world.setRainGradient(0);
            ctx.assertTrue(sample(ctx, bottom, Direction.DOWN, 0.25, true).isEmpty(), "晴天では雨だれなし");
            ctx.assertTrue(sources == 30, "対象の素材数 " + sources);
        } finally {
            world.setRainGradient(rain);
        }
        ctx.complete();
    }
}
