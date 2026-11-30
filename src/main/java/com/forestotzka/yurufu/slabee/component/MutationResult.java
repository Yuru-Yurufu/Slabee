package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * ハーフを取り除いた結果。呼び出し側が world を読み直さなくても、何が起きたかが分かる。
 *
 * @param outcome    結果の種類
 * @param cause      取り除いた理由
 * @param removed    取り除いたハーフ（取り除く前の参照）。{@link Outcome#NO_CHANGE} では空
 * @param remaining  残ったハーフ（単体になった後の参照）。{@link Outcome#SINGLEIZED} のときだけある
 * @param finalState 取り除いた後のセルの BlockState。{@link Outcome#NO_CHANGE} では今のセルの状態
 * @param drops      出したドロップ（ゲームルールで実際には出なかったものも含む、ルートテーブルの結果）
 */
public record MutationResult(Outcome outcome, MutationCause cause, List<ComponentRef> removed,
                             @Nullable ComponentRef remaining, BlockState finalState, List<ItemStack> drops) {
    public enum Outcome {
        /** ハーフも液体も残らず、セルが空気になった */
        CELL_CLEARED,
        /** ハーフは残らず、単体のハーフが持っていた液体（水）がセルに戻った */
        FLUID_RESTORED,
        /** ダブルハーフの片側を取り除き、残った側が単体のハーフになった */
        SINGLEIZED,
        /** 対象が見つからない・変わっていた・書き込みに失敗した。world は変えておらず、効果も出していない */
        NO_CHANGE
    }

    public MutationResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(cause, "cause");
        Objects.requireNonNull(finalState, "finalState");
        removed = List.copyOf(removed);
        drops = List.copyOf(drops);
        if ((outcome == Outcome.SINGLEIZED) != (remaining != null)) {
            throw new IllegalArgumentException("remaining must be present only for SINGLEIZED: " + outcome);
        }
        if ((outcome == Outcome.NO_CHANGE) != removed.isEmpty()) {
            throw new IllegalArgumentException("removed must be empty only for NO_CHANGE: " + outcome);
        }
    }

    static MutationResult noChange(MutationCause cause, BlockState current) {
        return new MutationResult(Outcome.NO_CHANGE, cause, List.of(), null, current, List.of());
    }

    public boolean changed() {
        return outcome != Outcome.NO_CHANGE;
    }

    public FluidState finalFluid() {
        return finalState.getFluidState();
    }
}
