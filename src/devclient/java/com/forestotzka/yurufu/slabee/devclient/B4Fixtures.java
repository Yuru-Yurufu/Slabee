package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * B4 の測定用の配置（fixture）。すべて同じ規則で並べるので、試行ごと・コミットごとに同じ配置になる。
 * <p>
 * 異種のダブルハーフは、全種類のハーフから決まった式で上下（縦なら東西・南北）の組み合わせを選び、
 * 4マスに1つを縦のダブルハーフにする。比較用の対照（バニラのダブル・単体のハーフ）は、
 * 同じ位置に「上（正）側の素材」で置く。
 */
final class B4Fixtures {
    enum Kind { EMPTY, SLABEE_DOUBLE, VANILLA_DOUBLE, SINGLE_SLAB, BUBBLE, FIRE, WORK }

    record Fixture(String name, Kind kind, int width, int depth, String note) {
        int count() {
            if (kind == Kind.WORK) return B4Work.LANES;
            if (kind == Kind.FIRE) return B4Fire.SOURCES;
            return kind == Kind.EMPTY ? 0 : width * depth;
        }
    }

    /** 置いておくだけ・描画の場面で使う fixture（並び順は試行ごとにずらす） */
    static final List<Fixture> GRID_FIXTURES = List.of(
            new Fixture("empty", Kind.EMPTY, 100, 100, "何も置いていない（基準）"),
            new Fixture("slabee_double_1k", Kind.SLABEE_DOUBLE, 40, 25, "異種のダブルハーフ 1,000個"),
            new Fixture("slabee_double_10k", Kind.SLABEE_DOUBLE, 100, 100, "異種のダブルハーフ 10,000個"),
            new Fixture("vanilla_double_10k", Kind.VANILLA_DOUBLE, 100, 100, "対照：同じ素材のバニラのダブル（容器なし）10,000個"),
            new Fixture("single_slab_10k", Kind.SINGLE_SLAB, 100, 100, "対照：同じ素材の単体のハーフ 10,000個")
    );

    /** 保存と読み直しの場面で使う fixture */
    static final List<Fixture> SAVE_FIXTURES = List.of(
            GRID_FIXTURES.get(0), GRID_FIXTURES.get(2), GRID_FIXTURES.get(3), GRID_FIXTURES.get(4));

    /** 慣らし運転に使う fixture（Slabee のコードが一番多く動く場所） */
    static final Fixture WARMUP = GRID_FIXTURES.get(2);

    private B4Fixtures() {}

    static Fixture byName(String name) {
        for (Fixture f : GRID_FIXTURES) {
            if (f.name().equals(name)) return f;
        }
        throw new IllegalArgumentException("Unknown fixture " + name);
    }

    /** fixture を置く場所の左下（北西）の x。fixture ごとに 1,000 ブロック離して、互いのチャンクが同時に読み込まれないようにする */
    static int originX(Fixture fixture) {
        // 水槽はどの配置でも同じチャンク内に収める。
        if (fixture.kind() == Kind.BUBBLE) return 2048 + 1024 * B4Bubbles.FIXTURES.indexOf(fixture);
        if (fixture == B4Work.WARMUP) return 1024;
        if (fixture.kind() == Kind.WORK) return 2048 + 1024 * B4Work.FIXTURES.indexOf(fixture);
        if (fixture.kind() == Kind.FIRE) return 2048 + 1024 * B4Fire.FIXTURES.indexOf(fixture);
        return 2000 + GRID_FIXTURES.indexOf(fixture) * 1000;
    }

    static final int ORIGIN_Z = 0;

    static List<Block> palette() {
        return SceneBuilder.allSlabs();
    }

    /** fixture を組み立てる（サーバーのスレッドで呼ぶ）。置いた数を返す */
    static int build(ServerWorld world, int y, Fixture fixture, int originX, int originZ) {
        if (fixture.kind() == Kind.FIRE) return B4Fire.build(world, y, fixture, originX, originZ);
        if (fixture.kind() == Kind.BUBBLE) return B4Bubbles.build(world, y, fixture, originX, originZ);
        if (fixture.kind() == Kind.EMPTY) return 0;
        List<Block> palette = palette();
        int n = palette.size();
        int placed = 0;
        for (int dx = 0; dx < fixture.width(); dx++) {
            for (int dz = 0; dz < fixture.depth(); dz++) {
                int i = dx * fixture.depth() + dz;
                Block positive = palette.get(i % n);
                Block negative = palette.get((i * 31 + 7) % n);
                boolean vertical = (i % 4) == 3;
                boolean axisZ = ((i / 4) % 2) == 1;
                BlockPos pos = new BlockPos(originX + dx, y, originZ + dz);
                switch (fixture.kind()) {
                    case SLABEE_DOUBLE -> {
                        if (vertical) {
                            SceneBuilder.placeDoubleVertical(world, pos, axisZ ? "z" : "x",
                                    ModBlockMap.slabToVerticalSlab(positive), ModBlockMap.slabToVerticalSlab(negative));
                        } else {
                            SceneBuilder.placeDouble(world, pos, positive, negative);
                        }
                    }
                    case VANILLA_DOUBLE -> world.setBlockState(pos,
                            positive.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE), 3);
                    case SINGLE_SLAB -> {
                        if (vertical) {
                            Block single = ModBlockMap.slabToVerticalSlab(positive);
                            BlockState state = single.getDefaultState();
                            if (state.contains(VerticalSlabBlock.FACING)) {
                                state = state.with(VerticalSlabBlock.FACING, axisZ ? Direction.SOUTH : Direction.EAST);
                            }
                            world.setBlockState(pos, state, 3);
                        } else {
                            world.setBlockState(pos, positive.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM), 3);
                        }
                    }
                    default -> {}
                }
                placed++;
            }
        }
        return placed;
    }

    /** 保存の前後で比べるための、fixture の全マスの状態（ダブルハーフは中のハーフの id と軸も含む） */
    static Map<BlockPos, String> snapshot(ServerWorld world, int y, Fixture fixture, int originX, int originZ) {
        Map<BlockPos, String> result = new LinkedHashMap<>();
        if (fixture.kind() == Kind.EMPTY) return result;
        for (int dx = 0; dx < fixture.width(); dx++) {
            for (int dz = 0; dz < fixture.depth(); dz++) {
                BlockPos pos = new BlockPos(originX + dx, y, originZ + dz);
                result.put(pos, signature(world, pos));
            }
        }
        return result;
    }

    static String signature(ServerWorld world, BlockPos pos) {
        StringBuilder sb = new StringBuilder(world.getBlockState(pos).toString());
        BlockEntity be = world.getBlockEntity(pos);
        if (be instanceof AbstractDoubleSlabBlockEntity entity) {
            sb.append(" +").append(entity.getPositiveSlabId()).append(" -").append(entity.getNegativeSlabId());
            if (be instanceof DoubleVerticalSlabBlockEntity vertical) {
                sb.append(" axis=").append(vertical.getAxis());
            }
        }
        return sb.toString();
    }

    static String id(Block block) {
        return Registries.BLOCK.getId(block).toString();
    }
}
