package com.forestotzka.yurufu.slabee.model;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.component.MushroomFaces;
import com.mojang.datafixers.util.Either;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ConnectingBlock;
import net.minecraft.client.render.model.json.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.SpriteIdentifier;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Bake a vanilla cuboid for each component state. Doubles already render these same models. */
final class MushroomSlabModels {
    private MushroomSlabModels() {}

    static void register(ModelLoadingPlugin.Context loader) {
        for (Block material : List.of(Blocks.RED_MUSHROOM_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM)) {
            var outer = sprite(Registries.BLOCK.getId(material).getPath());
            var textures = Map.of("outside", outer, "inside", sprite("mushroom_block_inside"), "particle", outer);
            for (Block block : List.of(ModBlockMap.toSlab(material), ModBlockMap.toVerticalSlab(material))) {
                loader.registerBlockStateResolver(block, ctx -> {
                    for (BlockState state : block.getStateManager().getStates()) {
                        ctx.setModel(state, new JsonUnbakedModel(Identifier.ofVanilla("block/block"), List.of(element(state)),
                                textures, true, null, ModelTransformation.NONE, List.of()));
                    }
                });
            }
        }
    }

    private static Either<SpriteIdentifier, String> sprite(String name) {
        return Either.left(new SpriteIdentifier(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE, Identifier.ofVanilla("block/" + name)));
    }

    private static ModelElement element(BlockState state) {
        Direction side = MushroomFaces.occupiedSide(state);
        var from = new Vector3f(0);
        var to = new Vector3f(16);
        if (side != null) {
            var split = side.getDirection() == Direction.AxisDirection.POSITIVE ? from : to;
            split.setComponent(side.getAxis().ordinal(), 8);
        }
        var faces = new EnumMap<Direction, ModelElementFace>(Direction.class);
        for (Direction face : Direction.values()) {
            boolean outside = state.get(ConnectingBlock.FACING_PROPERTIES.get(face));
            // The inset face can be seen through the gap even with an opaque block in the next cell.
            Direction cull = face.getOpposite() == side ? null : face;
            // Vanilla's unlocked north-face rotations reverse both texture axes on the inside caps.
            // ModelElement supplies the normal world-aligned UV crop for all other faces.
            float[] uv = null;
            if (!outside && face.getAxis().isVertical()) {
                uv = face == Direction.UP
                        ? new float[]{16 - from.x, 16 - from.z, 16 - to.x, 16 - to.z}
                        : new float[]{16 - from.x, to.z, 16 - to.x, from.z};
            }
            faces.put(face, new ModelElementFace(cull, -1, outside ? "#outside" : "#inside", new ModelElementTexture(uv, 0)));
        }
        return new ModelElement(from, to, faces, null, true);
    }
}
