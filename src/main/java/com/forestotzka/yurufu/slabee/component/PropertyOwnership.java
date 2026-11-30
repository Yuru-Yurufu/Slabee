package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.state.property.ModProperties;
import net.minecraft.block.Block;
import net.minecraft.block.SlabBlock;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;

/**
 * ハーフの BlockState の各 property が「誰のものか」の区分（virtual-components.md「State ownership」）。
 * 置換・保存・単体化で、どの値を引き継ぎ、どの値を作り直すかを決める基準にする。
 */
public enum PropertyOwnership {
    /** スロットから決まる（横の TYPE、縦の FACING）。保存せず、スロットから作り直す */
    SLOT_DERIVED,
    /** セル（容器）全体のもの（WATERLOGGED、IS_DOUBLE）。片側の値として扱わない */
    CONTAINER,
    /** 周りから決まる（SNOWY、葉の DISTANCE）。置いた後や周りが変わったときに計算し直す */
    ENVIRONMENT,
    /** そのハーフ自身の状態。片側ごとに保存する */
    COMPONENT;

    /**
     * {@code componentBlock}（単体のハーフのブロック）の {@code property} の区分。
     * B2 spike の保存フィルター（gametest の ComponentStateCodec）と同じ分け方。
     */
    public static PropertyOwnership of(Block componentBlock, Property<?> property) {
        if (property == Properties.SLAB_TYPE && componentBlock instanceof SlabBlock) {
            return SLOT_DERIVED;
        }
        if (property == VerticalSlabBlock.FACING && componentBlock instanceof VerticalSlabBlock) {
            return SLOT_DERIVED;
        }
        if (property == Properties.WATERLOGGED || property == ModProperties.IS_DOUBLE) {
            return CONTAINER;
        }
        if (property == Properties.SNOWY || property == Properties.DISTANCE_1_7) {
            return ENVIRONMENT;
        }
        return COMPONENT;
    }
}
