package com.forestotzka.yurufu.slabee.component.persistence;

import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.component.ComponentGeometry;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.PropertyOwnership;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * ダブルハーフの保存・同期に使う検証済みの状態変換。
 * 保存形式（追加型）：
 * <pre>
 * positive_slab: {id: "minecraft:oak_slab"}      ← 旧形式。今の Slabee もこれを読める
 * negative_slab: {id: "minecraft:stone_slab"}
 * axis: "X"                                      ← 縦のダブルハーフだけ。軸はここに1回だけ保存する
 * slabee_components: {version: 1,
 *     positive: {Name: ..., Properties: {...}},  ← ハーフ自身が持つ property だけ
 *     negative: {...}}
 * </pre>
 */
public final class ComponentStateCodec {
    public static final int SCHEMA_VERSION = 1;
    public static final String COMPONENTS_KEY = "slabee_components";
    public static final String VERSION_KEY = "version";
    public static final String POSITIVE_KEY = "positive";
    public static final String NEGATIVE_KEY = "negative";
    public static final String LEGACY_POSITIVE_KEY = "positive_slab";
    public static final String LEGACY_NEGATIVE_KEY = "negative_slab";
    public static final String LEGACY_ID_KEY = "id";
    public static final String AXIS_KEY = "axis";

    private ComponentStateCodec() {}

    public enum Family { HORIZONTAL, VERTICAL }

    public enum Side { POSITIVE, NEGATIVE }

    /** 読み込み時に見つかった問題。テストで確認し、診断ログにも出す */
    public enum Issue {
        MISSING_COMPONENT,
        MALFORMED_ID,
        UNKNOWN_ID,
        UNSUPPORTED_BLOCK,
        UNKNOWN_PROPERTY,
        INVALID_PROPERTY_VALUE,
        MALFORMED_SCHEMA,
        FUTURE_SCHEMA,
        INVALID_AXIS,
        AXIS_CONFLICT
    }

    public record Problem(Issue issue, String detail) {}

    /** どの形式から読んだか */
    public enum Source { V1, LEGACY }

    /** 読み込み後にセルがどうなるか */
    public enum Outcome { DOUBLE, SINGLE_POSITIVE, SINGLE_NEGATIVE, AIR }

    /** どのブロックをハーフとして受け入れるか。登録済みブロックの形を検査する */
    @FunctionalInterface
    public interface Catalog {
        boolean accepts(Family family, Block block);

        Catalog SLABEE = (family, block) -> family == Family.HORIZONTAL
                ? block instanceof SlabBlock && !(block instanceof VerticalSlabBlock)
                : block instanceof VerticalSlabBlock;
    }

    public record Decoded(Family family, Source source,
                          Optional<BlockState> positive, Optional<BlockState> negative,
                          @Nullable VerticalSlabAxis axis, List<Problem> problems) {
        public Outcome outcome() {
            if (positive.isPresent() && negative.isPresent()) return Outcome.DOUBLE;
            if (positive.isPresent()) return Outcome.SINGLE_POSITIVE;
            if (negative.isPresent()) return Outcome.SINGLE_NEGATIVE;
            return Outcome.AIR;
        }

        /** 片側だけ残ったときの単体ブロック、両方失ったときは air。両方残っていれば empty */
        public Optional<BlockState> singleizedState() {
            return switch (outcome()) {
                case DOUBLE -> Optional.empty();
                case SINGLE_POSITIVE -> positive;
                case SINGLE_NEGATIVE -> negative;
                case AIR -> Optional.of(Blocks.AIR.getDefaultState());
            };
        }

        public boolean has(Issue issue) {
            return problems.stream().anyMatch(p -> p.issue() == issue);
        }
    }

    // ---- 書き込み ----

    /**
     * 両側のハーフを保存する。旧形式の id も一緒に書くので、今の Slabee でも読める。
     * {@code axis} は縦のダブルハーフだけで使い、横では null。
     */
    public static void write(NbtCompound nbt, Family family, BlockState positive, BlockState negative, @Nullable VerticalSlabAxis axis) {
        write(nbt, family, positive, negative, axis, false);
    }

    public static void write(NbtCompound nbt, Family family, BlockState positive, BlockState negative,
                             @Nullable VerticalSlabAxis axis, boolean sync) {
        nbt.put(LEGACY_POSITIVE_KEY, legacyComponent(positive));
        nbt.put(LEGACY_NEGATIVE_KEY, legacyComponent(negative));
        if (family == Family.VERTICAL) {
            nbt.putString(AXIS_KEY, (axis == VerticalSlabAxis.Z) ? "Z" : "X");
        }

        NbtCompound components = new NbtCompound();
        components.putInt(VERSION_KEY, SCHEMA_VERSION);
        if (sync) components.putBoolean("sync", true);
        components.put(POSITIVE_KEY, encodeComponent(positive, sync));
        components.put(NEGATIVE_KEY, encodeComponent(negative, sync));
        nbt.put(COMPONENTS_KEY, components);
    }

    /** {@link NbtHelper#fromBlockState} の結果から、ハーフ自身が持たない property を取り除く */
    private static NbtCompound encodeComponent(BlockState state, boolean sync) {
        NbtCompound encoded = NbtHelper.fromBlockState(state);
        if (encoded.contains("Properties", NbtElement.COMPOUND_TYPE)) {
            NbtCompound properties = encoded.getCompound("Properties");
            for (Property<?> property : state.getProperties()) {
                if (!included(state.getBlock(), property, sync)) {
                    properties.remove(property.getName());
                }
            }
            if (properties.isEmpty()) {
                encoded.remove("Properties");
            }
        }
        return encoded;
    }

    private static boolean included(Block block, Property<?> property, boolean sync) {
        PropertyOwnership ownership = PropertyOwnership.of(block, property);
        return ownership == PropertyOwnership.COMPONENT || (sync && ownership == PropertyOwnership.ENVIRONMENT);
    }

    private static NbtCompound legacyComponent(BlockState state) {
        NbtCompound legacy = new NbtCompound();
        legacy.putString(LEGACY_ID_KEY, Registries.BLOCK.getId(state.getBlock()).toString());
        return legacy;
    }

    // ---- 読み込み ----

    /** ヘッダだけの設置データは、両方のハーフが失われた記録ではない。 */
    public static boolean hasSlotData(NbtCompound nbt) {
        return hasVersionedSlots(nbt.getCompound(COMPONENTS_KEY)) || nbt.contains(LEGACY_POSITIVE_KEY) || nbt.contains(LEGACY_NEGATIVE_KEY);
    }

    private static boolean hasVersionedSlots(NbtCompound components) {
        return components.getInt(VERSION_KEY) == SCHEMA_VERSION && (components.contains(POSITIVE_KEY) || components.contains(NEGATIVE_KEY));
    }

    /**
     * 保存データを読む。新形式があればそれを、なければ（または読めない版なら）旧形式を読む。
     *
     * @param blockStateAxis 縦のダブルハーフの外側 BlockState の AXIS（分からなければ null）
     */
    public static Decoded read(NbtCompound nbt, Family family, RegistryEntryLookup<Block> blocks, Catalog catalog,
                               @Nullable VerticalSlabAxis blockStateAxis, Diagnostics diagnostics) {
        return read(nbt, family, blocks, catalog, blockStateAxis, p -> diagnostics.report(p.issue(), p.detail()), false);
    }

    public static Decoded read(NbtCompound nbt, Family family, RegistryEntryLookup<Block> blocks, Catalog catalog,
                               @Nullable VerticalSlabAxis blockStateAxis, Consumer<Problem> diagnostic, boolean receiveSync) {
        List<Problem> problems = new ArrayList<>();

        Source source = Source.LEGACY;
        NbtCompound components = null;
        if (nbt.contains(COMPONENTS_KEY)) {
            if (nbt.contains(COMPONENTS_KEY, NbtElement.COMPOUND_TYPE)
                    && nbt.getCompound(COMPONENTS_KEY).contains(VERSION_KEY, NbtElement.NUMBER_TYPE)) {
                int version = nbt.getCompound(COMPONENTS_KEY).getInt(VERSION_KEY);
                if (hasVersionedSlots(nbt.getCompound(COMPONENTS_KEY))) {
                    source = Source.V1;
                    components = nbt.getCompound(COMPONENTS_KEY);
                } else if (version > SCHEMA_VERSION) {
                    // 新しい Slabee で保存された：読めない部分は捨て、一緒に書かれている旧形式で読む
                    problems.add(new Problem(Issue.FUTURE_SCHEMA, "version=" + version));
                } else {
                    problems.add(new Problem(Issue.MALFORMED_SCHEMA, "version=" + version));
                }
            } else {
                problems.add(new Problem(Issue.MALFORMED_SCHEMA, "invalid slabee_components or version"));
            }
        }

        VerticalSlabAxis axis = (family == Family.VERTICAL) ? readAxis(nbt, nbt.contains(COMPONENTS_KEY), blockStateAxis, problems) : null;

        Optional<BlockState> positive;
        Optional<BlockState> negative;
        if (components != null) {
            boolean sync = receiveSync && components.getBoolean("sync");
            positive = decodeComponent(components, POSITIVE_KEY, family, Side.POSITIVE, axis, blocks, catalog, problems, sync);
            negative = decodeComponent(components, NEGATIVE_KEY, family, Side.NEGATIVE, axis, blocks, catalog, problems, sync);
        } else {
            positive = decodeLegacyComponent(nbt, LEGACY_POSITIVE_KEY, family, Side.POSITIVE, axis, blocks, catalog, problems);
            negative = decodeLegacyComponent(nbt, LEGACY_NEGATIVE_KEY, family, Side.NEGATIVE, axis, blocks, catalog, problems);
        }

        problems.forEach(diagnostic);
        return new Decoded(family, source, positive, negative, axis, List.copyOf(problems));
    }

    /**
     * 縦の軸を決める。新形式では外側 BlockState を正とし、NBT と食い違えば診断する。
     * 旧形式では NBT の axis を移行の入力にし、なければ BlockState、それもなければ X。
     */
    private static VerticalSlabAxis readAxis(NbtCompound nbt, boolean versioned, @Nullable VerticalSlabAxis blockStateAxis, List<Problem> problems) {
        VerticalSlabAxis nbtAxis = null;
        if (nbt.contains(AXIS_KEY, NbtElement.STRING_TYPE)) {
            String raw = nbt.getString(AXIS_KEY);
            if ("X".equals(raw)) {
                nbtAxis = VerticalSlabAxis.X;
            } else if ("Z".equals(raw)) {
                nbtAxis = VerticalSlabAxis.Z;
            } else {
                problems.add(new Problem(Issue.INVALID_AXIS, raw));
            }
        } else if (nbt.contains(AXIS_KEY)) {
            problems.add(new Problem(Issue.INVALID_AXIS, String.valueOf(nbt.get(AXIS_KEY))));
        }

        if (versioned && blockStateAxis != null) {
            if (nbtAxis != null && nbtAxis != blockStateAxis) {
                problems.add(new Problem(Issue.AXIS_CONFLICT, "blockState=" + blockStateAxis.asString() + " nbt=" + nbtAxis.asString()));
            }
            return blockStateAxis;
        }
        if (nbtAxis != null) return nbtAxis;
        if (blockStateAxis != null) return blockStateAxis;
        return VerticalSlabAxis.X;
    }

    private static Optional<BlockState> decodeComponent(NbtCompound components, String key, Family family, Side side,
                                                        @Nullable VerticalSlabAxis axis, RegistryEntryLookup<Block> blocks,
                                                        Catalog catalog, List<Problem> problems, boolean sync) {
        if (!components.contains(key, NbtElement.COMPOUND_TYPE)) {
            problems.add(new Problem(Issue.MISSING_COMPONENT, side.name()));
            return Optional.empty();
        }
        NbtCompound encoded = components.getCompound(key);
        if (!encoded.contains("Name", NbtElement.STRING_TYPE)) {
            problems.add(new Problem(Issue.MISSING_COMPONENT, side.name() + " Name"));
            return Optional.empty();
        }

        Optional<Block> block = resolveBlock(encoded.getString("Name"), family, side, blocks, catalog, problems);
        if (block.isEmpty()) return Optional.empty();

        // 先に property を検査し、通ったものだけを NbtHelper に渡す（失敗が黙って捨てられないように）
        NbtCompound sanitized = new NbtCompound();
        sanitized.putString("Name", encoded.getString("Name"));
        if (encoded.contains("Properties", NbtElement.COMPOUND_TYPE)) {
            NbtCompound validProperties = validProperties(block.get(), encoded.getCompound("Properties"), side, problems, sync);
            if (!validProperties.isEmpty()) {
                sanitized.put("Properties", validProperties);
            }
        } else if (encoded.contains("Properties")) {
            problems.add(new Problem(Issue.INVALID_PROPERTY_VALUE, side.name() + " Properties"));
        }

        BlockState state = NbtHelper.toBlockState(blocks, sanitized);
        return Optional.of(applySlot(state, family, side, axis));
    }

    private static Optional<BlockState> decodeLegacyComponent(NbtCompound nbt, String key, Family family, Side side,
                                                              @Nullable VerticalSlabAxis axis, RegistryEntryLookup<Block> blocks,
                                                              Catalog catalog, List<Problem> problems) {
        if (!nbt.contains(key, NbtElement.COMPOUND_TYPE)
                || !nbt.getCompound(key).contains(LEGACY_ID_KEY, NbtElement.STRING_TYPE)) {
            problems.add(new Problem(Issue.MISSING_COMPONENT, side.name()));
            return Optional.empty();
        }
        return resolveBlock(nbt.getCompound(key).getString(LEGACY_ID_KEY), family, side, blocks, catalog, problems)
                .map(block -> applySlot(block.getDefaultState(), family, side, axis));
    }

    /** id を検査してブロックを引く。壊れた・消えた・対応外の id ならそのハーフを失ったものとする */
    private static Optional<Block> resolveBlock(String rawId, Family family, Side side, RegistryEntryLookup<Block> blocks,
                                                Catalog catalog, List<Problem> problems) {
        Identifier id = Identifier.tryParse(rawId);
        if (id == null) {
            problems.add(new Problem(Issue.MALFORMED_ID, side.name() + " " + rawId));
            return Optional.empty();
        }
        Optional<RegistryEntry.Reference<Block>> entry = blocks.getOptional(RegistryKey.of(RegistryKeys.BLOCK, id));
        if (entry.isEmpty()) {
            problems.add(new Problem(Issue.UNKNOWN_ID, side.name() + " " + id));
            return Optional.empty();
        }
        Block block = entry.get().value();
        if (!catalog.accepts(family, block)) {
            problems.add(new Problem(Issue.UNSUPPORTED_BLOCK, side.name() + " " + id + " (" + family.name() + ")"));
            return Optional.empty();
        }
        return Optional.of(block);
    }

    /** 読める property だけを残す。所有していない property は黙って無視し、読めないものは診断する */
    private static NbtCompound validProperties(Block block, NbtCompound properties, Side side, List<Problem> problems, boolean sync) {
        StateManager<Block, BlockState> stateManager = block.getStateManager();
        NbtCompound valid = new NbtCompound();
        for (String name : properties.getKeys()) {
            Property<?> property = stateManager.getProperty(name);
            if (property == null) {
                problems.add(new Problem(Issue.UNKNOWN_PROPERTY, side.name() + " " + name));
                continue;
            }
            if (!included(block, property, sync)) {
                continue;
            }
            if (!properties.contains(name, NbtElement.STRING_TYPE) || property.parse(properties.getString(name)).isEmpty()) {
                problems.add(new Problem(Issue.INVALID_PROPERTY_VALUE, side.name() + " " + name + "=" + properties.get(name)));
                continue;
            }
            valid.putString(name, properties.getString(name));
        }
        return valid;
    }

    /** スロットから決まる TYPE／FACING を入れる。片側だけ残ったときも、そのまま単体ブロックになる向き */
    public static BlockState applySlot(BlockState state, Family family, Side side, @Nullable VerticalSlabAxis axis) {
        Direction.Axis split = family == Family.HORIZONTAL ? Direction.Axis.Y : axis == VerticalSlabAxis.Z ? Direction.Axis.Z : Direction.Axis.X;
        ComponentLocation slot = side == Side.POSITIVE ? ComponentLocation.POSITIVE : ComponentLocation.NEGATIVE;
        return ComponentGeometry.normalizeDoubleState(state, ComponentGeometry.doubleSide(split, slot));
    }
}
