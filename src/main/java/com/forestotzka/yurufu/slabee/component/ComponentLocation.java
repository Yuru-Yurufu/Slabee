package com.forestotzka.yurufu.slabee.component;

/**
 * セルの中で、そのハーフがどこにあるか。
 * 単体のハーフは {@link #SINGLE}、ダブルハーフの2つは {@link #POSITIVE}／{@link #NEGATIVE}（保存スロットの名前）。
 * POSITIVE／NEGATIVE はプレイヤーの向きや置いた順番から読み替えない（virtual-components.md「Canonical slot mapping」）。
 */
public enum ComponentLocation {
    /** 相方のいない単体のハーフ */
    SINGLE,
    /** ダブルハーフの上（横）、東（縦・X軸）、南（縦・Z軸） */
    POSITIVE,
    /** ダブルハーフの下（横）、西（縦・X軸）、北（縦・Z軸） */
    NEGATIVE;

    public boolean isDoubleSlot() {
        return this != SINGLE;
    }

    /** ダブルハーフで反対側のスロット。単体には相方がないので例外にする */
    public ComponentLocation partner() {
        return switch (this) {
            case POSITIVE -> NEGATIVE;
            case NEGATIVE -> POSITIVE;
            case SINGLE -> throw new IllegalStateException("SINGLE has no partner slot");
        };
    }
}
