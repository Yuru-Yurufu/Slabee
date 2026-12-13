package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.ComponentGeometry;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.List;

/** SLABEE_SCENE_ONLY=mushroom ./gradlew runScene */
final class MushroomScene {
    private static final List<Block> MATERIALS = List.of(Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM);

    private MushroomScene() {}

    private static BlockState half(Block material, Direction side) {
        Block slab = side.getAxis().isVertical() ? ModBlockMap.toSlab(material) : ModBlockMap.toVerticalSlab(material);
        return ComponentGeometry.normalizeDoubleState(slab.getDefaultState(), side);
    }

    static void build(ServerWorld world, int y) {
        // One row per occupied side. Each single has both inside and outside faces.
        for (Direction side : Direction.values()) {
            int z = 2 * side.getId();
            for (int i = 0; i < MATERIALS.size(); i++) {
                Block material = MATERIALS.get(i);
                var single = half(material, side).with(ConnectingBlock.FACING_PROPERTIES.get(side.getOpposite()), false)
                        .with(MushroomBlock.NORTH, false);
                world.setBlockState(new BlockPos(2 * i, y + 4, z), single);
                var pos = new BlockPos(2 * i + 7, y + 4, z);
                BlockState partner = half(MATERIALS.get((i + 1) % MATERIALS.size()), side.getOpposite()).with(MushroomBlock.NORTH, false);
                BlockState outer = side.getAxis().isVertical() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                        : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                                side.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
                world.setBlockState(pos, outer, Block.FORCE_STATE);
                var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
                if (side.getDirection() == Direction.AxisDirection.POSITIVE) entity.setSlabs(single, partner);
                else entity.setSlabs(partner, single);
            }
        }
        for (int i = 0; i < 2; i++) {
            var pos = new BlockPos(2 * i, y + 4, -5);
            var bottom = half(Blocks.RED_MUSHROOM_BLOCK, Direction.DOWN);
            var top = half(i == 0 ? Blocks.RED_MUSHROOM_BLOCK : Blocks.MUSHROOM_STEM, Direction.UP);
            world.setBlockState(pos, bottom);
            AbstractDoubleSlabBlock.stack(world, pos, bottom, top, false, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState());
            var removed = ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow();
            ComponentMutations.removeComponent(world, removed, MutationCause.natural());
        }
        // A stone beyond the half-cell gap must not cull this inset face.
        world.setBlockState(new BlockPos(5, y + 4, 2 * Direction.WEST.getId()), Blocks.STONE.getDefaultState());
    }

    /** Compare the baked quad at each vertex with the same point on the actual vanilla face. */
    static void verifyModels(MinecraftClient client) {
        var models = client.getBlockRenderManager();
        var random = Random.create(0);
        for (Block material : MATERIALS) {
            for (Direction side : Direction.values()) {
                for (int bits = 0; bits < 64; bits++) {
                    var single = half(material, side);
                    var full = material.getDefaultState();
                    for (Direction face : Direction.values()) {
                        var bit = ConnectingBlock.FACING_PROPERTIES.get(face);
                        boolean outside = (bits & (1 << face.getId())) != 0;
                        single = single.with(bit, outside);
                        full = full.with(bit, outside);
                    }
                    for (Direction face : Direction.values()) {
                        var cull = face == side.getOpposite() ? null : face;
                        var quads = models.getModel(single).getQuads(single, cull, random);
                        var reference = models.getModel(full).getQuads(full, face, random).getFirst();
                        if (quads.size() != 1 || !matches(quads.getFirst(), reference, side)) {
                            throw new IllegalStateException("Mushroom model " + single + " on " + face);
                        }
                    }
                }
            }
        }
    }

    private static boolean matches(BakedQuad half, BakedQuad full, Direction side) {
        if (half.getSprite() != full.getSprite() || half.getFace() != full.getFace()) return false;
        int normal = full.getFace().getAxis().ordinal();
        int split = side.getAxis().ordinal();
        for (int i = 0; i < 4; i++) {
            float splitCoord = vertex(half, i, split);
            float expected = (vertex(full, i, split) + (side.getDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) / 2;
            if (Math.abs(splitCoord - expected) > 1e-5) return false;
            // Interpolate the full sprite in the two axes tangent to this face.
            float u = 0, v = 0;
            for (int j = 0; j < 4; j++) {
                float weight = 1;
                for (int axis = 0; axis < 3; axis++) {
                    if (axis == normal) continue;
                    float at = vertex(half, i, axis);
                    weight *= vertex(full, j, axis) > .5f ? at : 1 - at;
                }
                u += weight * vertex(full, j, 4);
                v += weight * vertex(full, j, 5);
            }
            // Independent quads receive a small atlas bleed inset when baking.
            var sprite = full.getSprite();
            if (Math.abs(vertex(half, i, 4) - u) > .01 * (sprite.getMaxU() - sprite.getMinU())
                    || Math.abs(vertex(half, i, 5) - v) > .01 * (sprite.getMaxV() - sprite.getMinV())) return false;
        }
        return true;
    }

    private static float vertex(BakedQuad quad, int index, int field) {
        int[] data = quad.getVertexData();
        return Float.intBitsToFloat(data[index * (data.length / 4) + field]);
    }
}
