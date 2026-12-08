package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.SlabeeUtils;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.function.ToIntFunction;

import static com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock.LIGHT_LEVEL;

public abstract class AbstractDoubleSlabBlockEntity extends BlockEntity {
    protected final Identifier defaultPositiveSlabId;
    protected final Identifier defaultNegativeSlabId;
    protected final BlockState defaultPositiveSlabState;
    protected final BlockState defaultNegativeSlabState;
    protected Identifier positiveSlabId;
    protected Identifier negativeSlabId;
    protected BlockState positiveSlabState;
    protected BlockState negativeSlabState;
    protected final BlockState defaultBlockState = this.getCachedState();
    protected BlockState blockState = defaultBlockState;
    public static ToIntFunction<BlockState> LUMINANCE = (state) -> (Integer)state.get(LIGHT_LEVEL);

    private boolean init = true;

    public AbstractDoubleSlabBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Identifier defaultPositiveSlabId, Identifier defaultNegativeSlabId) {
        super(type, pos, state);

        this.defaultPositiveSlabId = defaultPositiveSlabId;
        this.defaultNegativeSlabId = defaultNegativeSlabId;
        this.defaultPositiveSlabState = Registries.BLOCK.get(defaultPositiveSlabId).getDefaultState();
        this.defaultNegativeSlabState = Registries.BLOCK.get(defaultNegativeSlabId).getDefaultState();

        this.positiveSlabId = this.defaultPositiveSlabId;
        this.negativeSlabId = this.defaultNegativeSlabId;
        this.positiveSlabState = this.defaultPositiveSlabState;
        this.negativeSlabState = this.defaultNegativeSlabState;
    }

    public Identifier getPositiveSlabId() {
        return positiveSlabId;
    }

    public void setPositiveSlabId(Identifier id) {
        this.positiveSlabId = id;
        updatePositiveSlabState();
        updateBlockProperties();
    }

    public Identifier getNegativeSlabId() {
        return negativeSlabId;
    }

    public void setNegativeSlabId(Identifier id) {
        if (id.equals(Identifier.of(Slabee.MOD_ID, "dirt_path_slab"))) {
            this.negativeSlabId = Identifier.of(Slabee.MOD_ID, "dirt_slab");
        } else {
            this.negativeSlabId = id;
        }
        updateNegativeSlabState();
        updateBlockProperties();
    }

    /** チャンクの描画を組み立てるときに、両側のハーフをモデルへ渡す（Fabric の RenderDataBlockEntity） */
    public Object getRenderData() {
        return new DoubleSlabRenderData(this.positiveSlabState, this.negativeSlabState, this.isRenderDataX());
    }

    /** 描画データ用。縦のダブルハーフだけが上書きする */
    protected boolean isRenderDataX() {
        return false;
    }

    public BlockState getPositiveSlabState() {
        return this.positiveSlabState;
    }

    public BlockState getNegativeSlabState() {
        return this.negativeSlabState;
    }

    public int getPositiveRenderLayerType() {
        Block block = Registries.BLOCK.get(this.positiveSlabId);
        return getRenderLayerType(block);
    }

    public int getNegativeRenderLayerType() {
        Block block = Registries.BLOCK.get(this.negativeSlabId);
        return getRenderLayerType(block);
    }

    public int getRenderLayerType(Block block) {
        if (SlabeeUtils.isCutoutMippedSlabs(block)) {
            return 1;
        } else if (ModBlockMap.toSlab(block) == ModBlocks.GLASS_SLAB) {
            return 2;
        } else if (SlabeeUtils.isTranslucentSlabs(block)) {
            return 3;
        } else {
            return 0;
        }
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        NbtCompound nbt = this.createComponentlessNbt(registryLookup);
        // 描画用の状態は通信だけに載せる。チャンクの保存形式は従来どおり。
        nbt.putInt("positive_render_state", Block.getRawIdFromState(positiveSlabState));
        nbt.putInt("negative_render_state", Block.getRawIdFromState(negativeSlabState));
        return nbt;
    }

    protected void finishReadingSlabs(NbtCompound nbt) {
        updateSlabState();
        positiveSlabState = readRenderState(nbt, "positive_render_state", positiveSlabState);
        negativeSlabState = readRenderState(nbt, "negative_render_state", negativeSlabState);
        updateBlockProperties();
    }

    private static BlockState readRenderState(NbtCompound nbt, String key, BlockState fallback) {
        if (nbt.contains(key, NbtCompound.INT_TYPE)) {
            BlockState state = Block.getStateFromRawId(nbt.getInt(key));
            if (state.isOf(fallback.getBlock())) return state;
        }
        return fallback;
    }

    /** 通知より先に両側と外側を揃える。外側が同じ場合も描画と隣の状態を更新する。 */
    public boolean replaceSlabStates(ServerWorld world, BlockState positive, BlockState negative, BlockState outer) {
        BlockState oldOuter = getCachedState();
        BlockState oldSummary = blockState;
        BlockState oldPositive = positiveSlabState;
        BlockState oldNegative = negativeSlabState;
        setSlabStates(positive, negative, outer);
        boolean committed = outer == oldOuter;
        try {
            if (!committed) committed = world.setBlockState(pos, outer, Block.FORCE_STATE);
        } finally {
            if (!committed) {
                setSlabStates(oldPositive, oldNegative, oldSummary);
                if (world.getBlockState(pos) == outer) world.setBlockState(pos, oldOuter, Block.FORCE_STATE);
            }
        }
        if (!committed) return false;
        init = false;
        markDirty();
        world.updateListeners(pos, oldOuter, outer, Block.NOTIFY_ALL);
        world.updateNeighbors(pos, outer.getBlock());
        outer.updateNeighbors(world, pos, Block.NOTIFY_LISTENERS);
        return true;
    }

    private void setSlabStates(BlockState positive, BlockState negative, BlockState outer) {
        positiveSlabState = positive;
        negativeSlabState = negative;
        positiveSlabId = Registries.BLOCK.getId(positive.getBlock());
        negativeSlabId = Registries.BLOCK.getId(negative.getBlock());
        blockState = outer;
    }

    public void updateBlockProperties() {
        if (world != null) {
            if (!this.world.isClient()) {
                this.blockState = SlabeeUtils.getAbstractState(positiveSlabState, negativeSlabState, world.getBlockState(pos));
                world.setBlockState(pos, this.blockState, 3);
                this.markDirty();
                world.updateListeners(this.pos, this.getCachedState(), this.blockState, 3);
            } else {
                // クライアント：両側のハーフが変わったら、チャンクの描画を組み立て直す
                world.updateListeners(this.pos, this.getCachedState(), this.getCachedState(), 3);
            }
        } else {
            this.blockState = this.defaultBlockState;
        }
    }

    public void serverTick(World world, BlockPos pos, BlockState state) {
        if (init) {
            updateBlockProperties();
            init = false;
        }
    }

    public BlockState getBlockState() {
        return this.blockState;
    }

    protected void updateSlabState() {
        updatePositiveSlabState();
        updateNegativeSlabState();
    }

    protected abstract void updatePositiveSlabState();
    protected abstract void updateNegativeSlabState();

    protected boolean isTrueSlabId(Identifier i) {
        Block block = Registries.BLOCK.get(i);
        return DoubleSlabUtils.isTrueSlabId(i) && (block instanceof SlabBlock || block instanceof VerticalSlabBlock);
    }

    public abstract VoxelShape getPositiveOutlineShape();
    public abstract VoxelShape getNegativeOutlineShape();

}
