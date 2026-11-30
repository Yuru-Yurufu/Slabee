package com.forestotzka.yurufu.slabee.component;

/** ハーフが入っているセルの種類 */
public enum ContainerKind {
    /** 単体の横のハーフ（バニラの SlabBlock。TYPE=DOUBLE は含まない） */
    SLAB(ComponentShape.HORIZONTAL, false),
    /** 単体の縦のハーフ（IS_DOUBLE=true は含まない） */
    VERTICAL_SLAB(ComponentShape.VERTICAL, false),
    /** 横のダブルハーフ（DoubleSlabBlock） */
    DOUBLE_SLAB(ComponentShape.HORIZONTAL, true),
    /** 縦のダブルハーフ（DoubleVerticalSlabBlock） */
    DOUBLE_VERTICAL_SLAB(ComponentShape.VERTICAL, true);

    private final ComponentShape shape;
    private final boolean isDouble;

    ContainerKind(ComponentShape shape, boolean isDouble) {
        this.shape = shape;
        this.isDouble = isDouble;
    }

    public ComponentShape shape() {
        return shape;
    }

    public boolean isDouble() {
        return isDouble;
    }
}
