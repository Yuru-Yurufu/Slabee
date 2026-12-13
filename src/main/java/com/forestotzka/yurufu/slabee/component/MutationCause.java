package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.LeafSlabBlock;
import com.forestotzka.yurufu.slabee.block.LeafVerticalSlabBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * ハーフを変更する理由（virtual-components.md「Mutation causes and results」）。
 * 「ドロップするか」の真偽値ではなく理由そのものを渡し、ドロップ・音・パーティクル・ゲームイベントを理由から決める。
 *
 * @param kind   理由の種類
 * @param entity 原因になったエンティティ（プレイヤーの破壊ならプレイヤー）。ないときは null
 * @param tool   使った道具。ないときは {@link ItemStack#EMPTY}
 */
public record MutationCause(Kind kind, @Nullable Entity entity, ItemStack tool) {
    public enum Kind {
        /** サバイバル（アドベンチャー含む）のプレイヤーが壊した。通常のドロップ、破壊の音とパーティクル、BLOCK_DESTROY */
        SURVIVAL_BREAK(true, true),
        /** クリエイティブのプレイヤーが壊した。ドロップなし、破壊の音とパーティクル、BLOCK_DESTROY */
        CREATIVE_BREAK(false, true),
        /** 道具でハーフを変えた。使用音と耐久は機能側が扱う */
        ITEM_USE(false, false),
        /** Water bottles emit their own vanilla FLUID_PLACE event. */
        POUR_WATER(false, false),
        /** 自然変化。取り除く場合の素材ごとのドロップは呼び出し側が出す */
        NATURAL(false, false),
        /** 葉の自然消滅。葉ハーフだけが道具なしでドロップする */
        LEAF_DECAY(true, false),
        /** 燃えて消えた。ドロップ・破壊音なし、ハーフごとに BLOCK_DESTROY */
        COMBUSTION(false, false),
        /** 落下するブロックに移った。ハーフは消えずに移動するので、ドロップ・効果なし */
        FALLING_TRANSFER(false, false);

        private final boolean dropsLoot;
        private final boolean breakEffects;

        Kind(boolean dropsLoot, boolean breakEffects) {
            this.dropsLoot = dropsLoot;
            this.breakEffects = breakEffects;
        }

        /** 通常の破壊のドロップ（ルートテーブル）を出すか */
        public boolean dropsLoot() {
            return dropsLoot;
        }

        /** 破壊の音とパーティクル（ワールドイベント 2001）と、ゲームイベント BLOCK_DESTROY を出すか */
        public boolean breakEffects() {
            return breakEffects;
        }
    }

    public MutationCause {
        Objects.requireNonNull(kind, "kind");
        tool = tool == null ? ItemStack.EMPTY : tool;
    }

    /**
     * {@code state} のハーフで、通常の破壊のドロップを出すか。
     * プレイヤーの破壊では、{@link #tool} が適正な道具のハーフだけ（バニラの {@code PlayerEntity.canHarvest} と同じ規則。
     * 素手の石は出ない）。手に持っている物ではなく {@link #tool} で決めるのは、壊れる直前の道具で判定するため。
     */
    public boolean dropsLootFor(BlockState state) {
        if (kind == Kind.LEAF_DECAY) {
            return state.getBlock() instanceof LeafSlabBlock || state.getBlock() instanceof LeafVerticalSlabBlock;
        }
        if (!kind.dropsLoot()) {
            return false;
        }
        return !(entity instanceof PlayerEntity) || !state.isToolRequired() || tool.isSuitableFor(state);
    }

    public static MutationCause survivalBreak(PlayerEntity player, ItemStack tool) {
        return new MutationCause(Kind.SURVIVAL_BREAK, player, tool);
    }

    public static MutationCause creativeBreak(PlayerEntity player) {
        return new MutationCause(Kind.CREATIVE_BREAK, player, ItemStack.EMPTY);
    }

    /** プレイヤーの破壊。クリエイティブならドロップしない理由を選ぶ */
    public static MutationCause playerBreak(PlayerEntity player, ItemStack tool) {
        return player.isCreative() ? creativeBreak(player) : survivalBreak(player, tool);
    }

    public static MutationCause itemUse(PlayerEntity player, ItemStack tool) {
        return new MutationCause(Kind.ITEM_USE, player, tool);
    }

    public static MutationCause pour(@Nullable PlayerEntity player, ItemStack bottle) {
        return new MutationCause(Kind.POUR_WATER, player, bottle);
    }

    public static MutationCause natural() {
        return new MutationCause(Kind.NATURAL, null, ItemStack.EMPTY);
    }

    public static MutationCause leafDecay() {
        return new MutationCause(Kind.LEAF_DECAY, null, ItemStack.EMPTY);
    }

    public static MutationCause combustion() {
        return new MutationCause(Kind.COMBUSTION, null, ItemStack.EMPTY);
    }

    public static MutationCause fallingTransfer() {
        return new MutationCause(Kind.FALLING_TRANSFER, null, ItemStack.EMPTY);
    }
}
