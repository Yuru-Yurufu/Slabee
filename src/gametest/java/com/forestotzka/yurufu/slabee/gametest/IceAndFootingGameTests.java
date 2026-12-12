package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.enchantment.*;
import net.minecraft.entity.*;
import net.minecraft.component.EnchantmentEffectComponentTypes;
import net.minecraft.enchantment.effect.entity.DamageItemEnchantmentEffect;
import net.minecraft.loot.context.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class IceAndFootingGameTests implements FabricGameTest {
    private static final BlockPos FLOOR = new BlockPos(2, 4, 2);

    private static void pair(ServerWorld world, BlockPos p, Direction side, Block material, Block partner) {
        SlabeeTestUtil.pair(world, p, side, half(material, side), half(partner, side.getOpposite()));
    }

    private static void melt(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.hasRandomTicks()) state.randomTick(world, pos, Random.create(9));
    }

    /** 中心がちょうど境目のとき、バニラと同じくZ、次にXが大きい側のComponentを選ぶ。 */
    private static boolean onSide(Direction side, double offset) {
        return offset > 0 || offset == 0 && side.getDirection() == Direction.AxisDirection.POSITIVE;
    }

    private static void stand(Entity entity, BlockPos pos, Direction side, double offset, double height) {
        entity.setPosition(pos.getX() + .5 + side.getOffsetX() * offset, pos.getY() + height,
                pos.getZ() + .5 + side.getOffsetZ() * offset);
        entity.setOnGround(true);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ice", tickLimit = CHUNK_RELOAD_TICKS)
    public void iceThresholdUsesBlockLight(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos p = ctx.getAbsolutePos(FLOOR);
        int threshold = 11 - Blocks.ICE.getDefaultState().getOpacity(world, p);
        BlockPos lamp = p.east();
        pair(world, p, Direction.DOWN, Blocks.ICE, Blocks.OAK_PLANKS);
        world.setBlockState(lamp, Blocks.LIGHT.getDefaultState().with(Properties.LEVEL_15, threshold + 1));
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, p) == threshold, "しきい値の照明待ち");
        }).createAndAddReported(() -> {
            melt(world, p);
            ctx.expectBlock(ModBlocks.DOUBLE_SLAB_BLOCK, FLOOR);
            world.setBlockState(lamp, Blocks.LIGHT.getDefaultState().with(Properties.LEVEL_15, threshold + 2));
        }).createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, p) == threshold + 1, "照明の更新待ち");
        }).createAndAddReported(() -> {
            melt(world, p);
            ctx.assertTrue(world.getBlockState(p) == half(Blocks.OAK_PLANKS, Direction.UP).with(Properties.WATERLOGGED, true)
                    && world.getFluidState(p).isStill() && world.getFluidTickScheduler().isQueued(p, Fluids.WATER), "横から光が届く下側と流体 tick");
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ice", tickLimit = CHUNK_RELOAD_TICKS)
    public void meltResultsEverySlot(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos p = ctx.getAbsolutePos(FLOOR);
        world.setBlockState(p.west(), Blocks.GLOWSTONE.getDefaultState());
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, p) >= 12, "光源待ち");
        }).createAndAddReported(() -> {
            for (Direction side : Direction.values()) {
                var ice = half(Blocks.ICE, side);
                world.setBlockState(p, ice);
                melt(world, p);
                ctx.expectBlock(Blocks.WATER, FLOOR);
                var partner = half(Blocks.OAK_PLANKS, side.getOpposite());
                SlabeeTestUtil.pair(world, p, side, ice, partner);
                try (var probe = new ReplacementProbe(world, p, () -> {})) {
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p) == partner.with(Properties.WATERLOGGED, true)
                            && world.getBlockEntity(p) == null && probe.writes == 1, "相方を1回で水没 " + side);
                }
                pair(world, p, side, Blocks.ICE, Blocks.ICE);
                melt(world, p);
                ctx.expectBlock(Blocks.WATER, FLOOR);
                for (Block stable : List.of(Blocks.PACKED_ICE, Blocks.BLUE_ICE)) {
                    pair(world, p, side, stable, Blocks.STONE);
                    ctx.assertFalse(world.getBlockState(p).hasRandomTicks() || half(stable, side).hasRandomTicks(), "融けない氷 " + stable);
                    pair(world, p, side, stable, Blocks.ICE);
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p) == half(stable, side).with(Properties.WATERLOGGED, true), "普通の氷だけ融ける");
                }
                if (side.getAxis().isVertical()) {
                    var dry = ComponentGeometry.normalizeDoubleState(ForeignSlabs.DRY.getDefaultState(), side.getOpposite());
                    SlabeeTestUtil.pair(world, p, side, ice, dry);
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p) == dry && world.getFluidState(p).isEmpty(), "注水不可の相方");
                }
                ctx.assertTrue(world.getFluidState(p.east()).isEmpty(), "隣に押し出さない");
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ice", tickLimit = CHUNK_RELOAD_TICKS)
    public void ultrawarmMelt(TestContext ctx) {
        ServerWorld world = ctx.getWorld().getServer().getWorld(World.NETHER);
        BlockPos p = new ChunkPos(ctx.getAbsolutePos(FLOOR)).getBlockPos(8, 160, 8);
        world.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true);
        world.setBlockState(p.up(), Blocks.GLOWSTONE.getDefaultState());
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, p) >= 12, "ネザーの照明待ち");
        }).createAndAddReported(() -> {
            try {
                for (Direction side : Direction.values()) {
                    world.setBlockState(p, half(Blocks.ICE, side).with(Properties.WATERLOGGED, true));
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p).isAir(), "水没単体も空気");
                    pair(world, p, side, Blocks.ICE, Blocks.ICE);
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p).isAir(), "両側融解は空気");
                    pair(world, p, side, Blocks.ICE, Blocks.STONE);
                    melt(world, p);
                    ctx.assertTrue(world.getBlockState(p) == half(Blocks.STONE, side.getOpposite()).with(Properties.WATERLOGGED, true),
                            "相方が残るときは次元に依存しない");
                }
            } finally {
                world.removeBlock(p, false);
                world.removeBlock(p.up(), false);
                world.setChunkForced(p.getX() >> 4, p.getZ() >> 4, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ice", tickLimit = CHUNK_RELOAD_TICKS)
    public void meltedPartnerReloadsAndFlows(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(FLOOR.east(1664)));
        var p = chunk.getBlockPos(8, 120, 8);
        var stable = p.east(6);
        // 照明が届くまで FULL で保持する。ブロック tick は進めず、流体予約を残したまま保存する。
        var manager = world.getChunkManager();
        manager.addTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
        world.setBlockState(p.up(), Blocks.GLOWSTONE.getDefaultState());
        pair(world, p, Direction.SOUTH, Blocks.ICE, Blocks.GLOWSTONE);
        pair(world, stable, Direction.NORTH, Blocks.ICE, Blocks.STONE);
        // 旧版の外側には氷の tick 用の印がない。
        world.setBlockState(stable, world.getBlockState(stable).with(AbstractDoubleSlabBlock.NEGATIVE_SLAB, DoubleSlabVariant.NORMAL),
                Block.FORCE_STATE);
        var old = world.getBlockEntity(stable);
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, p) >= 12 && !manager.isTickingFutureReady(chunk.toLong()), "保存前の光待ち");
        }).createAndAddReported(() -> {
            melt(world, p);
            ctx.assertTrue(world.getFluidState(p).isStill() && world.getFluidTickScheduler().isQueued(p, Fluids.WATER), "流体予約の保存前");
            manager.removeTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
            var probe = new ReplacementProbe(world, p, () -> {});
            ctx.createTimedTaskRunner().createAndAdd(() -> {
                ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(p), "実際のアンロード待ち");
            }).createAndAddReported(() -> {
                probe.close();
                ctx.assertTrue(world.getBlockState(p) == half(Blocks.GLOWSTONE, Direction.NORTH).with(Properties.WATERLOGGED, true)
                        && world.getFluidTickScheduler().isQueued(p, Fluids.WATER), "水没と流体予約を復元");
                ctx.assertTrue(world.getBlockEntity(stable) != old, "保存済みのダブルを再生成");
                world.setChunkForced(chunk.x, chunk.z, true);
            }).createAndAdd(() -> {
                ctx.assertTrue(world.getBlockState(stable).hasRandomTicks()
                        && ComponentLookup.get(world, stable, ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() == Blocks.ICE,
                        "旧版の氷と tick 対象を復元");
                ctx.assertFalse(world.getFluidState(p.down()).isEmpty(), "再読込後の通常の水流待ち");
            }).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, false)).completeIfSuccessful();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void frictionUsesExposedFootprint(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var item = ctx.spawnItem(Items.STICK, FLOOR.up());
        var rabbit = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
        for (var ice : List.of(Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE)) {
            for (Direction side : Direction.values()) {
                world.setBlockState(p, half(ice, side));
                stand(item, p, side, .28, side == Direction.DOWN ? .5 : 1);
                ctx.assertTrue(SupportContact.friction(item, .6F) == ice.getSlipperiness(), "単体の氷 " + side);
                pair(world, p, side, ice, Blocks.STONE);
                for (Entity entity : List.of(item, rabbit)) {
                    for (double offset : new double[]{.28, 0, -.28}) {
                        stand(entity, p, side, offset, 1);
                        boolean touches = side == Direction.UP || (side.getAxis().isHorizontal() && onSide(side, offset));
                        float expected = touches ? ice.getSlipperiness() : Blocks.STONE.getSlipperiness();
                        ctx.assertTrue(SupportContact.friction(entity, -1) == expected, ice + "/" + side + "/" + offset);
                    }
                }
            }
        }
        var boat = ctx.spawnEntity(EntityType.BOAT, FLOOR.up());
        pair(world, p, Direction.EAST, Blocks.BLUE_ICE, Blocks.STONE);
        stand(boat, p, Direction.WEST, .85, 1);
        ctx.assertTrue(boat.getNearbySlipperiness() == Blocks.STONE.getSlipperiness(), "ボートの端で石だけに乗る");
        stand(boat, p, Direction.WEST, .3, 1);
        // バニラは触れたブロックの摩擦を平均する。触れたComponentもそれぞれ1つとして数える。
        ctx.assertTrue(Math.abs(boat.getNearbySlipperiness() - (.6F + .989F) / 2) < 1e-5, "ボートが石と青氷に乗る");
        world.setBlockState(p.west(), Blocks.STONE.getDefaultState());
        ctx.assertTrue(Math.abs(boat.getNearbySlipperiness() - (.6F + .6F + .989F) / 3) < 1e-5, "ボートの隣接セル");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void itemsAndLivingSlideOnBottomSlabs(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        for (boolean buried : List.of(false, true)) {
            if (buried) pair(world, p, Direction.DOWN, Blocks.BLUE_ICE, Blocks.STONE);
            else world.setBlockState(p, half(Blocks.BLUE_ICE, Direction.DOWN));
            float friction = buried ? Blocks.STONE.getSlipperiness() : Blocks.BLUE_ICE.getSlipperiness();
            var item = ctx.spawnItem(Items.STICK, FLOOR.up());
            stand(item, p, Direction.UP, 0, buried ? 1 : .5);
            item.setVelocity(.1, -.01, 0);
            item.tick();
            ctx.assertTrue(Math.abs(item.getVelocity().x - .1 * .98 * friction) < 1e-5, "アイテムの実移動 " + item.getVelocity());
            item.discard();
            var rabbit = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
            stand(rabbit, p, Direction.UP, 0, buried ? 1 : .5);
            rabbit.setVelocity(.1, -.01, 0);
            rabbit.travel(Vec3d.ZERO);
            ctx.assertTrue(Math.abs(rabbit.getVelocity().x - .1 * .91 * friction) < 1e-5, "生物の実移動 " + rabbit.getVelocity());
            rabbit.discard();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void soulSandCollisionAndSpeed(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var item = ctx.spawnItem(Items.STICK, FLOOR.up());
        var rabbit = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
        var boat = ctx.spawnEntity(EntityType.BOAT, FLOOR.up());
        for (Direction side : Direction.values()) {
            world.setBlockState(p, half(Blocks.SOUL_SAND, side));
            double height = side == Direction.DOWN ? .375 : .875;
            var shape = world.getBlockState(p).getCollisionShape(world, p);
            ctx.assertTrue(shape.getMax(Direction.Axis.Y) == height, "砂の上面 " + side);
            for (var entity : List.of(item, rabbit, boat)) {
                stand(entity, p, side, .25, height);
                ctx.assertTrue(SupportContact.velocity(entity, 1) == .4F, "砂の単体に接触 " + side);
            }
            pair(world, p, side, Blocks.SOUL_SAND, Blocks.DIRT_PATH);
            for (var entity : List.of(item, rabbit)) {
                double sandHeight = side == Direction.DOWN ? .9375 : .875;
                stand(entity, p, side, .28, sandHeight);
                ctx.assertTrue(SupportContact.velocity(entity, 1) == (side == Direction.DOWN ? 1 : .4F), "砂と道の接触 " + side);
                if (!side.getAxis().isHorizontal()) continue;
                var collision = world.getBlockState(p).getCollisionShape(world, p);
                double x = .5 + side.getOffsetX() * .25, z = .5 + side.getOffsetZ() * .25;
                ctx.assertTrue(collision.getEndingCoord(Direction.Axis.Y, z, x) == .875
                        && collision.getEndingCoord(Direction.Axis.Y, 1-z, 1-x) == .9375, "左右の実際の衝突面 " + side);
                stand(entity, p, side, 0, .9375);
                ctx.assertTrue(SupportContact.velocity(entity, 1) == 1, "境目で低い砂には触れない");
            }
        }
        world.setBlockState(p, half(Blocks.SOUL_SAND, Direction.DOWN));
        stand(item, p, Direction.UP, 0, .375);
        item.setVelocity(.1, -.01, 0);
        item.move(MovementType.SELF, item.getVelocity());
        ctx.assertTrue(Math.abs(item.getVelocity().x - .04) < 1e-5, "低い砂の実際の減速");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void nearestContactAtEqualHeight(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var item = ctx.spawnItem(Items.STICK, FLOOR.up());
        for (Direction side : Direction.Type.HORIZONTAL) {
            var other = ComponentGeometry.normalizeDoubleState(ForeignSlabs.SLOW_VERTICAL.getDefaultState(), side.getOpposite());
            SlabeeTestUtil.pair(world, p, side, half(Blocks.SOUL_SAND, side), other);
            stand(item, p, side, -.28, .875);
            ctx.assertTrue(SupportContact.velocity(item, 1) == .8F, "相方だけに触れる");
            stand(item, p, side, .1, .875);
            ctx.assertTrue(SupportContact.velocity(item, 1) == .4F, "両方に触れ、中心が砂に近い");
            stand(item, p, side, -.1, .875);
            ctx.assertTrue(SupportContact.velocity(item, 1) == .8F, "両方に触れ、中心が相方に近い");
            stand(item, p, side, 0, .875);
            ctx.assertTrue(SupportContact.velocity(item, 1) == (onSide(side, 0) ? .4F : .8F), "ちょうど境目");
            stand(item, p, side, .28, 1.03);
            item.setOnGround(false);
            ctx.assertTrue(SupportContact.velocity(item, 1) == 1, "ジャンプして砂を離れた");
        }
        world.setBlockState(p, half(Blocks.SOUL_SAND, Direction.UP));
        stand(item, p, Direction.UP, 0, 1.1);
        item.setOnGround(false);
        ctx.assertTrue(SupportContact.velocity(item, .4F) == 1, "真下をバニラが参照しても離れた砂で減速しない");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void hotFloorUsesContactAndVanillaImmunity(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var rabbit = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
        for (Direction side : Direction.values()) {
            world.setBlockState(p, half(Blocks.MAGMA_BLOCK, side));
            stand(rabbit, p, side, .28, side == Direction.DOWN ? .5 : 1);
            checkDamage(ctx, p, rabbit, true);
            pair(world, p, side, Blocks.MAGMA_BLOCK, Blocks.STONE);
            for (double offset : new double[]{.28, 0, -.28}) {
                stand(rabbit, p, side, offset, 1);
                checkDamage(ctx, p, rabbit, side == Direction.UP || (side.getAxis().isHorizontal() && onSide(side, offset)));
            }
        }
        pair(world, p, Direction.NORTH, Blocks.MAGMA_BLOCK, Blocks.MAGMA_BLOCK);
        stand(rabbit, p, Direction.UP, 0, 1);
        checkDamage(ctx, p, rabbit, true);
        rabbit.setSneaking(true);
        checkDamage(ctx, p, rabbit, false);
        rabbit.setSneaking(false);
        ItemStack boots = new ItemStack(Items.DIAMOND_BOOTS);
        boots.addEnchantment(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.FROST_WALKER), 1);
        rabbit.equipStack(EquipmentSlot.FEET, boots);
        checkDamage(ctx, p, rabbit, false);
        var strider = ctx.spawnMob(EntityType.STRIDER, FLOOR.up());
        stand(strider, p, Direction.UP, 0, 1);
        checkDamage(ctx, p, strider, false);
        var item = ctx.spawnItem(Items.STICK, FLOOR.up());
        stand(item, p, Direction.UP, 0, 1);
        var state = world.getBlockState(p);
        for (int i = 0; i < 10; i++) state.getBlock().onSteppedOn(world, p, state, item);
        ctx.assertTrue(item.isAlive(), "アイテムは床ダメージを受けない");
        ctx.complete();
    }

    private static void checkDamage(TestContext ctx, BlockPos p, LivingEntity entity, boolean hurt) {
        entity.timeUntilRegen = 0;
        entity.setHealth(entity.getMaxHealth());
        var state = ctx.getWorld().getBlockState(p);
        state.getBlock().onSteppedOn(ctx.getWorld(), p, state, entity);
        ctx.assertTrue(entity.getMaxHealth() - entity.getHealth() == (hurt ? 1 : 0), "マグマのダメージ " + entity.getPos());
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void soulSpeedLevelsAndSeam(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var wearer = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
        var enchantment = world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SOUL_SPEED);
        var speed = wearer.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        double base = speed.getValue();
        for (int level = 1; level <= 3; level++) {
            var boots = new ItemStack(Items.DIAMOND_BOOTS);
            boots.addEnchantment(enchantment, level);
            wearer.equipStack(EquipmentSlot.FEET, boots);
            double bonus = .0405 + .0105 * (level - 1);
            for (var material : List.of(Blocks.SOUL_SAND, Blocks.SOUL_SOIL)) {
                double inset = material == Blocks.SOUL_SAND ? .125 : 0;
                for (var side : Direction.values()) {
                    world.setBlockState(p, half(material, side));
                    stand(wearer, p, side, .28, (side == Direction.DOWN ? .5 : 1) - inset);
                    EnchantmentHelper.applyLocationBasedEffects(world, wearer);
                    ctx.assertTrue(Math.abs(speed.getValue() - base - bonus) < 1e-6, "単体のソウルスピード");
                    pair(world, p, side, material, Blocks.STONE);
                    for (double offset : new double[]{.28, 0, -.28}) {
                        boolean touching = side == Direction.UP || (side.getAxis().isHorizontal()
                                && (offset > 0 || (offset == 0 && inset == 0 && onSide(side, 0))));
                        stand(wearer, p, side, offset, touching ? 1-inset : 1);
                        EnchantmentHelper.applyLocationBasedEffects(world, wearer);
                        ctx.assertTrue(Math.abs(speed.getValue() - base - (touching ? bonus : 0)) < 1e-6,
                                "実際の速度 level=" + level + "/" + material + "/" + side + "/" + offset);
                    }
                }
            }
        }
        pair(world, p, Direction.EAST, Blocks.SOUL_SOIL, Blocks.STONE);
        stand(wearer, p, Direction.WEST, .28, 1);
        wearer.baseTick();
        stand(wearer, p, Direction.EAST, .28, 1);
        wearer.baseTick();
        ctx.assertTrue(speed.getValue() > base, "同じセルで靴の速度が有効になる");
        stand(wearer, p, Direction.WEST, .28, 1);
        wearer.baseTick();
        ctx.assertTrue(speed.getValue() == base, "同じセルの石側で靴の速度が消える");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void soulParticlesAndBootWear(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var wearer = ctx.spawnMob(EntityType.RABBIT, FLOOR.up());
        var boots = new ItemStack(Items.DIAMOND_BOOTS);
        boots.addEnchantment(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SOUL_SPEED), 2);
        wearer.equipStack(EquipmentSlot.FEET, boots);
        pair(world, p, Direction.EAST, Blocks.SOUL_SOIL, Blocks.STONE);
        for (var side : List.of(Direction.WEST, Direction.EAST)) {
            stand(wearer, p, side, .28, 1);
            wearer.setVelocity(.03, 0, 0);
            wearer.age = 10;
            try (var probe = new ReplacementProbe(world, p.up(), () -> {})) {
                EnchantmentHelper.onTick(world, wearer);
                ctx.assertTrue(probe.soulParticles == (side == Direction.EAST ? 1 : 0), "接触側でのみ魂の粒子 " + probe.soulParticles);
            }
            var enchantment = world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.SOUL_SPEED);
            var wear = enchantment.getEffect(EnchantmentEffectComponentTypes.LOCATION_CHANGED).stream()
                    .filter(entry -> entry.effect() instanceof DamageItemEnchantmentEffect).findFirst().orElseThrow();
            var parameters = new LootContextParameterSet.Builder(world)
                    .add(LootContextParameters.THIS_ENTITY, wearer).add(LootContextParameters.ENCHANTMENT_LEVEL, 2)
                    .add(LootContextParameters.ORIGIN, wearer.getPos()).add(LootContextParameters.ENCHANTMENT_ACTIVE, true)
                    .build(LootContextTypes.ENCHANTED_LOCATION);
            var loot = new LootContext.Builder(parameters).random(Random.create(19)).build(java.util.Optional.empty());
            var roll = Random.create(19);
            int expectedWear = 0;
            for (int i = 0; i < 128; i++) {
                boolean expected = roll.nextFloat() < .04F && side == Direction.EAST;
                ctx.assertTrue(wear.test(loot) == expected, "バニラと同じ4%の耐久抽選");
                if (expected) {
                    wear.effect().apply(world, 2, new EnchantmentEffectContext(boots, EquipmentSlot.FEET, wearer),
                            wearer, wearer.getPos(), true);
                    expectedWear++;
                }
            }
            ctx.assertTrue(boots.getDamage() == expectedWear && (expectedWear > 0) == (side == Direction.EAST), "接触時だけ靴が傷む");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "footing")
    public void sourceChangeSchedulesOnlyItsColumn(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(FLOOR);
        var neighbor = p.east(2);
        for (var floor : List.of(p, neighbor)) {
            pair(world, floor, Direction.DOWN, Blocks.SOUL_SAND, Blocks.STONE);
            for (int i = 1; i <= 3; i++) {
                var water = floor.up(i);
                for (var dir : Direction.Type.HORIZONTAL) world.setBlockState(water.offset(dir), Blocks.GLASS.getDefaultState());
                world.setBlockState(water, Blocks.WATER.getDefaultState());
            }
        }
        var outer = world.getBlockState(p).getBlock();
        var scheduler = world.getBlockTickScheduler();
        ctx.assertFalse(scheduler.isQueued(p, outer) || scheduler.isQueued(neighbor, outer), "埋まった発生源を予約しない");
        ComponentMutations.replaceComponent(world, ComponentLookup.get(world, p, ComponentLocation.POSITIVE).orElseThrow(),
                Blocks.MAGMA_BLOCK, MutationCause.natural());
        ctx.assertTrue(scheduler.isQueued(p, outer) && !scheduler.isQueued(neighbor, outer), "変わった列だけ予約");
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getBlockState(p.up(3)).isOf(Blocks.BUBBLE_COLUMN), "既存の列の更新待ち");
        }).createAndAddReported(() -> {
            ComponentMutations.replaceComponent(world, ComponentLookup.get(world, p, ComponentLocation.POSITIVE).orElseThrow(),
                    Blocks.STONE, MutationCause.natural());
        }).createAndAdd(() -> {
            ctx.assertTrue(world.getBlockState(p.up(3)).isOf(Blocks.WATER), "発生源を外した列の更新待ち");
        }).createAndAddReported(() -> {
            for (int i = 1; i <= 3; i++) ctx.assertTrue(world.getBlockState(neighbor.up(i)).isOf(Blocks.WATER), "隣の列は水のまま");
        }).completeIfSuccessful();
    }
}
