package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * ハーフを変更した結果。呼び出し側が world を読み直さなくても、何が起きたかが分かる。
 *
 * @param outcome    結果の種類
 * @param cause      変更の理由
 * @param removed    取り除いたハーフ（取り除く前の参照）。{@link Outcome#NO_CHANGE} では空
 * @param replaced   置き換えたハーフ（変更後の参照、スロット順）
 * @param remaining  残ったハーフ（単体になった後の参照）。{@link Outcome#SINGLEIZED} のときだけある
 * @param finalState 変更後のセルの BlockState。{@link Outcome#NO_CHANGE} では今のセルの状態
 * @param drops      出したドロップ（ゲームルールで実際には出なかったものも含む、ルートテーブルの結果）
 */
public record MutationResult(Outcome outcome, MutationCause cause, List<ComponentRef> removed, List<ComponentRef> replaced,
                             @Nullable ComponentRef remaining, BlockState finalState, List<ItemStack> drops) {
    public enum Outcome {
        /** スロットを保って素材または状態を変更した */
        REPLACED,
        /** ハーフも液体も残らず、セルが空気になった */
        CELL_CLEARED,
        /** 両側が燃え尽き、空いたセルに火を置いた */
        IGNITED,
        /** ハーフは残らず、単体のハーフが持っていた液体（水）がセルに戻った */
        FLUID_RESTORED,
        /** ダブルハーフの片側を取り除き、残った側が単体のハーフになった */
        SINGLEIZED,
        /** 対象が見つからない・変わっていた・書き込みに失敗した。world は変えておらず、効果も出していない */
        NO_CHANGE
    }

    public MutationResult(Outcome outcome, MutationCause cause, List<ComponentRef> removed,
                          @Nullable ComponentRef remaining, BlockState finalState, List<ItemStack> drops) {
        this(outcome, cause, removed, List.of(), remaining, finalState, drops);
    }

    public MutationResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(cause, "cause");
        Objects.requireNonNull(finalState, "finalState");
        removed = List.copyOf(removed);
        replaced = List.copyOf(replaced);
        drops = List.copyOf(drops);
        if ((outcome == Outcome.SINGLEIZED) != (remaining != null)) {
            throw new IllegalArgumentException("remaining must be present only for SINGLEIZED: " + outcome);
        }
        boolean valid = switch (outcome) {
            case REPLACED -> removed.isEmpty() && !replaced.isEmpty();
            case NO_CHANGE -> removed.isEmpty() && replaced.isEmpty();
            default -> !removed.isEmpty() && replaced.isEmpty();
        };
        if (!valid) {
            throw new IllegalArgumentException("inconsistent component lists: " + outcome);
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
