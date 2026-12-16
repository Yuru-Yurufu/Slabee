package com.forestotzka.yurufu.slabee.network;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.component.BreakTargeting;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import net.minecraft.entity.player.BlockBreakingInfo;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.function.Function;

public record BreakOverlay(int miner, BlockPos pos, Side side, int stage) implements CustomPayload {
    public static final Id<BreakOverlay> ID = new Id<>(Identifier.of(Slabee.MOD_ID, "break_overlay"));
    public static final PacketCodec<RegistryByteBuf, BreakOverlay> CODEC = PacketCodec.of(
            (packet, buf) -> {
                buf.writeVarInt(packet.miner);
                buf.writeBlockPos(packet.pos);
                buf.writeEnumConstant(packet.side);
                buf.writeByte(packet.stage);
            },
            buf -> new BreakOverlay(buf.readVarInt(), buf.readBlockPos(), buf.readEnumConstant(Side.class), buf.readByte()));

    @Override
    public Id<BreakOverlay> getId() {
        return ID;
    }

    public enum Side {
        WHOLE, POSITIVE, NEGATIVE, END;

        public static Side of(PlayerEntity player, ComponentContainer cell) {
            if (!player.isSneaking()) return WHOLE;
            return BreakTargeting.select(player, cell).location() == ComponentLocation.POSITIVE ? POSITIVE : NEGATIVE;
        }

        public boolean covers(ComponentLocation slot) {
            return this == WHOLE || (this == POSITIVE && slot == ComponentLocation.POSITIVE)
                    || (this == NEGATIVE && slot == ComponentLocation.NEGATIVE);
        }
    }

    /** 同じセルを掘る全員の段階を、描画するハーフごとにまとめる。 */
    public record Stages(int positive, int negative, boolean split) {
        public static Stages collect(Iterable<BlockBreakingInfo> progress, Function<BlockBreakingInfo, Side> target) {
            int positive = -1;
            int negative = -1;
            boolean split = false;
            for (BlockBreakingInfo info : progress) {
                Side side = target.apply(info);
                split |= side != Side.WHOLE;
                if (side.covers(ComponentLocation.POSITIVE)) positive = Math.max(positive, info.getStage());
                if (side.covers(ComponentLocation.NEGATIVE)) negative = Math.max(negative, info.getStage());
            }
            return new Stages(positive, negative, split);
        }
    }

    /** Allows a client to distinguish native half breaks from vanilla or older servers. */
    public record VanillaPairs() implements CustomPayload {
        public static final VanillaPairs INSTANCE = new VanillaPairs();
        public static final Id<VanillaPairs> ID = new Id<>(Identifier.of(Slabee.MOD_ID, "vanilla_double_slabs"));

        @Override
        public Id<VanillaPairs> getId() {
            return ID;
        }
    }

    public record Ready() implements CustomPayload {
        public static final Ready INSTANCE = new Ready();
        public static final Id<Ready> ID = new Id<>(Identifier.of(Slabee.MOD_ID, "break_overlay_ready"));

        @Override
        public Id<Ready> getId() {
            return ID;
        }
    }
}
