package com.forestotzka.yurufu.slabee.gametest.falling;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.component.*;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtElement;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.Set;

/** B1 v1. The vanilla render state and the persisted component must describe the same half. */
public record FallingPayload(BlockState state, ContainerKind kind, ComponentLocation slot, Direction.Axis axis) {
    public static final String KEY = "slabee:falling_component";

    // Explicit identity allowlist. A slab tag or another mod's SlabBlock subclass cannot opt itself in.
    private static final Set<Block> BLOCKS = Set.of(ModBlocks.SAND_SLAB, ModBlocks.SAND_VERTICAL_SLAB,
            ModBlocks.RED_SAND_SLAB, ModBlocks.RED_SAND_VERTICAL_SLAB, ModBlocks.GRAVEL_SLAB, ModBlocks.GRAVEL_VERTICAL_SLAB,
            ModBlocks.WHITE_CONCRETE_POWDER_SLAB, ModBlocks.WHITE_CONCRETE_POWDER_VERTICAL_SLAB);

    static boolean accepts(Block block) {
        return BLOCKS.contains(block);
    }

    static FallingPayload from(ComponentRef ref) {
        return new FallingPayload(ref.state().with(Properties.WATERLOGGED, false), ref.kind(), ref.location(), ref.axis());
    }

    Direction side() {
        if (state.getBlock() instanceof VerticalSlabBlock) return state.get(VerticalSlabBlock.FACING);
        return state.get(SlabBlock.TYPE) == SlabType.TOP ? Direction.UP : Direction.DOWN;
    }

    BlockState hardened() {
        if (state.isOf(ModBlocks.WHITE_CONCRETE_POWDER_SLAB)) return ModBlocks.WHITE_CONCRETE_SLAB.getStateWithProperties(state);
        if (state.isOf(ModBlocks.WHITE_CONCRETE_POWDER_VERTICAL_SLAB)) return ModBlocks.WHITE_CONCRETE_VERTICAL_SLAB.getStateWithProperties(state);
        return state;
    }

    public NbtCompound write() {
        var data = new NbtCompound();
        data.putInt("version", 1);
        data.put("state", NbtHelper.fromBlockState(state));
        data.putString("kind", kind.name());
        data.putString("slot", slot.name());
        data.putString("axis", axis.name());
        return data;
    }

    public static FallingPayload read(NbtCompound data, BlockState vanillaState) {
        if (!data.contains("version", NbtElement.INT_TYPE) || data.getInt("version") != 1 || !accepts(vanillaState.getBlock())
                || !NbtHelper.fromBlockState(vanillaState).equals(data.get("state"))) return null;
        try {
            var p = new FallingPayload(vanillaState, ContainerKind.valueOf(data.getString("kind")),
                    ComponentLocation.valueOf(data.getString("slot")), Direction.Axis.valueOf(data.getString("axis")));
            Direction side = p.side();
            if (side.getAxis() != p.axis || p.kind.isDouble() != p.slot.isDoubleSlot()
                    || (p.kind.shape() == ComponentShape.HORIZONTAL) != p.axis.isVertical()
                    || (p.kind.isDouble() && ComponentGeometry.doubleSide(p.axis, p.slot) != side)
                    || ComponentGeometry.normalizeDoubleState(vanillaState, side) != vanillaState) return null;
            return p;
        } catch (IllegalArgumentException unknownEnum) {
            return null;
        }
    }
}
