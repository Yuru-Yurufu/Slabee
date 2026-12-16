package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentRef;
import com.forestotzka.yurufu.slabee.component.ComponentShape;
import com.forestotzka.yurufu.slabee.component.ContainerKind;
import com.forestotzka.yurufu.slabee.component.PropertyOwnership;
import com.forestotzka.yurufu.slabee.state.property.ModProperties;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.WorldChunk;

import java.util.Optional;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

/**
 * beta.4 Stage 3：読み取り専用の ComponentRef の対応表と、ヒット位置・エンティティ位置による選択。
 * 読み取りが world と Block Entity を変えないことも確かめる。
 */
public class ComponentRefGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    // ---- 対応表 ----

    /** 横のダブルハーフ：POSITIVE=上（TYPE=TOP）、NEGATIVE=下（TYPE=BOTTOM）、軸Y */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleSlabMapping(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        ComponentContainer container = resolve(context, POS);
        expect(context, container.kind() == ContainerKind.DOUBLE_SLAB, "種類", container);
        expect(context, container.axis() == Direction.Axis.Y, "軸", container);

        ComponentRef positive = container.get(ComponentLocation.POSITIVE).orElseThrow();
        ComponentRef negative = container.get(ComponentLocation.NEGATIVE).orElseThrow();
        expectComponent(context, positive, ComponentLocation.POSITIVE, Direction.UP,
                Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        expectComponent(context, negative, ComponentLocation.NEGATIVE, Direction.DOWN,
                Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        expect(context, positive.sourceBlock() == Blocks.OAK_PLANKS, "上の元ブロック", positive.sourceBlock());
        expect(context, negative.sourceBlock() == Blocks.STONE, "下の元ブロック", negative.sourceBlock());
        expect(context, container.partnerOf(positive).orElseThrow().equals(negative), "上の相方", container);
        expect(context, container.partnerOf(negative).orElseThrow().equals(positive), "下の相方", container);
        expect(context, container.get(ComponentLocation.SINGLE).isEmpty(), "ダブルにSINGLEはない", container);
        expect(context, positive.localBox().equals(new Box(0, 0.5, 0, 1, 1, 1)), "上の範囲", positive.localBox());
        expect(context, negative.localBox().equals(new Box(0, 0, 0, 1, 0.5, 1)), "下の範囲", negative.localBox());
        expect(context, !positive.reachesCellFace(Direction.DOWN) && positive.reachesCellFace(Direction.UP)
                && positive.reachesCellFace(Direction.NORTH), "上が届く面", positive);
        context.complete();
    }

    /** 縦のダブルハーフ（X軸）：POSITIVE=東、NEGATIVE=西 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleVerticalSlabMappingX(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.WEST, new Vec3d(0.5, 0.5, 0.5));

        ComponentContainer container = resolve(context, POS);
        expect(context, container.kind() == ContainerKind.DOUBLE_VERTICAL_SLAB, "種類", container);
        expect(context, container.axis() == Direction.Axis.X, "軸", container);
        expectComponent(context, container.get(ComponentLocation.POSITIVE).orElseThrow(), ComponentLocation.POSITIVE, Direction.EAST,
                ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST));
        expectComponent(context, container.get(ComponentLocation.NEGATIVE).orElseThrow(), ComponentLocation.NEGATIVE, Direction.WEST,
                ModBlocks.OAK_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.WEST));
        context.complete();
    }

    /** 縦のダブルハーフ（Z軸）：POSITIVE=南、NEGATIVE=北 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleVerticalSlabMappingZ(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.SOUTH, new Vec3d(0.5, 0.5, 0.5));

        ComponentContainer container = resolve(context, POS);
        expect(context, container.axis() == Direction.Axis.Z, "軸", container);
        expectComponent(context, container.get(ComponentLocation.POSITIVE).orElseThrow(), ComponentLocation.POSITIVE, Direction.SOUTH,
                ModBlocks.OAK_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.SOUTH));
        expectComponent(context, container.get(ComponentLocation.NEGATIVE).orElseThrow(), ComponentLocation.NEGATIVE, Direction.NORTH,
                ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH));
        context.complete();
    }

    /** 同じ石を重ねたバニラのダブルも、片側操作では2つのハーフとして読める */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sameMaterialDoubleHasTwoComponents(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, Blocks.STONE_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        var state = context.getBlockState(POS);
        expectState(context, POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
        var container = ComponentLookup.resolveHalves(context.getWorld(), context.getAbsolutePos(POS), state).orElseThrow();
        expect(context, container.isDouble() && container.components().size() == 2, "2つのハーフ", container);
        expect(context, container.components().get(0).block() == Blocks.STONE_SLAB
                && container.components().get(1).block() == Blocks.STONE_SLAB, "両方とも石", container);
        context.complete();
    }

    /** 単体の横のハーフ：SINGLE、TYPE から側を決める。水入りはセルの状態のまま（WATERLOGGED=true）を返す */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleSlabMapping(TestContext context) {
        BlockState bottom = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState top = Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP).with(Properties.WATERLOGGED, true);
        context.setBlockState(POS, bottom);
        context.setBlockState(POS.east(), top);

        ComponentContainer bottomContainer = resolve(context, POS);
        expect(context, bottomContainer.kind() == ContainerKind.SLAB && !bottomContainer.isDouble(), "種類", bottomContainer);
        expectComponent(context, bottomContainer.single(), ComponentLocation.SINGLE, Direction.DOWN, bottom);
        expect(context, bottomContainer.partnerOf(bottomContainer.single()).isEmpty(), "単体に相方はない", bottomContainer);
        expect(context, bottomContainer.get(ComponentLocation.POSITIVE).isEmpty()
                && bottomContainer.get(ComponentLocation.NEGATIVE).isEmpty(), "単体にPOSITIVE/NEGATIVEはない", bottomContainer);

        ComponentRef topRef = resolve(context, POS.east()).single();
        expectComponent(context, topRef, ComponentLocation.SINGLE, Direction.UP, top);
        expect(context, topRef.state().get(Properties.WATERLOGGED), "水入りのまま", topRef);
        context.complete();
    }

    /** 単体の縦のハーフ：4方向すべて、FACING の側を占め、軸は FACING の軸 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleVerticalSlabMapping(TestContext context) {
        Direction[] facings = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int i = 0; i < facings.length; i++) {
            BlockPos pos = POS.east(i);
            BlockState state = ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, facings[i]);
            context.setBlockState(pos, state);

            ComponentContainer container = resolve(context, pos);
            expect(context, container.kind() == ContainerKind.VERTICAL_SLAB, "種類 " + facings[i], container);
            expect(context, container.axis() == facings[i].getAxis(), "軸 " + facings[i], container);
            expectComponent(context, container.single(), ComponentLocation.SINGLE, facings[i], state);
        }
        context.complete();
    }

    /** ハーフとして扱わないもの：空気、普通のブロック、バニラの TYPE=DOUBLE、縦の IS_DOUBLE=true */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void nonComponentCellsResolveEmpty(TestContext context) {
        context.setBlockState(POS.east(1), Blocks.STONE.getDefaultState());
        context.setBlockState(POS.east(2), Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
        context.setBlockState(POS.east(3), ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.IS_DOUBLE, true));

        for (int i = 0; i <= 3; i++) {
            Optional<ComponentContainer> container = ComponentLookup.resolve(context.getWorld(), context.getAbsolutePos(POS.east(i)));
            expect(context, container.isEmpty(), "ハーフとして読まない east(" + i + ")", container);
        }
        context.complete();
    }

    /** 縦のダブルハーフの軸は外側の BlockState の AXIS が正。Block Entity の軸と食い違っても AXIS に合わせる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void outerAxisIsAuthoritative(TestContext context) {
        placeVerticalDouble(context, POS, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.X);
        BlockPos abs = context.getAbsolutePos(POS);
        BlockState zState = context.getBlockState(POS).with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.Z);
        // Block Entity を作り直さずに外側だけ Z にする
        context.getWorld().setBlockState(abs, zState, 2 | 16);
        expect(context, !((DoubleVerticalSlabBlockEntity) context.getBlockEntity(POS)).isX(), "Block Entity も外側の Z に従う", null);

        ComponentContainer container = resolve(context, POS);
        expect(context, container.axis() == Direction.Axis.Z, "外側のAXISに合わせる", container);
        ComponentRef positive = container.get(ComponentLocation.POSITIVE).orElseThrow();
        expect(context, positive.side() == Direction.SOUTH
                && positive.state().get(VerticalSlabBlock.FACING) == Direction.SOUTH, "POSITIVEは南", positive);
        context.complete();
    }

    /** 対応表のすべてのハーフで、ダブルハーフの両スロットと単体が正しく読め、元ブロックが対応表と一致する */
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void everyMappedSlabResolves(TestContext context) {
        int checked = 0;
        for (Block block : Registries.BLOCK) {
            if (ModBlockMap.isMappedSlab(block)) {
                checkHorizontal(context, block);
                checked++;
            } else if (ModBlockMap.isMappedVerticalSlab(block)) {
                checkVertical(context, block);
                checked++;
            }
        }
        expect(context, checked > 100, "対応表を読めている（件数）", checked);
        context.complete();
    }

    private static void checkHorizontal(TestContext context, Block block) {
        Block source = ModBlockMap.toOriginal(block);
        placeDouble(context, POS, block, Blocks.STONE_SLAB);
        ComponentRef positive = resolve(context, POS).get(ComponentLocation.POSITIVE).orElseThrow();
        expect(context, positive.block() == block && positive.state().get(SlabBlock.TYPE) == SlabType.TOP
                && positive.sourceBlock() == source, "POSITIVE " + id(block), positive);

        placeDouble(context, POS, Blocks.STONE_SLAB, block);
        ComponentRef negative = resolve(context, POS).get(ComponentLocation.NEGATIVE).orElseThrow();
        // 横Doubleの下側に埋まった土の道・耕地は土になる
        Block expectedNegative = (block == ModBlocks.DIRT_PATH_SLAB || block == ModBlocks.FARMLAND_SLAB) ? ModBlocks.DIRT_SLAB : block;
        source = ModBlockMap.toOriginal(expectedNegative);
        expect(context, negative.block() == expectedNegative && negative.state().get(SlabBlock.TYPE) == SlabType.BOTTOM
                && negative.sourceBlock() == source, "NEGATIVE " + id(block), negative);

        source = ModBlockMap.toOriginal(block);
        context.setBlockState(POS, block.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        ComponentRef single = resolve(context, POS).single();
        expect(context, single.side() == Direction.UP && single.sourceBlock() == source, "SINGLE " + id(block), single);
    }

    private static void checkVertical(TestContext context, Block block) {
        Block source = ModBlockMap.toOriginal(block);
        for (VerticalSlabAxis axis : VerticalSlabAxis.values()) {
            placeVerticalDouble(context, POS, block, ModBlocks.STONE_VERTICAL_SLAB, axis);
            ComponentRef positive = resolve(context, POS).get(ComponentLocation.POSITIVE).orElseThrow();
            Direction positiveSide = axis == VerticalSlabAxis.X ? Direction.EAST : Direction.SOUTH;
            expect(context, positive.block() == block && positive.side() == positiveSide
                    && positive.state().get(VerticalSlabBlock.FACING) == positiveSide
                    && positive.sourceBlock() == source, "POSITIVE " + axis + " " + id(block), positive);

            placeVerticalDouble(context, POS, ModBlocks.STONE_VERTICAL_SLAB, block, axis);
            ComponentRef negative = resolve(context, POS).get(ComponentLocation.NEGATIVE).orElseThrow();
            Direction negativeSide = positiveSide.getOpposite();
            expect(context, negative.block() == block && negative.side() == negativeSide
                    && negative.state().get(VerticalSlabBlock.FACING) == negativeSide
                    && negative.sourceBlock() == source, "NEGATIVE " + axis + " " + id(block), negative);
        }
    }

    // ---- 状態の所有区分 ----

    /** TYPE／FACING はスロット、WATERLOGGED／IS_DOUBLE はセル、SNOWY／DISTANCE は周り、それ以外はハーフ自身 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void propertyOwnership(TestContext context) {
        expect(context, PropertyOwnership.of(Blocks.OAK_SLAB, Properties.SLAB_TYPE) == PropertyOwnership.SLOT_DERIVED, "TYPE", null);
        expect(context, PropertyOwnership.of(ModBlocks.OAK_VERTICAL_SLAB, VerticalSlabBlock.FACING) == PropertyOwnership.SLOT_DERIVED, "FACING", null);
        expect(context, PropertyOwnership.of(Blocks.OAK_SLAB, Properties.WATERLOGGED) == PropertyOwnership.CONTAINER, "WATERLOGGED", null);
        expect(context, PropertyOwnership.of(ModBlocks.OAK_VERTICAL_SLAB, ModProperties.IS_DOUBLE) == PropertyOwnership.CONTAINER, "IS_DOUBLE", null);
        expect(context, PropertyOwnership.of(ModBlocks.GRASS_SLAB, Properties.SNOWY) == PropertyOwnership.ENVIRONMENT, "SNOWY", null);
        expect(context, PropertyOwnership.of(Blocks.OAK_SLAB, Properties.DISTANCE_1_7) == PropertyOwnership.ENVIRONMENT, "DISTANCE", null);
        expect(context, PropertyOwnership.of(Blocks.OAK_SLAB, Properties.PERSISTENT) == PropertyOwnership.COMPONENT, "PERSISTENT", null);
        // 横のハーフにとって HORIZONTAL_FACING はスロットから決まる値ではない
        expect(context, PropertyOwnership.of(Blocks.OAK_SLAB, Properties.HORIZONTAL_FACING) == PropertyOwnership.COMPONENT, "横のFACING", null);

        context.setBlockState(POS, Blocks.OAK_SLAB.getDefaultState());
        ComponentRef ref = resolve(context, POS).single();
        expect(context, ref.ownershipOf(Properties.SLAB_TYPE) == PropertyOwnership.SLOT_DERIVED, "ref経由のTYPE", ref);
        context.complete();
    }

    // ---- 選択 ----

    /** 横のダブルハーフ：上面・下面はそのハーフ、側面は高さで決まり、境目 y=0.5 ちょうどは NEGATIVE */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void selectByHitHorizontal(TestContext context) {
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        ComponentContainer c = resolve(context, POS);
        Vec3d o = Vec3d.of(context.getAbsolutePos(POS));

        expectHit(context, c, o.add(0.5, 1.0, 0.5), Direction.UP, ComponentLocation.POSITIVE);
        expectHit(context, c, o.add(0.5, 0.0, 0.5), Direction.DOWN, ComponentLocation.NEGATIVE);
        for (Direction side : Direction.Type.HORIZONTAL) {
            Vec3d face = o.add(0.5, 0, 0.5).add(side.getOffsetX() * 0.5, 0, side.getOffsetZ() * 0.5);
            expectHit(context, c, face.add(0, 0.75, 0), side, ComponentLocation.POSITIVE);
            expectHit(context, c, face.add(0, 0.25, 0), side, ComponentLocation.NEGATIVE);
            expectHit(context, c, face.add(0, 0.5, 0), side, ComponentLocation.NEGATIVE);
            expectHit(context, c, face.add(0, 0.5001, 0), side, ComponentLocation.POSITIVE);
        }
        // 角（上面の端）でも、面の内側へずらして判定するので POSITIVE
        expectHit(context, c, o.add(1.0, 1.0, 1.0), Direction.UP, ComponentLocation.POSITIVE);
        expectHit(context, c, o.add(0.0, 0.0, 0.0), Direction.DOWN, ComponentLocation.NEGATIVE);
        context.complete();
    }

    /** 縦のダブルハーフ（X・Z両軸）：外側の面はそのハーフ、他の面は位置で決まり、境目ちょうどは NEGATIVE */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void selectByHitVertical(TestContext context) {
        for (VerticalSlabAxis axis : VerticalSlabAxis.values()) {
            placeVerticalDouble(context, POS, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, axis);
            ComponentContainer c = resolve(context, POS);
            Vec3d o = Vec3d.of(context.getAbsolutePos(POS));
            boolean x = axis == VerticalSlabAxis.X;
            Direction positiveSide = x ? Direction.EAST : Direction.SOUTH;

            expectHit(context, c, x ? o.add(1.0, 0.5, 0.5) : o.add(0.5, 0.5, 1.0), positiveSide, ComponentLocation.POSITIVE);
            expectHit(context, c, x ? o.add(0.0, 0.5, 0.5) : o.add(0.5, 0.5, 0.0), positiveSide.getOpposite(), ComponentLocation.NEGATIVE);
            for (Direction side : new Direction[]{Direction.UP, Direction.DOWN, positiveSide.rotateYClockwise(), positiveSide.rotateYCounterclockwise()}) {
                expectHit(context, c, pointOnFace(o, side, x, 0.75), side, ComponentLocation.POSITIVE);
                expectHit(context, c, pointOnFace(o, side, x, 0.25), side, ComponentLocation.NEGATIVE);
                expectHit(context, c, pointOnFace(o, side, x, 0.5), side, ComponentLocation.NEGATIVE);
            }
        }
        context.complete();
    }

    /** {@code side} の面の上で、軸方向の座標を {@code t} にした点 */
    private static Vec3d pointOnFace(Vec3d o, Direction side, boolean axisX, double t) {
        double fx = 0.5 + side.getOffsetX() * 0.5;
        double fy = 0.5 + side.getOffsetY() * 0.5;
        double fz = 0.5 + side.getOffsetZ() * 0.5;
        if (axisX) {
            fx = t;
        } else {
            fz = t;
        }
        return o.add(fx, fy, fz);
    }

    /** 単体は、どこをクリックしても・どの点でも SINGLE。BlockHitResult から引く入口も同じ結果 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void selectOnSingleAlwaysSingle(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        BlockPos abs = context.getAbsolutePos(POS);
        Vec3d o = Vec3d.of(abs);
        ComponentContainer c = resolve(context, POS);

        expectHit(context, c, o.add(0.5, 0.5, 0.5), Direction.UP, ComponentLocation.SINGLE);
        expect(context, c.selectByPoint(o.add(0.5, 0.9, 0.5)).location() == ComponentLocation.SINGLE, "点", c);
        Optional<ComponentRef> viaHit = ComponentLookup.atHit(context.getWorld(),
                new BlockHitResult(o.add(0.5, 0.5, 0.5), Direction.UP, abs, false));
        expect(context, viaHit.isPresent() && viaHit.get().location() == ComponentLocation.SINGLE, "atHit", viaHit);
        context.complete();
    }

    /** 点・エンティティの位置：横は高さ（上に立つ足元は POSITIVE）、縦は既存の判定 isPositiveSide と同じ */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void selectByPointAndEntity(TestContext context) {
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        BlockPos abs = context.getAbsolutePos(POS);
        Vec3d o = Vec3d.of(abs);
        ComponentContainer h = resolve(context, POS);
        expect(context, h.selectByPoint(o.add(0.5, 1.0, 0.5)).location() == ComponentLocation.POSITIVE, "上に立つ足元", h);
        expect(context, h.selectByPoint(o.add(0.5, 0.2, 0.5)).location() == ComponentLocation.NEGATIVE, "下の中", h);
        expect(context, h.selectByPoint(o.add(0.5, -0.5, 0.5)).location() == ComponentLocation.NEGATIVE, "セルの下", h);
        expect(context, h.selectByPoint(o.add(0.5, 0.5, 0.5)).location() == ComponentLocation.NEGATIVE, "境目ちょうど", h);

        BlockPos vPos = POS.east(2);
        BlockPos vAbs = context.getAbsolutePos(vPos);
        for (VerticalSlabAxis axis : VerticalSlabAxis.values()) {
            placeVerticalDouble(context, vPos, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, axis);
            ComponentContainer v = resolve(context, vPos);
            for (double t : new double[]{0.1, 0.4999, 0.5, 0.5001, 0.9}) {
                Vec3d local = axis == VerticalSlabAxis.X ? new Vec3d(t, 1.0, 0.5) : new Vec3d(0.5, 1.0, t);
                ArmorStandEntity stand = context.spawnEntity(EntityType.ARMOR_STAND, Vec3d.of(vPos).add(local));
                stand.setNoGravity(true);
                boolean expectedPositive = SlabeeUtils.isPositiveSide(stand, axis, vAbs);
                ComponentLocation selected = v.selectByEntity(stand).location();
                expect(context, selected == (expectedPositive ? ComponentLocation.POSITIVE : ComponentLocation.NEGATIVE),
                        "エンティティ " + axis + " t=" + t, selected);
                stand.discard();
            }
        }
        context.complete();
    }

    // ---- 読み取り専用 ----

    /** 読み取りと選択は、BlockState・Block Entity の NBT・チャンクの保存フラグを変えない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void lookupDoesNotMutate(TestContext context) {
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        placeVerticalDouble(context, POS.east(2), ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.Z);

        context.runAtTick(context.getTick() + 2, () -> {
            for (BlockPos rel : new BlockPos[]{POS, POS.east(2)}) {
                BlockPos abs = context.getAbsolutePos(rel);
                WorldChunk chunk = context.getWorld().getWorldChunk(abs);
                BlockState before = context.getBlockState(rel);
                AbstractDoubleSlabBlockEntity entity = expectDouble(context, rel, before.getBlock());
                NbtCompound nbtBefore = entity.createNbt(context.getWorld().getRegistryManager());
                chunk.setNeedsSaving(false);

                ComponentContainer container = resolve(context, rel);
                Vec3d o = Vec3d.of(abs);
                container.selectByHit(o.add(0.5, 1.0, 0.5), Direction.UP);
                container.selectByPoint(o.add(0.2, 0.2, 0.2));
                for (ComponentLocation location : ComponentLocation.values()) {
                    ComponentLookup.get(context.getWorld(), abs, location);
                }
                ComponentLookup.atHit(context.getWorld(), new BlockHitResult(o.add(0.5, 1.0, 0.5), Direction.UP, abs, false));

                expect(context, context.getBlockState(rel) == before, "BlockStateが変わった", context.getBlockState(rel));
                expect(context, context.getBlockEntity(rel) == entity, "Block Entityが入れ替わった", context.getBlockEntity(rel));
                NbtCompound nbtAfter = entity.createNbt(context.getWorld().getRegistryManager());
                expect(context, nbtAfter.equals(nbtBefore), "NBTが変わった", nbtAfter);
                expect(context, !chunk.needsSaving(), "チャンクが保存対象になった（dirty化）", rel);
            }
            context.complete();
        });
    }

    // ---- 補助 ----

    /** 縦のダブルハーフを直接置く（重ね置きと同じく、外側の AXIS と Block Entity の軸を揃える） */
    static void placeVerticalDouble(TestContext context, BlockPos relPos, Block positive, Block negative, VerticalSlabAxis axis) {
        BlockPos abs = context.getAbsolutePos(relPos);
        context.getWorld().setBlockState(abs, Blocks.AIR.getDefaultState(), 3);
        BlockState state = SlabeeUtils.getAbstractState(positive, negative,
                ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS, axis));
        context.getWorld().setBlockState(abs, state, 3);
        if (context.getWorld().getBlockEntity(abs) instanceof DoubleVerticalSlabBlockEntity entity) {
            entity.setPositiveSlabId(Registries.BLOCK.getId(positive));
            entity.setNegativeSlabId(Registries.BLOCK.getId(negative));
        } else {
            throw new GameTestException("縦のダブルハーフのBlock Entityがない: " + relPos);
        }
    }

    private static ComponentContainer resolve(TestContext context, BlockPos relPos) {
        return ComponentLookup.resolve(context.getWorld(), context.getAbsolutePos(relPos))
                .orElseThrow(() -> new GameTestException("ハーフとして読めない: " + context.getBlockState(relPos)));
    }

    private static void expectHit(TestContext context, ComponentContainer container, Vec3d hit, Direction side, ComponentLocation expected) {
        ComponentLocation actual = container.selectByHit(hit, side).location();
        expect(context, actual == expected, "クリック " + side + " " + hit + " 期待=" + expected, actual);
    }

    private static void expectComponent(TestContext context, ComponentRef ref, ComponentLocation location, Direction side, BlockState state) {
        expect(context, ref.location() == location, "location", ref);
        expect(context, ref.side() == side, "side", ref);
        expect(context, ref.axis() == side.getAxis(), "axis", ref);
        expect(context, ref.shape() == (side.getAxis() == Direction.Axis.Y ? ComponentShape.HORIZONTAL : ComponentShape.VERTICAL), "shape", ref);
        expect(context, ref.state().equals(state), "state 期待=" + state, ref.state());
    }

    private static void expect(TestContext context, boolean condition, String what, Object actual) {
        context.assertTrue(condition, what + "：実際=" + actual);
    }
}
