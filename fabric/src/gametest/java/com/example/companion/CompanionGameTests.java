package com.example.companion;

import com.example.companion.entity.CompanionConversation;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionGroupOrders;
import com.example.companion.entity.CompanionLanguage;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionNames;
import com.example.companion.entity.CompanionPersonality;
import com.example.companion.entity.CompanionRequest;
import com.example.companion.entity.CompanionState;
import com.example.companion.entity.CompanionTask;
import com.example.companion.entity.ToolKind;
import com.example.companion.entity.goal.CompanionWanderGoal;
import com.example.companion.feature.CompanionFeature;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

public final class CompanionGameTests implements FabricGameTest {

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void defaultsToFollowModeAndFullHunger(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        context.assertEquals(companion.getMode(), CompanionMode.FOLLOW, "Default order must be follow");
        context.assertEquals(companion.getHunger(), CompanionEntity.MAX_HUNGER,
                "Fresh companion must not be hungry");
        context.assertEquals(companion.getCompanionInventory().size(), CompanionEntity.INVENTORY_SIZE,
                "Companion inventory must have 27 slots");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void ordersInventoryAndOwnerSurviveNbtRoundTrip(TestContext context) {
        ServerWorld world = context.getWorld();
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        CompanionEntity original = ModEntities.COMPANION.create(world);
        original.setMode(CompanionMode.MINE_DIAMOND);
        original.setHunger(7);
        original.addToInventory(new ItemStack(Items.DIAMOND, 5));
        original.addToInventory(new ItemStack(Items.OAK_LOG, 3));
        original.setOwner(owner);

        NbtCompound nbt = new NbtCompound();
        original.writeNbt(nbt);

        CompanionEntity loaded = ModEntities.COMPANION.create(world);
        loaded.readNbt(nbt);

        context.assertEquals(loaded.getMode(), CompanionMode.MINE_DIAMOND, "Order must persist");
        context.assertEquals(loaded.getHunger(), 7, "Hunger must persist");
        context.assertEquals(count(loaded.getCompanionInventory(), Items.DIAMOND), 5,
                "Diamonds must persist");
        context.assertEquals(count(loaded.getCompanionInventory(), Items.OAK_LOG), 3,
                "Logs must persist");
        context.assertTrue(owner.getUuid().equals(loaded.getOwnerUuid()), "Owner must persist");
        original.discard();
        loaded.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void eatsBestFoodAndRaisesHunger(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.setHunger(6);
        companion.addToInventory(new ItemStack(Items.COOKED_BEEF, 2));
        companion.addToInventory(new ItemStack(Items.BREAD, 4));

        context.assertTrue(companion.eatBestFood(), "Companion should eat when food is available");
        context.assertEquals(companion.getHunger(), 14, "Cooked beef restores eight hunger points");
        context.assertEquals(count(companion.getCompanionInventory(), Items.COOKED_BEEF), 1,
                "One cooked beef must be consumed");
        context.assertEquals(count(companion.getCompanionInventory(), Items.BREAD), 4,
                "Bread must stay untouched while a better food exists");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void harvestsLogIntoInventory(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3200, 160, 3200);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base, Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.east(2).toCenterPos());
        companion.setMode(CompanionMode.WOODCUT);

        context.assertTrue(companion.harvestBlock(base), "Mature log must be harvestable");
        context.assertTrue(world.getBlockState(base).isAir(), "Log block must be removed");
        context.assertTrue(count(companion.getCompanionInventory(), Items.OAK_LOG) >= 1,
                "Log drop must be collected");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void reapsAndReplantsMatureWheat(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3300, 160, 3300);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.FARMLAND.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base, Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7),
                Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.east(2).toCenterPos());
        companion.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 4));
        companion.setMode(CompanionMode.FARM);

        context.assertTrue(companion.harvestBlock(base), "Mature wheat must be harvestable");
        context.assertTrue(world.getBlockState(base).isOf(Blocks.WHEAT),
                "Wheat must be replanted");
        context.assertEquals(world.getBlockState(base).get(CropBlock.AGE), 0,
                "Replanted wheat must start at age zero");
        context.assertTrue(count(companion.getCompanionInventory(), Items.WHEAT) >= 1,
                "Wheat drops must be collected");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void defendsOwnerOnlyWhenFightingIsAllowed(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3400, 160, 3400);
        setRegionForced(world, base, 16, true);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base.east(2)));
        companion.setOwner(owner);
        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        zombie.setPosition(Vec3d.ofCenter(base.east(3)));
        zombie.setAiDisabled(true);
        world.spawnEntity(zombie);
        owner.setAttacker(zombie);

        companion.setMode(CompanionMode.PASSIVE);
        companion.tick();
        context.assertTrue(companion.getTarget() == null, "Passive mode must never retaliate");

        companion.setMode(CompanionMode.FOLLOW);
        context.waitAndRun(20, () -> {
            context.assertTrue(companion.getTarget() == zombie,
                    "Follow mode must defend the owner against an attacker");
            companion.discard();
            zombie.discard();
            owner.discard();
            setRegionForced(world, base, 16, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void approachingZombieTriggersCombatWithoutChangingOrder(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6700, 160, 6700);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base.east(2)));
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FARM);

        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        zombie.refreshPositionAndAngles(base.getX() + 2, base.getY(), base.getZ() + 8,
                0.0F, 0.0F);
        zombie.setAiDisabled(true);
        world.spawnEntity(zombie);

        context.waitAndRun(25, () -> {
            context.assertEquals(companion.getTarget(), zombie,
                    "A zombie closing within 12 blocks must be engaged before it lands a hit");
            context.assertEquals(companion.getState(), CompanionState.COMBAT,
                    "The visible AI state must switch to combat on its own, state="
                            + companion.getState());
            context.assertEquals(companion.getMode(), CompanionMode.FARM,
                    "Auto-defence must not replace the player's farm order");
            companion.discard();
            zombie.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void passiveCompanionIgnoresNearbyMonster(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6800, 160, 6800);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base.east(2)));
        companion.setOwner(owner);
        companion.setMode(CompanionMode.PASSIVE);

        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        zombie.refreshPositionAndAngles(base.getX() + 2, base.getY(), base.getZ() + 6,
                0.0F, 0.0F);
        zombie.setAiDisabled(true);
        world.spawnEntity(zombie);

        context.waitAndRun(30, () -> {
            context.assertTrue(companion.getTarget() == null,
                    "PASSIVE is the explicit no-fight order and must ignore nearby monsters");
            companion.discard();
            zombie.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void teleportsToOwnerOnSafeGround(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3500, 160, 3500);
        loadRegion(world, base, 20);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base.east(10)));
        companion.setOwner(owner);

        companion.teleportNearOwner();
        context.assertTrue(companion.squaredDistanceTo(owner) <= 25.0,
                "Companion must arrive beside the owner");
        BlockPos standing = companion.getBlockPos();
        context.assertTrue(!world.getBlockState(standing.down()).isAir(),
                "Teleport must choose a spot with a floor");
        context.assertTrue(world.getBlockState(standing).getFluidState().isEmpty(),
                "Teleport must not land inside a fluid");
        companion.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void lavaNextToWorkTargetIsDetected(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3600, 160, 3600);
        setRegionForced(world, base, 16, true);
        for (BlockPos pos : BlockPos.iterate(base.add(-2, -2, -2), base.add(2, 2, 2))) {
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
        world.setBlockState(base, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        context.assertTrue(!CompanionEntity.hasLavaNeighbor(world, base),
                "Dry stone must not be marked dangerous");
        world.setBlockState(base.north(), Blocks.LAVA.getDefaultState(), Block.NOTIFY_ALL);
        context.assertTrue(CompanionEntity.hasLavaNeighbor(world, base),
                "Lava next to a target must mark it dangerous");
        setRegionForced(world, base, 16, false);
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void spawnEggTargetsTheCompanionEntity(TestContext context) {
        context.assertTrue(ModItems.COMPANION_SPAWN_EGG instanceof SpawnEggItem,
                "Spawn egg must be a SpawnEggItem");
        SpawnEggItem egg = (SpawnEggItem) ModItems.COMPANION_SPAWN_EGG;
        context.assertTrue(egg.getEntityType(new ItemStack(ModItems.COMPANION_SPAWN_EGG))
                        == ModEntities.COMPANION,
                "Spawn egg must place a companion");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fullInventoryRejectsNewItems(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3700, 160, 3700);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base));
        SimpleInventory inventory = companion.getCompanionInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            inventory.setStack(slot, new ItemStack(Items.DIRT, 64));
        }
        context.assertTrue(!companion.canAccept(new ItemStack(Items.DIAMOND)),
                "Full inventory must reject new items");
        context.assertTrue(!companion.canAccept(new ItemStack(Items.DIRT, 1)),
                "Full stacks of an existing item must not accept more");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void plantsSeedsOnEmptyFarmland(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos farmland = new BlockPos(3800, 160, 3800);
        loadRegion(world, farmland, 4);
        world.setBlockState(farmland, Blocks.FARMLAND.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(farmland.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, farmland.east(2).toCenterPos());
        companion.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 2));
        companion.setMode(CompanionMode.FARM);

        context.assertTrue(companion.hasAnySeed(), "Wheat seeds must be detected");
        context.assertTrue(companion.plantCrop(farmland), "Seeds must be planted on farmland");
        context.assertTrue(world.getBlockState(farmland.up()).isOf(Blocks.WHEAT),
                "Planted block must be wheat");
        context.assertEquals(world.getBlockState(farmland.up()).get(CropBlock.AGE), 0,
                "Freshly planted wheat must start at age zero");
        context.assertEquals(count(companion.getCompanionInventory(), Items.WHEAT_SEEDS), 1,
                "Planting must consume exactly one seed");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void craftsAndEquipsAxeFromLogs(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.addToInventory(new ItemStack(Items.OAK_LOG, 3));

        context.assertTrue(companion.ensureTool(ToolKind.AXE, 0),
                "A companion with logs must craft an axe");
        context.assertTrue(companion.getMainHandStack().isOf(Items.WOODEN_AXE),
                "The crafted axe must be held in the main hand");
        context.assertTrue(count(companion.getCompanionInventory(), Items.OAK_LOG) < 3,
                "Crafting must consume logs");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void craftsStonePickaxeFromCobblestoneAndLog(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.addToInventory(new ItemStack(Items.OAK_LOG, 1));
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 3));

        context.assertTrue(companion.ensureTool(ToolKind.PICKAXE, 1),
                "A companion with cobblestone and wood must craft a stone pickaxe");
        context.assertTrue(companion.getMainHandStack().isOf(Items.STONE_PICKAXE),
                "The stone pickaxe must be equipped");
        context.assertEquals(count(companion.getCompanionInventory(), Items.COBBLESTONE), 0,
                "All three cobblestone must be consumed");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void diamondOreRequiresAnIronPickaxe(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE_PICKAXE));
        context.assertTrue(!companion.canHarvest(Blocks.DIAMOND_ORE.getDefaultState()),
                "A stone pickaxe must not harvest diamond ore");
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        context.assertTrue(companion.canHarvest(Blocks.DIAMOND_ORE.getDefaultState()),
                "An iron pickaxe must harvest diamond ore");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void staircaseMiningDescendsAndCollectsStone(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(3900, 160, 3900);
        setRegionForced(world, base, 5, true);
        loadRegion(world, base, 4);
        for (BlockPos pos : BlockPos.iterate(base.add(-2, -4, -2), base.add(2, 4, 2))) {
            world.setBlockState(pos, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        }
        world.setBlockState(base, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.OAK_LOG, 2));
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 3));
        context.assertTrue(companion.ensureTool(ToolKind.PICKAXE, 1),
                "The miner must equip a pickaxe first");
        // This test drives the helper directly; keep idle wandering from
        // competing with its movement. The full mining order has its own test.
        companion.setMode(CompanionMode.STAY);

        // Mining is timed now: drive the helper once per tick, exactly like the
        // mining goal does, and stop after the second step so the test measures
        // two staircase steps and not a full shaft.
        // Wait for remote forced chunks to start ticking before driving physics.
        for (int tick = 60; tick <= 300; tick++) {
            context.waitAndRun(tick, () -> {
                if (companion.getBlockY() > base.getY() - 2) {
                    companion.digStaircaseStep(Direction.EAST);
                }
            });
        }
        context.waitAndRun(340, () -> {
            context.assertTrue(world.getBlockState(base.east().down()).isAir(),
                    "The step floor block must be removed");
            context.assertTrue(world.getBlockState(base.east()).isAir(),
                    "The step head block must be removed");
            context.assertEquals(companion.getBlockPos().getY(), base.getY() - 2,
                    "Two staircase steps must lower the companion by two blocks, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.COBBLESTONE) >= 2,
                    "Mined stone must be collected");
            companion.discard();
            setRegionForced(world, base, 5, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 160)
    public void descentPlacesBlocksAndLowersCompanion(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4100, 160, 4100);
        setRegionForced(world, base, 5, true);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        for (int dx = 1; dx <= 4; dx++) {
            for (int dy = -4; dy <= 2; dy++) {
                world.setBlockState(base.add(dx, dy, 0), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 4));

        // Each step is a real walk off the ledge onto a freshly placed support,
        // so give the companion time to fall between attempts.
        for (int tick = 2; tick <= 100; tick += 10) {
            context.waitAndRun(tick, () -> {
                if (companion.getBlockY() > base.getY() - 3) {
                    companion.placeDescentStep(Direction.EAST);
                }
            });
        }
        context.waitAndRun(120, () -> {
            context.assertEquals(companion.getBlockPos().getY(), base.getY() - 3,
                    "Three descent steps must lower the companion by three blocks, y="
                            + companion.getBlockY());
            context.assertEquals(count(companion.getCompanionInventory(), Items.COBBLESTONE), 1,
                    "Each descent step must consume one building block");
            context.assertTrue(world.getBlockState(base.east(3).down(4)).isOf(Blocks.COBBLESTONE),
                    "The last step must leave a placed block beneath the companion");
            companion.discard();
            setRegionForced(world, base, 5, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 80)
    public void bridgeStepPlacesSupportAcrossGap(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5400, 160, 5400);
        setRegionForced(world, base, 6, true);
        loadRegion(world, base, 6);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        for (int dx = 1; dx <= 4; dx++) {
            for (int dy = -4; dy <= 2; dy++) {
                world.setBlockState(base.add(dx, dy, 0), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 4));

        context.assertTrue(companion.hasGapAhead(Direction.EAST),
                "A missing support block ahead must be detected as a gap");
        context.waitAndRun(2, () -> context.assertTrue(companion.bridgeStep(Direction.EAST),
                "The companion must place a block to bridge the gap"));
        context.waitAndRun(40, () -> {
            context.assertEquals(companion.getBlockPos(), base.east(),
                    "Bridging must walk onto the newly placed support, pos="
                            + companion.getBlockPos());
            context.assertTrue(world.getBlockState(base.east().down()).isOf(Blocks.COBBLESTONE),
                    "The gap must be filled with the carried block");
            context.assertEquals(count(companion.getCompanionInventory(), Items.COBBLESTONE), 3,
                    "Bridging must consume exactly one building block");
            companion.discard();
            setRegionForced(world, base, 6, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void pillarStepPlacesBlockUnderFeetAndRaisesCompanion(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5500, 160, 5500);
        setRegionForced(world, base, 4, true);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        for (int dy = 0; dy <= 3; dy++) {
            world.setBlockState(base.up(dy), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.DIRT, 3));

        context.waitAndRun(3, () -> context.assertTrue(companion.pillarStep(),
                "The companion must jump and place a block under its own feet"));
        context.waitAndRun(30, () -> {
            context.assertEquals(companion.getBlockPos().getY(), base.getY() + 1,
                    "Pillaring must raise the companion by one block, y="
                            + companion.getBlockY());
            context.assertTrue(world.getBlockState(base).isOf(Blocks.DIRT),
                    "The pillar block must stay under the companion");
            context.assertTrue(companion.pillarStep(),
                    "A second pillar step must work with clear headroom");
        });
        context.waitAndRun(60, () -> {
            context.assertEquals(companion.getBlockPos().getY(), base.getY() + 2,
                    "Two pillar steps must raise the companion by two blocks, y="
                            + companion.getBlockY());
            context.assertEquals(count(companion.getCompanionInventory(), Items.DIRT), 1,
                    "Two pillar steps must consume two blocks");
            companion.discard();
            setRegionForced(world, base, 4, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 240)
    public void followsAcrossGapByPlacingBlocksInsteadOfTeleporting(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5600, 160, 5600);
        setRegionForced(world, base, 12, true);
        loadRegion(world, base, 6);
        // Keep the gap unavoidable: clear the whole area so no path can detour.
        for (int x = -3; x <= 8; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = -2; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        for (int x = -2; x <= 0; x++) {
            for (int z = -2; z <= 2; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        for (int x = 4; x <= 7; x++) {
            for (int z = -2; z <= 2; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        for (int x = 1; x <= 3; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 2; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(5)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 8));

        context.waitAndRun(140, () -> {
            for (int dx = 1; dx <= 3; dx++) {
                context.assertTrue(world.getBlockState(base.add(dx, -1, 0))
                                .isOf(Blocks.COBBLESTONE),
                        "Gap block " + dx + " must be bridged with a carried block");
            }
            context.assertTrue(companion.getX() > base.getX() + 3.0,
                    "The companion must walk across its bridge, x=" + companion.getX());
            context.assertEquals(companion.getBlockPos().getY(), base.getY(),
                    "Bridging must keep the companion on the original level");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 240)
    public void pillarsUpToReachOwnerOnHighLedge(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5700, 160, 5700);
        setRegionForced(world, base, 12, true);
        loadRegion(world, base, 6);
        for (int x = -2; x <= 0; x++) {
            for (int z = -2; z <= 2; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        // A three-high plateau blocks the direct route to the owner.
        for (int x = 1; x <= 4; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
                world.setBlockState(base.add(x, 3, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 4, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.add(3, 3, 0)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 6));

        context.waitAndRun(200, () -> {
            context.assertTrue(world.getBlockState(base).isOf(Blocks.COBBLESTONE),
                    "The companion must pillar up with a block under its first step");
            context.assertTrue(world.getBlockState(base.up()).isOf(Blocks.COBBLESTONE),
                    "The second step must also be supported by a placed block");
            context.assertEquals(companion.getBlockPos().getY(), base.getY() + 3,
                    "The companion must climb onto the three-high ledge, y="
                            + companion.getBlockPos().getY());
            context.assertEquals(count(companion.getCompanionInventory(), Items.COBBLESTONE), 4,
                    "Climbing three blocks must consume exactly two pillar blocks");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 140)
    public void swimsTowardTheOwnerInWater(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4200, 160, 4200);
        setRegionForced(world, base, 12, true);
        for (int x = -4; x <= 6; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                if (x <= 3 && x >= -3 && z <= 3 && z >= -3) {
                    world.setBlockState(base.add(x, 0, z), Blocks.WATER.getDefaultState(),
                            Block.NOTIFY_ALL);
                    world.setBlockState(base.add(x, 1, z), Blocks.WATER.getDefaultState(),
                            Block.NOTIFY_ALL);
                } else {
                    world.setBlockState(base.add(x, 0, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                    world.setBlockState(base.add(x, 1, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base.east(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        double startX = companion.getX();

        context.waitAndRun(50, () -> {
            context.assertTrue(companion.getX() > startX + 0.8,
                    "A swimming companion must paddle toward its owner");
            context.assertTrue(companion.getY() >= base.getY() - 1.0,
                    "The companion must not sink to the bottom of the pool");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 180)
    public void divesToTheOwnersDepthUnderwater(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4800, 160, 4800);
        setRegionForced(world, base, 12, true);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                world.setBlockState(base.add(x, -3, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = -2; y <= 1; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.WATER.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
                for (int y = 2; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.down(2)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);

        context.waitAndRun(90, () -> {
            context.assertTrue(companion.getY() < base.getY() - 1.0,
                    "The companion must dive after the owner instead of bobbing on the surface, y="
                            + companion.getY() + " ownerY=" + owner.getY());
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 500)
    public void woodcutBootstrapsByHandAndThenCraftsAnAxe(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4900, 160, 4900);
        setRegionForced(world, base, 10, true);
        loadRegion(world, base, 10);
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = 0; y <= 4; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        BlockPos logPos = base.east(2);
        world.setBlockState(logPos, Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(logPos.up(), Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.WOODCUT);

        context.waitAndRun(380, () -> {
            context.assertTrue(world.getBlockState(logPos).isAir(),
                    "The order must be obeyed even with empty hands, block="
                            + world.getBlockState(logPos));
            context.assertTrue(companion.getToolTier(ToolKind.AXE) >= 0,
                    "After gathering the first wood it must craft and hold an axe, held="
                            + companion.getMainHandStack());
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 500)
    public void miningBootstrapsAxeAndPickaxeFromNearbyWood(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5000, 160, 5000);
        setRegionForced(world, base, 10, true);
        loadRegion(world, base, 10);
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = -5; y <= -1; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
                for (int y = 0; y <= 4; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        BlockPos logPos = base.west(2);
        world.setBlockState(logPos, Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(logPos.up(), Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.MINE_STONE);

        context.waitAndRun(60, () -> {
            CompanionRequest question = companion.getPendingRequest();
            context.assertTrue(question != null && question.kind() == CompanionRequest.Kind.EQUIPMENT_MATERIALS,
                    "Missing mandatory tools must ask how to obtain materials");
            companion.answerRequest(question.id(), 2);
        });

        context.waitAndRun(380, () -> {
            context.assertTrue(world.getBlockState(logPos).isAir(),
                    "A miner without a pickaxe must first gather wood, block="
                            + world.getBlockState(logPos));
            context.assertTrue(companion.getToolTier(ToolKind.PICKAXE) >= 0,
                    "It must craft a pickaxe from the gathered wood, held="
                            + companion.getMainHandStack());
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void teleportsIntoWaterWhenOwnerIsSwimming(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4300, 160, 4300);
        loadRegion(world, base, 12);
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 10; z++) {
                world.setBlockState(base.add(x, -2, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, -1, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 0, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(10).toBottomCenterPos());
        companion.setOwner(owner);

        companion.teleportNearOwner();
        context.assertTrue(companion.squaredDistanceTo(owner) <= 25.0,
                "A swimming owner must still be reachable by teleport");
        context.assertTrue(world.getBlockState(companion.getBlockPos()).isOf(Blocks.WATER),
                "The fallback teleport must land in the water next to the owner, was at "
                        + companion.getBlockPos() + " block="
                        + world.getBlockState(companion.getBlockPos()));
        companion.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void craftsFishingRodFromSticksAndString(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.addToInventory(new ItemStack(Items.STICK, 3));
        companion.addToInventory(new ItemStack(Items.STRING, 2));

        context.assertTrue(companion.ensureFishingRod(),
                "Three sticks and two string must craft a fishing rod");
        context.assertTrue(companion.getMainHandStack().isOf(Items.FISHING_ROD),
                "The crafted rod must be held in the main hand");
        context.assertEquals(count(companion.getCompanionInventory(), Items.STICK), 0,
                "The rod recipe must consume three sticks");
        context.assertEquals(count(companion.getCompanionInventory(), Items.STRING), 0,
                "The rod recipe must consume two string");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 180)
    public void fishingModeWalksToWaterAndCasts(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4400, 160, 4400);
        setRegionForced(world, base, 16, true);
        for (int x = -5; x <= 11; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 0, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 2, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        for (int x = 6; x <= 8; x++) {
            for (int z = -1; z <= 1; z++) {
                world.setBlockState(base.add(x, 0, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        // A stone rim keeps the pond from flooding the bank while the fisher walks up.
        for (int x = 5; x <= 9; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean water = x >= 6 && x <= 8 && z >= -1 && z <= 1;
                if (!water) {
                    world.setBlockState(base.add(x, 0, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        companion.setMode(CompanionMode.FISH);

        context.waitAndRun(120, () -> {
            context.assertTrue(companion.getX() > base.getX() + 3.0,
                    "The fisher must walk toward the water, x=" + companion.getX()
                            + " mode=" + companion.getMode()
                            + " rod=" + companion.holdsFishingRod()
                            + " pos=" + companion.getBlockPos());
            context.assertTrue(companion.holdsFishingRod(),
                    "The fisher must keep its rod ready at the bank");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 16, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void catchFishStoresLootAndWearsTheRod(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));

        ItemStack loot = companion.catchFish();
        context.assertTrue(!loot.isEmpty(), "A catch must always produce loot");
        context.assertTrue(count(companion.getCompanionInventory(), loot.getItem()) >= 1,
                "Catch loot must be stored in the companion inventory");
        context.assertEquals(companion.getMainHandStack().getDamage(), 1,
                "Catching a fish must wear the rod by one point");
        context.assertTrue(companion.getMainHandStack().isOf(Items.FISHING_ROD),
                "The rod must stay equipped after a catch");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void renameAndChatLanguageSurviveNbt(TestContext context) {
        ServerWorld world = context.getWorld();
        CompanionEntity companion = ModEntities.COMPANION.create(world);
        companion.setCompanionName("  Minh  ");
        companion.setLanguage(CompanionLanguage.EN);

        context.assertEquals(companion.getCompanionName(), "Minh",
                "The custom name must be trimmed and applied");
        context.assertEquals(companion.getLanguage(), CompanionLanguage.EN,
                "The chat language must switch immediately");

        NbtCompound nbt = new NbtCompound();
        companion.writeNbt(nbt);
        CompanionEntity loaded = ModEntities.COMPANION.create(world);
        loaded.readNbt(nbt);
        context.assertEquals(loaded.getCompanionName(), "Minh", "The name must persist");
        context.assertEquals(loaded.getLanguage(), CompanionLanguage.EN,
                "The chat language must persist");

        loaded.setCompanionName("   ");
        context.assertTrue(CompanionNames.pool().contains(loaded.getCompanionName()),
                "A blank rename must roll a fresh random name, got "
                        + loaded.getCompanionName());
        context.assertTrue(loaded.isCustomNameVisible(),
                "The fresh random name must render above the companion");
        companion.discard();
        loaded.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void freshCompanionsGetDistinctVisibleNames(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6500, 160, 6500);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 8);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base.add(0, 0, -4)));
        world.spawnEntity(owner);

        CompanionEntity first = spawnCompanion(world, Vec3d.ofCenter(base));
        context.waitAndRun(50, () -> {
            context.assertTrue(first.getCustomName() != null,
                    "A spawned companion must name itself automatically");
            context.assertTrue(first.isCustomNameVisible(),
                    "The random name must render above the companion");
            context.assertTrue(CompanionNames.pool().contains(first.getCompanionName()),
                    "The auto name must come from the name pool, got "
                            + first.getCompanionName());

            CompanionEntity second = spawnCompanion(world,
                    Vec3d.ofCenter(base.add(2, 0, 0)));
            second.setOwner(owner);
            context.assertTrue(second.isCustomNameVisible(),
                    "Adopting a companion must show its name");
            context.assertTrue(!first.getCompanionName().equals(second.getCompanionName()),
                    "Two companions must not share the same random name, both got "
                            + first.getCompanionName());

            first.discard();
            second.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fightModeCraftsASwordFromPlanks(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4500, 160, 4500);
        loadRegion(world, base, 4);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.OAK_PLANKS, 8));
        companion.addToInventory(new ItemStack(Items.STICK, 2));

        context.assertTrue(companion.ensureSword(),
                "Planks and sticks must be enough to craft a wooden sword");
        context.assertTrue(companion.holdsSword(),
                "The crafted sword must be equipped in the main hand");
        context.assertTrue(companion.getMainHandStack().isOf(Items.WOODEN_SWORD),
                "Without stone or iron the companion must craft a wooden sword");
        context.assertEquals(count(companion.getCompanionInventory(), Items.STICK), 1,
                "The sword recipe must consume one stick");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void shelterRequestsAcceptChatChoices(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());

        int id = companion.openShelterRequest(18);
        context.assertTrue(id > 0, "A shelter question must get a fresh id");
        context.assertEquals(companion.getPendingRequest().kind(),
                CompanionRequest.Kind.SHELTER_MATERIALS, "The question must be about materials");
        context.assertTrue(companion.answerRequest(id, 0), "Clicking gather must apply");
        context.assertEquals(companion.getShelterSupply(), CompanionEntity.ShelterSupply.GATHER,
                "Option zero must start self-gathering");

        context.assertTrue(!companion.answerRequest(id, 1),
                "A question that was already answered must expire");

        int chestId = companion.openChestRequest(BlockPos.ORIGIN, Items.OAK_PLANKS, 10);
        context.assertTrue(chestId > 0, "A chest question must get a fresh id");
        context.assertTrue(companion.answerRequest(chestId, 1), "Denying the chest must apply");
        context.assertTrue(companion.isChestDenied(BlockPos.ORIGIN),
                "A denied chest must be remembered");

        companion.recordGathered(new ItemStack(Items.OAK_PLANKS));
        context.assertTrue(companion.isSelfGathered(new ItemStack(Items.OAK_PLANKS)),
                "Planks gathered by the companion are free to reuse");
        context.assertTrue(!companion.isSelfGathered(new ItemStack(Items.OAK_LOG)),
                "Items the companion never gathered are foreign");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 3000)
    public void shelterModeBuildsAVillagerHouseSlowly(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4600, 160, 4600);
        setRegionForced(world, base, 16, true);
        loadRegion(world, base, 16);
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = 0; y <= 5; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.DIRT, 64));
        companion.addToInventory(new ItemStack(Items.DIRT, 36));
        companion.setMode(CompanionMode.SHELTER);

        boolean[] done = {false};
        boolean[] pacingChecked = {false};
        for (int checkAt : new int[]{80, 240, 400, 600, 800, 1000, 1200, 1400, 1600,
                1800, 2000, 2200, 2400, 2600, 2800}) {
            boolean last = checkAt == 2800;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                if (!pacingChecked[0]) {
                    pacingChecked[0] = true;
                    int early = countPlacedBlocks(world, base, 8);
                    context.assertTrue(early <= 15,
                            "A player-like build must not place a house in a few ticks, placed="
                                    + early + " after " + checkAt + " ticks");
                }
                if (companion.getHomePos() == null) {
                    if (last) {
                        context.assertTrue(false,
                                "The villager house must finish, mode=" + companion.getMode()
                                        + " pos=" + companion.getBlockPos()
                                        + " blocks=" + companion.countBuildingBlocks()
                                        + " placed=" + countPlacedBlocks(world, base, 8));
                    }
                    return;
                }
                done[0] = true;
                verifyVillagerHouse(context, world, companion.getHomePos());
                companion.discard();
                owner.discard();
                setRegionForced(world, base, 16, false);
                context.complete();
            });
        }
    }

    // ------------------------------------------------------------------
    // Animal husbandry and creeper/allied combat
    // ------------------------------------------------------------------

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void understandsAnimalHusbandryOrders(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        companion.setOwner(owner);
        companion.setLanguage(CompanionLanguage.VI);

        CompanionConversation.Parsed vietnamese =
                CompanionConversation.parse(companion, owner, "nuoi gia suc giup toi");
        context.assertEquals(vietnamese.task(), CompanionTask.RANCH,
                "“nuoi gia suc” must start the ranch task");
        CompanionConversation.Parsed english =
                CompanionConversation.parse(companion, owner, "raise animals please");
        context.assertEquals(english.task(), CompanionTask.RANCH,
                "“raise animals” must start the ranch task");

        companion.setRanchPenPos(new BlockPos(12, 64, -8));
        NbtCompound nbt = new NbtCompound();
        companion.writeNbt(nbt);
        CompanionEntity loaded = ModEntities.COMPANION.create(context.getWorld());
        loaded.readNbt(nbt);
        context.assertEquals(loaded.getRanchPenPos(), new BlockPos(12, 64, -8),
                "The ranch pen gate must persist across save and load");

        companion.discard();
        loaded.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void ranchFeedsTwoCowsInAnExistingPen(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9000, 160, 9000);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);

        CowEntity first = spawnCow(world, base.add(0, 0, -1));
        CowEntity second = spawnCow(world, base.add(0, 0, 1));
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(5).toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.WHEAT, 8));
        companion.setTask(CompanionTask.RANCH);

        boolean[] done = {false};
        for (int checkAt : new int[]{60, 120, 180, 240, 300, 360, 420, 480, 540}) {
            boolean last = checkAt == 540;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                List<CowEntity> cows = cowsInPen(world, base);
                boolean loving = first.isInLove() || second.isInLove();
                boolean baby = cows.stream().anyMatch(CowEntity::isBaby);
                if (!baby) {
                    if (last) {
                        context.assertTrue(false,
                                "The ranch must feed the cows with wheat, love=" + loving
                                        + " wheat=" + count(companion.getCompanionInventory(), Items.WHEAT)
                                        + " state=" + companion.getState()
                                        + " pos=" + companion.getBlockPos()
                                        + " pen=" + companion.getRanchPenPos());
                    }
                    return;
                }
                done[0] = true;
                int remaining = companion.countItem(Items.WHEAT)
                        + (companion.getMainHandStack().isOf(Items.WHEAT)
                        ? companion.getMainHandStack().getCount() : 0);
                context.assertEquals(remaining, 6,
                        "Breeding two cows must consume exactly two real wheat items");
                for (CowEntity calf : cows) {
                    if (calf.isBaby()) {
                        calf.discard();
                    }
                }
                companion.discard();
                first.discard();
                second.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void ranchCullsExtraAnimalsAndKeepsSix(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9100, 160, 9100);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);

        int[][] offsets = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0},
                {-1, 1}, {0, 1}, {1, 1}};
        List<CowEntity> herd = new ArrayList<>();
        for (int[] offset : offsets) {
            CowEntity cow = spawnCow(world, base.add(offset[0], 0, offset[1]));
            cow.setHealth(4.0F);
            herd.add(cow);
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.WOODEN_SWORD));
        companion.setTask(CompanionTask.RANCH);

        boolean[] done = {false};
        for (int checkAt : new int[]{40, 80, 120, 180, 240, 300, 360, 420, 480, 540}) {
            boolean last = checkAt == 540;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                int alive = 0;
                for (CowEntity cow : herd) {
                    if (cow.isAlive() && !cow.isRemoved()) {
                        alive++;
                    }
                }
                if (alive > 6) {
                    if (last) {
                        context.assertTrue(false,
                                "The ranch must cull down to six breeders, alive=" + alive
                                        + " state=" + companion.getState()
                                        + " pos=" + companion.getBlockPos());
                    }
                    return;
                }
                done[0] = true;
                context.assertEquals(alive, 6,
                        "Exactly six adults must remain after culling, alive=" + alive);
                for (CowEntity cow : herd) {
                    cow.discard();
                }
                companion.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 700)
    public void ranchLuresAWanderingCowIntoThePen(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9500, 160, 9500);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);

        CowEntity cow = spawnCow(world, base.east(6));
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.west(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(4).toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.WHEAT, 4));
        companion.setTask(CompanionTask.RANCH);
        BlockPos gate = base.east(2);

        boolean[] done = {false};
        for (int checkAt : new int[]{80, 120, 160, 200, 260, 320, 400, 480, 560}) {
            boolean last = checkAt == 560;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                boolean inside = cowsInPen(world, base).contains(cow);
                BlockState gateState = world.getBlockState(gate);
                boolean closed = gateState.getBlock() instanceof FenceGateBlock
                        && !gateState.get(FenceGateBlock.OPEN);
                if (!inside || !closed) {
                    if (last) {
                        context.assertTrue(false,
                                "The ranch must lure the cow in through the gate, inside=" + inside
                                        + " cow=" + cow.getBlockPos()
                                        + " closed=" + closed
                                        + " state=" + companion.getState()
                                        + " pos=" + companion.getBlockPos());
                    }
                    return;
                }
                done[0] = true;
                context.assertTrue(companion.getMainHandStack().isOf(Items.WHEAT),
                        "The lure must visibly hold the cow's own food");
                companion.discard();
                cow.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 2400)
    public void ranchBuildsAFencePenAroundTheHerd(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9200, 160, 9200);
        setRegionForced(world, base, 16, true);
        flatArea(world, base, 14);
        CowEntity cow = spawnCow(world, base);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.west(7)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(6).toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.OAK_FENCE, 24));
        companion.addToInventory(new ItemStack(Items.OAK_FENCE_GATE, 2));
        companion.setTask(CompanionTask.RANCH);

        boolean[] done = {false};
        boolean[] pacingChecked = {false};
        for (int checkAt : new int[]{60, 160, 260, 400, 600, 800, 1000, 1200, 1500, 1800, 2100}) {
            boolean last = checkAt == 2100;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                if (!pacingChecked[0]) {
                    pacingChecked[0] = true;
                    int early = countFencesAround(world, base, 5);
                    context.assertTrue(early < 12,
                            "A fence pen must be built one block at a time, placed="
                                    + early + " after " + checkAt + " ticks");
                }
                BlockPos pen = companion.getRanchPenPos();
                if (pen == null) {
                    if (last) {
                        context.assertTrue(false,
                                "The ranch must finish a fence pen, state=" + companion.getState()
                                        + " pos=" + companion.getBlockPos()
                                        + " fences=" + companion.countMatching(stack -> stack.isIn(
                                        net.minecraft.registry.tag.ItemTags.FENCES))
                                        + " gate=" + companion.countMatching(stack -> stack.isIn(
                                        net.minecraft.registry.tag.ItemTags.FENCE_GATES)));
                    }
                    return;
                }
                done[0] = true;
                context.assertTrue(world.getBlockState(pen).getBlock() instanceof FenceGateBlock,
                        "The stored ranch position must be a fence gate");
                int fences = countFencesAround(world, pen, 7);
                context.assertTrue(fences >= 20,
                        "The finished pen must have a full fence ring, fences=" + fences);
                cow.discard();
                companion.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void autoDefenseEngagesCreepers(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9300, 160, 9300);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(2)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);

        CreeperEntity creeper = EntityType.CREEPER.create(world);
        creeper.refreshPositionAndAngles(base.getX() + 6.5, base.getY(),
                base.getZ() + 0.5, 0.0F, 0.0F);
        creeper.setAiDisabled(true);
        creeper.setPersistent();
        creeper.setHealth(40.0F);
        world.spawnEntity(creeper);

        boolean[] done = {false};
        for (int checkAt : new int[]{5, 10, 20, 30, 45, 60}) {
            boolean last = checkAt == 60;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                if (companion.getTarget() == creeper) {
                    done[0] = true;
                    context.assertEquals(companion.getState(), CompanionState.COMBAT,
                            "Engaging a creeper must show the combat state");
                    companion.discard();
                    creeper.discard();
                    owner.discard();
                    context.complete();
                    return;
                }
                if (last) {
                    context.assertTrue(false,
                            "A nearby creeper must be engaged, target="
                                    + companion.getTarget() + " mode=" + companion.getWorkMode());
                }
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void ownerAttackerIsAnsweredByNearbyAllies(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9400, 160, 9400);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);

        CompanionEntity first = spawnCompanion(world, base.east(2).toBottomCenterPos());
        first.setOwner(owner);
        CompanionEntity second = spawnCompanion(world, base.west(2).toBottomCenterPos());
        second.setOwner(owner);

        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        zombie.refreshPositionAndAngles(base.getX() + 0.5, base.getY(),
                base.getZ() + 5.5, 0.0F, 0.0F);
        zombie.setAiDisabled(true);
        zombie.setPersistent();
        zombie.setHealth(40.0F);
        world.spawnEntity(zombie);

        owner.damage(world.getDamageSources().mobAttack(zombie), 1.0F);

        boolean[] done = {false};
        for (int checkAt : new int[]{2, 5, 10, 20, 40, 60}) {
            boolean last = checkAt == 60;
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                boolean firstEngaged = first.getTarget() == zombie;
                boolean secondEngaged = second.getTarget() == zombie;
                if (firstEngaged && secondEngaged) {
                    done[0] = true;
                    first.discard();
                    second.discard();
                    zombie.discard();
                    owner.discard();
                    context.complete();
                    return;
                }
                if (last) {
                    context.assertTrue(false,
                            "The owner's attacker must pull in every ally within ten blocks, first="
                                    + first.getTarget() + " second=" + second.getTarget());
                }
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 700)
    public void ranchCraftsAndReturnsLeadAfterWalkingCowIntoPen(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9600, 160, 9600);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);
        CowEntity cow = spawnCow(world, base.east(6));
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.west(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(4).toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.STRING, 4));
        companion.addToInventory(new ItemStack(Items.SLIME_BALL));
        companion.setTask(CompanionTask.RANCH);
        boolean[] attached = {false};
        boolean[] done = {false};
        for (int checkAt : new int[]{1, 2, 5, 10, 20, 40, 80, 120, 180, 260, 360, 480, 600}) {
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                attached[0] |= cow.isLeashed() && cow.getLeashHolder() == companion;
                boolean closed = !world.getBlockState(base.east(2)).get(FenceGateBlock.OPEN);
                if (!cowsInPen(world, base).contains(cow) || !closed || cow.isLeashed()) {
                    if (checkAt == 600) {
                        context.assertTrue(false, "The crafted lead must bring the cow into the pen, cow="
                                + cow.getBlockPos() + " companion=" + companion.getBlockPos());
                    }
                    return;
                }
                context.assertTrue(attached[0], "The cow must actually be leashed to the companion");
                context.assertEquals(companion.countItem(Items.STRING), 0, "Crafting must spend four string");
                context.assertEquals(companion.countItem(Items.SLIME_BALL), 0, "Crafting must spend a slime ball");
                context.assertEquals(companion.countItem(Items.LEAD), 1, "Detaching must return one reusable lead");
                done[0] = true;
                cow.discard();
                companion.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 160)
    public void ranchDoesNotLureWithoutFoodOrLead(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9700, 160, 9700);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);
        CowEntity cow = spawnCow(world, base.east(6));
        cow.setAiDisabled(true);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.west(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.east(4).toBottomCenterPos());
        companion.setOwner(owner);
        companion.setTask(CompanionTask.RANCH);
        context.waitAndRun(120, () -> {
            context.assertFalse(cowsInPen(world, base).contains(cow), "No food or lead means no fake lure");
            context.assertTrue(cow.getNavigation().isIdle(), "Do not give the animal a route without bait or a lead");
            context.assertFalse(world.getBlockState(base.east(2)).get(FenceGateBlock.OPEN),
                    "Keep the gate shut while gathering missing supplies");
            cow.discard();
            companion.discard();
            owner.discard();
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 700)
    public void ranchUsesCorrectFoodForMixedCowsAndPigs(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9800, 160, 9800);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 12);
        buildCowPen(world, base);
        CowEntity cowA = spawnCow(world, base.add(-1, 0, -1));
        CowEntity cowB = spawnCow(world, base.add(1, 0, -1));
        PigEntity pigA = EntityType.PIG.create(world);
        PigEntity pigB = EntityType.PIG.create(world);
        pigA.refreshPositionAndAngles(Vec3d.ofBottomCenter(base.add(-1, 0, 1)), 0, 0);
        pigB.refreshPositionAndAngles(Vec3d.ofBottomCenter(base.add(1, 0, 1)), 0, 0);
        pigA.setPersistent();
        pigB.setPersistent();
        world.spawnEntity(pigA);
        world.spawnEntity(pigB);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(6)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.addToInventory(new ItemStack(Items.WHEAT, 4));
        companion.addToInventory(new ItemStack(Items.CARROT, 4));
        companion.setTask(CompanionTask.RANCH);
        boolean[] done = {false};
        for (int checkAt : new int[]{1, 5, 10, 20, 40, 60, 80, 120, 180, 260, 360, 480, 600}) {
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                int wheat = companion.countItem(Items.WHEAT)
                        + (companion.getMainHandStack().isOf(Items.WHEAT) ? companion.getMainHandStack().getCount() : 0);
                int carrots = companion.countItem(Items.CARROT)
                        + (companion.getMainHandStack().isOf(Items.CARROT) ? companion.getMainHandStack().getCount() : 0);
                if (cowA.isInLove() || cowB.isInLove() || cowA.getBreedingAge() > 0 || cowB.getBreedingAge() > 0) {
                    context.assertTrue(wheat < 4, "Cows must not enter love mode without consuming wheat");
                }
                if (pigA.isInLove() || pigB.isInLove() || pigA.getBreedingAge() > 0 || pigB.getBreedingAge() > 0) {
                    context.assertTrue(carrots < 4, "Pigs must not enter love mode from wheat");
                }
                boolean cowBaby = cowsInPen(world, base).stream().anyMatch(CowEntity::isBaby);
                List<PigEntity> pigs = world.getEntitiesByClass(PigEntity.class,
                        new net.minecraft.util.math.Box(base).expand(2), pig -> pig.isAlive());
                boolean pigBaby = pigs.stream().anyMatch(PigEntity::isBaby);
                if (!cowBaby || !pigBaby) {
                    if (checkAt == 600) {
                        context.assertTrue(false, "Both species must breed with their own food, cowBaby="
                                + cowBaby + " pigBaby=" + pigBaby + " wheat=" + wheat + " carrots=" + carrots);
                    }
                    return;
                }
                context.assertEquals(wheat, 2, "Two cows consume two wheat");
                context.assertEquals(carrots, 2, "Two pigs consume two carrots");
                done[0] = true;
                cowsInPen(world, base).forEach(CowEntity::discard);
                pigs.forEach(PigEntity::discard);
                companion.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1000)
    public void ranchHarvestsRealWheatOutsidePenThenBreeds(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9900, 160, 9900);
        setRegionForced(world, base, 16, true);
        flatArea(world, base, 14);
        buildCowPen(world, base);
        spawnCow(world, base.add(0, 0, -1));
        spawnCow(world, base.add(0, 0, 1));
        for (int z = -1; z <= 1; z++) {
            BlockPos crop = base.add(7, 0, z);
            world.setBlockState(crop.down(), Blocks.FARMLAND.getDefaultState(), Block.NOTIFY_ALL);
            world.setBlockState(crop, ((CropBlock) Blocks.WHEAT).withAge(7), Block.NOTIFY_ALL);
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.east(10)));
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setTask(CompanionTask.RANCH);
        boolean[] done = {false};
        for (int checkAt : new int[]{120, 240, 360, 480, 600, 720, 840, 920}) {
            context.waitAndRun(checkAt, () -> {
                if (done[0]) {
                    return;
                }
                List<CowEntity> cows = cowsInPen(world, base);
                if (cows.stream().noneMatch(CowEntity::isBaby)) {
                    if (checkAt == 920) {
                        context.assertTrue(false, "The ranch must leave the pen, harvest real food, return and breed, pos="
                                + companion.getBlockPos() + " wheat=" + companion.countItem(Items.WHEAT));
                    }
                    return;
                }
                long harvested = java.util.stream.IntStream.rangeClosed(-1, 1)
                        .filter(z -> !world.getBlockState(base.add(7, 0, z)).isOf(Blocks.WHEAT)).count();
                context.assertTrue(harvested >= 2, "Breeding must be backed by two actually harvested wheat crops");
                done[0] = true;
                cows.forEach(CowEntity::discard);
                companion.discard();
                owner.discard();
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void playerAttackingOwnerTriggersAlliesOnlyWithinTenBlocks(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(10000, 160, 10000);
        setRegionForced(world, base, 24, true);
        flatArea(world, base, 24);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        world.spawnEntity(owner);
        PlayerEntity otherOwner = context.createMockPlayer(GameMode.SURVIVAL);
        otherOwner.setPosition(Vec3d.ofBottomCenter(base.west(5)));
        world.spawnEntity(otherOwner);
        PlayerEntity attacker = context.createMockPlayer(GameMode.SURVIVAL);
        attacker.setPosition(Vec3d.ofBottomCenter(base.east(20)));
        world.spawnEntity(attacker);
        CompanionEntity first = spawnCompanion(world, base.east(2).toBottomCenterPos());
        first.setOwner(owner);
        first.setMode(CompanionMode.STAY);
        CompanionEntity near = spawnCompanion(world, base.east(6).toBottomCenterPos());
        near.setOwner(otherOwner);
        near.setMode(CompanionMode.STAY);
        CompanionEntity diagonal = spawnCompanion(world, base.add(11, 0, 8).toBottomCenterPos());
        diagonal.setOwner(otherOwner);
        diagonal.setMode(CompanionMode.STAY);
        CompanionEntity passive = spawnCompanion(world, base.add(3, 0, 2).toBottomCenterPos());
        passive.setOwner(otherOwner);
        passive.setMode(CompanionMode.PASSIVE);
        owner.damage(world.getDamageSources().playerAttack(attacker), 1.0F);
        context.waitAndRun(10, () -> {
            context.assertEquals(first.getTarget(), attacker, "A player attacking the owner must trigger defense");
            context.assertEquals(near.getTarget(), attacker, "A nearby NPC must join against that same player");
            context.assertTrue(diagonal.getTarget() == null, "A diagonal ally beyond ten blocks must not join");
            context.assertTrue(passive.getTarget() == null, "Passive mode must stay out of combat");
            first.discard();
            near.discard();
            diagonal.discard();
            passive.discard();
            owner.discard();
            otherOwner.discard();
            attacker.discard();
            context.complete();
        });
    }

    private static void buildCowPen(ServerWorld world, BlockPos center) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean perimeter = Math.abs(x) == 2 || Math.abs(z) == 2;
                if (!perimeter) {
                    continue;
                }
                BlockPos pos = center.add(x, 0, z);
                if (x == 2 && z == 0) {
                    world.setBlockState(pos, Blocks.OAK_FENCE_GATE.getDefaultState()
                            .with(FenceGateBlock.FACING, Direction.EAST), Block.NOTIFY_ALL);
                } else {
                    world.setBlockState(pos, Blocks.OAK_FENCE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
    }

    private static CowEntity spawnCow(ServerWorld world, BlockPos pos) {
        CowEntity cow = EntityType.COW.create(world);
        cow.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        cow.setPersistent();
        world.spawnEntity(cow);
        return cow;
    }

    private static List<CowEntity> cowsInPen(ServerWorld world, BlockPos center) {
        return world.getEntitiesByClass(CowEntity.class,
                new net.minecraft.util.math.Box(center.getX() - 2.0, center.getY() - 1.0,
                        center.getZ() - 2.0, center.getX() + 3.0, center.getY() + 3.0,
                        center.getZ() + 3.0),
                cow -> cow.isAlive() && !cow.isRemoved());
    }

    private static int countFencesAround(ServerWorld world, BlockPos center, int radius) {
        int fences = 0;
        for (BlockPos pos : BlockPos.iterate(center.add(-radius, 0, -radius),
                center.add(radius, 1, radius))) {
            BlockState state = world.getBlockState(pos);
            if (state.isIn(net.minecraft.registry.tag.BlockTags.FENCES)
                    || state.getBlock() instanceof FenceGateBlock) {
                fences++;
            }
        }
        return fences;
    }

    private static int countPlacedBlocks(ServerWorld world, BlockPos base, int radius) {
        int placed = 0;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = 0; y <= 5; y++) {
                    if (!world.getBlockState(base.add(x, y, z)).isAir()) {
                        placed++;
                    }
                }
            }
        }
        return placed;
    }

    private static void verifyVillagerHouse(TestContext context, ServerWorld world, BlockPos home) {
        int bottomOpen = 0;
        int topOpen = 0;
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                boolean perimeter = x == 0 || x == 4 || z == 0 || z == 4;
                if (!perimeter) {
                    continue;
                }
                if (world.getBlockState(home.add(x, 1, z)).isAir()) {
                    bottomOpen++;
                }
                if (world.getBlockState(home.add(x, 2, z)).isAir()) {
                    topOpen++;
                }
            }
        }
        context.assertEquals(bottomOpen, 1,
                "Only the 1x2 doorway may be open in the bottom course, open=" + bottomOpen);
        context.assertEquals(topOpen, 4,
                "The doorway and three windows must open the top course, open=" + topOpen);

        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 1; y <= 2; y++) {
                    context.assertTrue(world.getBlockState(home.add(x, y, z)).isAir(),
                            "The 3x3 interior must stay walkable at " + x + "," + y + "," + z);
                }
            }
        }

        int eaves = 0;
        int ridge = 0;
        int roof = 0;
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                if (!world.getBlockState(home.add(x, 3, z)).isAir()) {
                    eaves++;
                }
                if (!world.getBlockState(home.add(x, 5, z)).isAir()) {
                    ridge++;
                }
                for (int y = 3; y <= 5; y++) {
                    if (!world.getBlockState(home.add(x, y, z)).isAir()) {
                        roof++;
                    }
                }
            }
        }
        context.assertEquals(eaves, 25,
                "The eaves must cover the whole 5x5 footprint, solid=" + eaves);
        context.assertEquals(ridge, 5,
                "The ridge must run across the house, solid=" + ridge);
        context.assertEquals(roof, 45,
                "The stepped roof must use exactly 45 blocks, solid=" + roof);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void picksUpItemsThrownByTheOwner(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(4700, 160, 4700);
        setRegionForced(world, base, 8, true);
        loadRegion(world, base, 8);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 0, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base));
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);

        ItemEntity dropped = new ItemEntity(world, base.getX() + 1.0, base.getY(),
                base.getZ() + 1.0, new ItemStack(Items.DIAMOND, 2));
        dropped.setOwner(owner.getUuid());
        dropped.setPickupDelay(40);
        world.spawnEntity(dropped);

        context.waitAndRun(60, () -> {
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIAMOND) >= 2,
                    "A thrown item must be collected even during its pickup delay, dropped="
                            + dropped.isRemoved() + " pos=" + dropped.getBlockPos()
                            + " companion=" + companion.getBlockPos());
            companion.discard();
            owner.discard();
            dropped.discard();
            setRegionForced(world, base, 8, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void conversationParsesVietnameseAndEnglishOrders(TestContext context) {
        ServerWorld world = context.getWorld();
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        CompanionEntity companion = ModEntities.COMPANION.create(world);

        CompanionConversation.Parsed pvp =
                CompanionConversation.parse(companion, owner, "pvp với tôi");
        context.assertEquals(pvp.action(), CompanionConversation.Action.PVP_ON,
                "pvp voi toi must start a friendly spar");
        CompanionConversation.Parsed stop =
                CompanionConversation.parse(companion, owner, "stop pvp");
        context.assertEquals(stop.action(), CompanionConversation.Action.PVP_OFF,
                "stop pvp must end the spar");
        CompanionConversation.Parsed flowers =
                CompanionConversation.parse(companion, owner, "kiếm hoa");
        context.assertEquals(flowers.action(), CompanionConversation.Action.SEEK,
                "kiem hoa must be a seek order");
        context.assertTrue(flowers.flowers(), "Flower seek must set the flower flag");
        CompanionConversation.Parsed obsidian =
                CompanionConversation.parse(companion, owner, "đào obsidian");
        context.assertEquals(obsidian.block(), Blocks.OBSIDIAN,
                "dao obsidian must target obsidian");
        CompanionConversation.Parsed bareObsidian =
                CompanionConversation.parse(companion, owner, "obsidian");
        context.assertEquals(bareObsidian.block(), Blocks.OBSIDIAN,
                "Typing just obsidian must be a seek order");
        CompanionConversation.Parsed bareDiamond =
                CompanionConversation.parse(companion, owner, "kim cương");
        context.assertEquals(bareDiamond.block(), Blocks.DIAMOND_ORE,
                "Typing just kim cuong must target diamond ore");
        CompanionConversation.Parsed bareLog =
                CompanionConversation.parse(companion, owner, "oak log");
        context.assertEquals(bareLog.block(), Blocks.OAK_LOG,
                "Typing just oak log must target that block");
        CompanionConversation.Parsed chat =
                CompanionConversation.parse(companion, owner, "tôi đã ăn");
        context.assertTrue(chat.action() != CompanionConversation.Action.SEEK,
                "A normal sentence containing 'da' must not turn into a stone seek");
        CompanionConversation.Parsed stone =
                CompanionConversation.parse(companion, owner, "đào đá");
        context.assertEquals(stone.mode(), CompanionMode.MINE_STONE,
                "dao da must stay the stone order, not a block seek");
        CompanionConversation.Parsed patrol =
                CompanionConversation.parse(companion, owner, "tuần tra");
        context.assertEquals(patrol.task(), CompanionTask.PATROL,
                "tuan tra must start the patrol task");
        CompanionConversation.Parsed sit =
                CompanionConversation.parse(companion, owner, "sit down");
        context.assertEquals(sit.action(), CompanionConversation.Action.SIT,
                "sit down must be understood in English");
        companion.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void conversationMemoryKeepsOnlyRecentExchanges(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.remember("pvp với tôi", "Được!", "pvp");
        companion.remember("tìm hoa", "Đi ngay.", "seek:flowers");
        context.assertEquals(companion.getMemory().size(), 2, "Both exchanges are remembered");
        context.assertEquals(companion.lastTopic(), "seek:flowers",
                "The latest topic wins");

        for (int index = 0; index < 10; index++) {
            companion.remember("câu " + index, "trả lời " + index, "topic:" + index);
        }
        context.assertEquals(companion.getMemory().size(), CompanionConversation.MAX_MEMORY,
                "Memory must be capped");
        context.assertEquals(companion.lastTopic(), "topic:9",
                "The newest exchange must survive trimming");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stateMachineReflectsOrdersTasksAndSparring(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.refreshState();
        context.assertEquals(companion.getState(), CompanionState.IDLE,
                "An idle companion reports idle");

        companion.setMode(CompanionMode.FARM);
        companion.refreshState();
        context.assertEquals(companion.getState(), CompanionState.FARMING,
                "Farm order reports farming");

        companion.setTask(CompanionTask.PATROL);
        context.assertEquals(companion.getState(), CompanionState.PATROL,
                "Patrol task reports patrolling");

        companion.setPvpEnabled(true);
        context.assertEquals(companion.getState(), CompanionState.COMBAT,
                "Sparring reports combat");

        companion.setPvpEnabled(false);
        companion.clearTask();
        companion.setMode(CompanionMode.FOLLOW);
        companion.refreshState();
        context.assertEquals(companion.getState(), CompanionState.IDLE,
                "Following without movement returns to idle");

        companion.setSitting(true);
        context.assertTrue(companion.isSitting(), "Sitting flag must stick");
        companion.setSitting(false);
        context.assertTrue(!companion.isSitting(), "Sitting flag must clear");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void seekTaskSelectsMiningStateAndToolTarget(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.setSeek(Blocks.OBSIDIAN, false, false);
        context.assertEquals(companion.getTask(), CompanionTask.SEEK,
                "A seek order starts the seek task");
        context.assertEquals(companion.getSeekBlock(), Blocks.OBSIDIAN,
                "The seek target must be obsidian");

        companion.refreshState();
        context.assertEquals(companion.getState(), CompanionState.MINING,
                "Mining stone-like blocks reports mining");

        companion.setSeek(null, true, false);
        companion.refreshState();
        context.assertEquals(companion.getState(), CompanionState.GATHERING,
                "Picking flowers reports gathering");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void personalityIsRememberedAcrossNbt(TestContext context) {
        CompanionEntity original = ModEntities.COMPANION.create(context.getWorld());
        original.setPersonality(CompanionPersonality.BOLD);
        NbtCompound nbt = new NbtCompound();
        original.writeNbt(nbt);

        CompanionEntity loaded = ModEntities.COMPANION.create(context.getWorld());
        loaded.readNbt(nbt);
        context.assertEquals(loaded.getPersonality(), CompanionPersonality.BOLD,
                "Personality must survive a reload");
        original.discard();
        loaded.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void featureCatalogueSearchMatchesVietnameseAndEnglish(TestContext context) {
        context.assertEquals(CompanionFeature.all().size(), 24,
                "The extra feature catalogue must list every entry");
        context.assertTrue(CompanionFeature.search("cất tài nguyên").stream()
                        .anyMatch(feature -> feature.id().equals("deposit")),
                "Search must find the resource deposit order");

        context.assertTrue(CompanionFeature.search("hoa").stream()
                        .anyMatch(feature -> feature.id().equals("find_flower")),
                "Search must be accent-insensitive for hoa");
        context.assertTrue(CompanionFeature.search("obsidian").stream()
                        .anyMatch(feature -> feature.id().equals("mine_obsidian")),
                "Search must find the obsidian order");
        context.assertTrue(CompanionFeature.search("pvp").stream()
                        .anyMatch(feature -> feature.id().equals("pvp")),
                "Search must find the pvp order");
        context.assertTrue(CompanionFeature.search("obs").stream()
                        .anyMatch(feature -> feature.id().equals("mine_obsidian")),
                "Partial words must narrow the list while typing");
        context.assertTrue(CompanionFeature.search("far").stream()
                        .anyMatch(feature -> feature.id().equals("farm")),
                "Typing the start of a command must match it");
        context.assertTrue(CompanionFeature.search("tro", feature ->
                        feature.id().equals("farm") ? "Trồng trọt" : "").stream()
                        .anyMatch(feature -> feature.id().equals("farm")),
                "Search must match the translated label too");
        context.assertTrue(CompanionFeature.search("không có gì").isEmpty(),
                "Unknown searches return nothing");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void wearsBestArmorAndSwapsUpgrades(TestContext context) {
        CompanionEntity companion = ModEntities.COMPANION.create(context.getWorld());
        companion.addToInventory(new ItemStack(Items.LEATHER_HELMET));
        companion.addToInventory(new ItemStack(Items.IRON_HELMET));
        companion.addToInventory(new ItemStack(Items.DIAMOND_CHESTPLATE));
        companion.addToInventory(new ItemStack(Items.CHAINMAIL_LEGGINGS));
        companion.addToInventory(new ItemStack(Items.GOLDEN_BOOTS));
        companion.addToInventory(new ItemStack(Items.DIAMOND_BOOTS));

        context.assertTrue(companion.equipBestArmor(), "Armor in the pack must be worn");
        context.assertTrue(companion.getEquippedStack(EquipmentSlot.HEAD).isOf(Items.IRON_HELMET),
                "Iron must beat leather for the helmet slot");
        context.assertTrue(companion.getEquippedStack(EquipmentSlot.CHEST)
                        .isOf(Items.DIAMOND_CHESTPLATE), "The only chestplate must be worn");
        context.assertTrue(companion.getEquippedStack(EquipmentSlot.LEGS)
                        .isOf(Items.CHAINMAIL_LEGGINGS), "The only leggings must be worn");
        context.assertTrue(companion.getEquippedStack(EquipmentSlot.FEET)
                        .isOf(Items.DIAMOND_BOOTS), "Diamond must beat golden for boots");
        context.assertEquals(count(companion.getCompanionInventory(), Items.IRON_HELMET), 0,
                "A worn piece leaves the inventory");

        companion.addToInventory(new ItemStack(Items.NETHERITE_HELMET));
        context.assertTrue(companion.equipBestArmor(),
                "A stronger piece must replace the current helmet");
        context.assertTrue(companion.getEquippedStack(EquipmentSlot.HEAD)
                .isOf(Items.NETHERITE_HELMET), "Netherite must win the helmet slot");
        context.assertEquals(count(companion.getCompanionInventory(), Items.IRON_HELMET), 1,
                "The replaced helmet must return to the pack");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 120)
    public void gearCheckWearsArmorWithoutAnOrder(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5800, 160, 5800);
        setRegionForced(world, base, 8, true);
        loadRegion(world, base, 8);
        world.setBlockState(base.down(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setMode(CompanionMode.STAY);
        companion.addToInventory(new ItemStack(Items.IRON_HELMET));
        companion.addToInventory(new ItemStack(Items.IRON_CHESTPLATE));
        companion.addToInventory(new ItemStack(Items.IRON_LEGGINGS));
        companion.addToInventory(new ItemStack(Items.IRON_BOOTS));

        context.waitAndRun(100, () -> {
            for (EquipmentSlot slot : new EquipmentSlot[] {
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                context.assertTrue(companion.getEquippedStack(slot).getItem() instanceof
                                net.minecraft.item.ArmorItem,
                        "The automatic gear check must fill " + slot + " on its own");
            }
            companion.discard();
            setRegionForced(world, base, 8, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void woundedCompanionRetreatsEatsHealsThenFightsAgain(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(5900, 160, 5900);
        setRegionForced(world, base, 24, true);
        loadRegion(world, base, 24);
        for (int x = -18; x <= 18; x++) {
            for (int z = -6; z <= 6; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = 0; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofBottomCenter(base.add(-16, 0, 0)));
        world.spawnEntity(owner);
        PlayerEntity threat = context.createMockPlayer(GameMode.SURVIVAL);
        threat.setPosition(Vec3d.ofBottomCenter(base.add(5, 0, 0)));
        world.spawnEntity(threat);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FIGHT);
        companion.addToInventory(new ItemStack(Items.BREAD, 12));
        companion.setHealth(6.0F);
        companion.setTarget(threat);

        context.waitAndRun(60, () -> {
            context.assertTrue(companion.isFleeing(),
                    "A companion at 6 health must fall back, state=" + companion.getState());
            context.assertTrue(companion.squaredDistanceTo(threat) > 36.0,
                    "It must actually put distance between itself and the fight, distance="
                            + Math.sqrt(companion.squaredDistanceTo(threat)));
        });
        context.waitAndRun(440, () -> {
            context.assertTrue(companion.getHealth() >= 14.0F,
                    "Eating must restore health, health=" + companion.getHealth());
            context.assertTrue(count(companion.getCompanionInventory(), Items.BREAD) < 12,
                    "At least one bread must be eaten while recovering");
            context.assertTrue(companion.getTarget() == threat || !threat.isAlive(),
                    "It must resume the interrupted fight after healing, target="
                            + companion.getTarget() + " threatAlive=" + threat.isAlive());
            companion.discard();
            threat.discard();
            owner.discard();
            setRegionForced(world, base, 24, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bulkOrdersReachEveryOwnedCompanion(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6000, 160, 6000);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);
        PlayerEntity stranger = context.createMockPlayer(GameMode.SURVIVAL);
        stranger.setPosition(Vec3d.ofCenter(base.add(0, 0, 4)));
        world.spawnEntity(stranger);

        List<CompanionEntity> team = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            CompanionEntity companion = spawnCompanion(world,
                    Vec3d.ofCenter(base.add(2 + index, 0, 0)));
            companion.setOwner(owner);
            team.add(companion);
        }
        CompanionEntity foreign = spawnCompanion(world, Vec3d.ofCenter(base.add(-2, 0, 0)));
        foreign.setOwner(stranger);
        foreign.setMode(CompanionMode.FIGHT);

        context.waitAndRun(50, () -> {
            int count = CompanionGroupOrders.applyBulk(world, owner, CompanionGroupOrders.FOLLOW);
            context.assertEquals(count, 3, "Bulk follow must reach all three companions");
            for (CompanionEntity companion : team) {
                context.assertEquals(companion.getMode(), CompanionMode.FOLLOW,
                        "Every owned companion must follow");
            }
            context.assertEquals(foreign.getMode(), CompanionMode.FIGHT,
                    "A stranger's companion must never receive the order");

            CompanionGroupOrders.applyBulk(world, owner, CompanionGroupOrders.STAY);
            for (CompanionEntity companion : team) {
                context.assertEquals(companion.getMode(), CompanionMode.STAY,
                        "Every owned companion must hold still");
            }
            context.assertEquals(CompanionGroupOrders.owned(world, owner).size(), 3,
                    "The roster must list exactly the owned companions");

            context.assertEquals(CompanionGroupOrders.applyBulk(world, stranger,
                    CompanionGroupOrders.LINE), 1,
                    "The stranger only commands their own companion");

            team.forEach(CompanionEntity::discard);
            foreign.discard();
            owner.discard();
            stranger.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void lineUpRowsCompanionsInFrontAndFacesOwner(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6100, 160, 6100);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        owner.setYaw(0.0F);
        world.spawnEntity(owner);

        List<CompanionEntity> team = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            CompanionEntity companion = spawnCompanion(world,
                    Vec3d.ofCenter(base.add(-4 + index * 2, 0, -3)));
            companion.setOwner(owner);
            team.add(companion);
        }

        context.waitAndRun(20, () -> {
            int count = CompanionGroupOrders.applyBulk(world, owner, CompanionGroupOrders.LINE);
            context.assertEquals(count, 3, "Line-up must move every companion");
            for (CompanionEntity companion : team) {
                context.assertEquals(companion.getMode(), CompanionMode.STAY,
                        "A companion in the line keeps its position");
                double distance = Math.sqrt(companion.squaredDistanceTo(owner));
                context.assertTrue(distance >= 2.5 && distance <= 4.5,
                        "Line slots sit a few blocks away, distance=" + distance);
                context.assertTrue(companion.getZ() > owner.getZ() + 2.0,
                        "Line slots must be in front of the owner, z=" + companion.getZ());
                float expectedYaw = (float) Math.toDegrees(Math.atan2(
                        -(owner.getX() - companion.getX()),
                        owner.getZ() - companion.getZ()));
                float delta = MathHelper.wrapDegrees(companion.getYaw() - expectedYaw);
                context.assertTrue(Math.abs(delta) <= 5.0F,
                        "Companions must face the owner, yaw delta=" + delta);
            }
            List<Double> xs = team.stream().map(CompanionEntity::getX).sorted().toList();
            context.assertTrue(xs.get(1) - xs.get(0) >= 1.5 && xs.get(2) - xs.get(1) >= 1.5,
                    "Line slots must be spaced shoulder to shoulder, xs=" + xs);
            double rowZ = team.get(0).getZ();
            for (CompanionEntity companion : team) {
                context.assertTrue(Math.abs(companion.getZ() - rowZ) < 0.2,
                        "Every companion in the line shares the same row");
            }

            team.forEach(CompanionEntity::discard);
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void holdStillOrderStopsIdleWandering(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6400, 160, 6400);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base.add(0, 0, -6)));
        world.spawnEntity(owner);

        CompanionEntity companion = spawnCompanion(world, Vec3d.ofCenter(base));
        companion.setOwner(owner);
        companion.setMode(CompanionMode.STAY);
        Vec3d start = companion.getPos();
        CompanionWanderGoal wander = new CompanionWanderGoal(companion, 0.8);
        context.assertFalse(wander.canStart(),
                "The idle stroll must be vetoed while the order is to hold still");

        // The vanilla stroll would have fired by now; a held companion must not budge.
        context.waitAndRun(220, () -> {
            double drift = Math.sqrt(Math.pow(companion.getX() - start.x, 2.0)
                    + Math.pow(companion.getZ() - start.z, 2.0));
            context.assertTrue(drift < 0.35,
                    "A companion told to hold still must not wander, drift=" + drift);
            context.assertEquals(companion.getMode(), CompanionMode.STAY,
                    "Hold still must stay the active order");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void spreadFormsAnEvenRingAroundOwner(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6200, 160, 6200);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        owner.setYaw(0.0F);
        world.spawnEntity(owner);

        List<CompanionEntity> team = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            CompanionEntity companion = spawnCompanion(world,
                    Vec3d.ofCenter(base.add(1, 0, 1 + index)));
            companion.setOwner(owner);
            team.add(companion);
        }

        // Allow freshly forced chunk tickets to register all entity sections.
        context.waitAndRun(50, () -> {
            int count = CompanionGroupOrders.applyBulk(world, owner, CompanionGroupOrders.SPREAD);
            context.assertEquals(count, 3, "Spread must move every companion");
            for (CompanionEntity companion : team) {
                context.assertEquals(companion.getMode(), CompanionMode.STAY,
                        "A companion on the ring keeps its position");
                double distance = Math.sqrt(companion.squaredDistanceTo(owner));
                context.assertTrue(distance >= 3.2 && distance <= 5.8,
                        "Ring slots orbit the owner, distance=" + distance);
            }
            for (int first = 0; first < team.size(); first++) {
                for (int second = first + 1; second < team.size(); second++) {
                    double gap = Math.sqrt(team.get(first).squaredDistanceTo(team.get(second)));
                    context.assertTrue(gap >= 6.0,
                            "Companions on the ring must not overlap, gap=" + gap);
                }
            }

            team.forEach(CompanionEntity::discard);
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void ownedRosterCarriesNamesJobsAndVitals(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6300, 160, 6300);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);

        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(Vec3d.ofCenter(base));
        world.spawnEntity(owner);

        CompanionEntity linh = spawnCompanion(world, Vec3d.ofCenter(base.add(2, 0, 0)));
        linh.setOwner(owner);
        linh.setCompanionName("Alice");
        linh.setMode(CompanionMode.FARM);
        linh.setTask(CompanionTask.GUARD);
        linh.setHunger(9);
        linh.setHealth(15.0F);
        linh.setLanguage(CompanionLanguage.EN);

        CompanionEntity bao = spawnCompanion(world, Vec3d.ofCenter(base.add(6, 0, 0)));
        bao.setOwner(owner);
        bao.setCompanionName("Bao");
        bao.setMode(CompanionMode.MINE_STONE);
        bao.setHunger(17);

        // Newly forced chunks join the entity manager's tracking sections only
        // once the ticket takes effect, which can lag a few ticks; poll instead
        // of asserting at a fixed tick so the roster read is not racy.
        boolean[] verified = {false};
        for (int checkAt : new int[]{5, 10, 20, 30, 45, 60}) {
            context.waitAndRun(checkAt, () -> {
                if (verified[0]) {
                    return;
                }
                List<CompanionEntity> roster = CompanionGroupOrders.owned(world, owner);
                List<CompanionEntity> nearby = world.getEntitiesByClass(CompanionEntity.class,
                        net.minecraft.util.math.Box.of(owner.getPos(), 64.0, 64.0, 64.0),
                        entity -> true);
                if (roster.size() != 2 && checkAt < 60) {
                    return;
                }
                verified[0] = true;
                context.assertEquals(roster.size(), 2,
                        "The roster must contain both companions, found=" + roster.size()
                                + " nearby=" + nearby.size()
                                + " linhAlive=" + linh.isAlive()
                                + " linhRemoved=" + linh.isRemoved()
                                + " baoAlive=" + bao.isAlive()
                                + " baoRemoved=" + bao.isRemoved()
                                + " sameWorld=" + (linh.getWorld() == world)
                                + " ownsAlice=" + linh.isOwner(owner)
                                + " byId=" + (world.getEntityById(linh.getId()) != null)
                                + " linhPos=" + linh.getPos() + " ownerPos=" + owner.getPos()
                                + " linhDist=" + Math.sqrt(linh.squaredDistanceTo(owner))
                                + " baoDist=" + Math.sqrt(bao.squaredDistanceTo(owner)));
                context.assertEquals(roster.get(0), linh,
                        "The nearest companion must be listed first");
                context.assertEquals(roster.get(0).getCompanionName(), "Alice",
                        "The roster must carry the custom name");
                context.assertEquals(roster.get(0).getMode(), CompanionMode.FARM,
                        "The roster must carry the current order");
                context.assertEquals(roster.get(0).getTask(), CompanionTask.GUARD,
                        "The roster must carry the current job");
                context.assertEquals(Math.round(roster.get(0).getHealth()), 15,
                        "The roster must carry the health shown in the GUI");
                context.assertEquals(roster.get(0).getHunger(), 9,
                        "The roster must carry hunger");
                context.assertEquals(roster.get(1).getCompanionName(), "Bao",
                        "The second row must keep its own name");
                context.assertEquals(roster.get(1).getTask(), CompanionTask.NONE,
                        "A companion without a job reports None");

                linh.discard();
                bao.discard();
                owner.discard();
                setRegionForced(world, base, 12, false);
                context.complete();
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void dirtWallIsMinedWithShovel(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7000, 160, 7000);
        flatArea(world, base, 6);
        BlockPos wall = base.east();
        world.setBlockState(wall, Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(wall.up(), Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.addToInventory(new ItemStack(Items.WOODEN_SHOVEL));

        for (int tick = 0; tick < 120 && companion.blockingBlockAhead(Direction.EAST) != null;
                tick++) {
            companion.minePathBlock(Direction.EAST);
        }
        context.assertTrue(world.getBlockState(wall).isAir(),
                "The blocking dirt at feet height must be dug away");
        context.assertTrue(world.getBlockState(wall.up()).isAir(),
                "The blocking dirt at head height must be dug away");
        context.assertTrue(companion.getToolTier(ToolKind.SHOVEL) >= 0,
                "Digging dirt must equip the shovel, tier="
                        + companion.getToolTier(ToolKind.SHOVEL));
        context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) >= 2,
                "Dirt drops must be collected, got "
                        + count(companion.getCompanionInventory(), Items.DIRT));
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stoneWallCannotBeDugWithOnlyAShovel(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7050, 160, 7050);
        flatArea(world, base, 6);
        BlockPos wall = base.east();
        world.setBlockState(wall, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(wall.up(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        // No wood, cobblestone, iron or diamonds, so no pickaxe can be made.
        companion.addToInventory(new ItemStack(Items.WOODEN_SHOVEL));

        for (int tick = 0; tick < 100; tick++) {
            context.assertEquals(companion.minePathBlock(Direction.EAST),
                    CompanionEntity.PathMineResult.BLOCKED,
                    "A shovel must never be used to mine stone");
        }
        context.assertTrue(world.getBlockState(wall).isOf(Blocks.STONE),
                "Stone must stay intact without a pickaxe");
        context.assertTrue(world.getBlockState(wall.up()).isOf(Blocks.STONE),
                "The head block of stone must stay intact as well");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void diamondWallNeedsIronPickaxeTier(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7100, 160, 7100);
        flatArea(world, base, 6);
        BlockPos wall = base.east();
        world.setBlockState(wall, Blocks.DIAMOND_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(wall.up(), Blocks.DIAMOND_ORE.getDefaultState(), Block.NOTIFY_ALL);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE_PICKAXE));

        for (int tick = 0; tick < 100; tick++) {
            context.assertEquals(companion.minePathBlock(Direction.EAST),
                    CompanionEntity.PathMineResult.BLOCKED,
                    "A stone pickaxe is below diamond ore's required tier");
        }
        context.assertTrue(world.getBlockState(wall).isOf(Blocks.DIAMOND_ORE),
                "Wrong-tier pickaxe must not harvest diamond ore");
        companion.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 240)
    public void enclosedCompanionTunnelsThroughDirtToOwner(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7150, 160, 7150);
        setRegionForced(world, base, 8, true);
        flatArea(world, base, 8);
        // A sealed one-wide corridor with a dirt wall across it: the companion
        // cannot walk around, but it is not stuck in a pit either.
        for (int x = -1; x <= 6; x++) {
            for (int y = 0; y <= 1; y++) {
                world.setBlockState(base.add(x, y, -1), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, y, 1), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        for (int z = -1; z <= 1; z++) {
            for (int y = 0; y <= 1; y++) {
                world.setBlockState(base.add(-1, y, z), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(6, y, z), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        world.setBlockState(base.east(2), Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base.east(2).up(), Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(4).toBottomCenterPos());
        world.spawnEntity(owner);
        // Stand right at the wall: the corridor is sealed, so the only way
        // forward is to dig through it.
        CompanionEntity companion = spawnCompanion(world, base.east(1).toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.IRON_SHOVEL));

        BlockPos wall = base.east(2);
        context.waitAndRun(160, () -> {
            context.assertTrue(world.getBlockState(wall).isAir(),
                    "The companion must dig through the wall at feet height");
            context.assertTrue(world.getBlockState(wall.up()).isAir(),
                    "The companion must dig through the wall at head height");
            context.assertTrue(companion.getToolTier(ToolKind.SHOVEL) >= 0,
                    "Tunnelling through dirt must use the shovel");
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) >= 2,
                    "Dug dirt must be collected, got "
                            + count(companion.getCompanionInventory(), Items.DIRT));
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 8, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 240)
    public void tunnelsThroughWideCorridorWallToReachOwner(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(6600, 160, 6600);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);
        // A five-wide stone corridor with a full-width dirt wall across it and
        // both ends capped, mirroring the visual QA break-through scene. The
        // wall is wide enough that no single-column detour exists.
        for (int x = 0; x <= 16; x++) {
            for (int z = -2; z <= 2; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = 0; y <= 4; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
                if (Math.abs(z) == 2) {
                    for (int y = 0; y <= 2; y++) {
                        world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                                Block.NOTIFY_ALL);
                    }
                }
            }
        }
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 2; y++) {
                world.setBlockState(base.add(6, y, z), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(0, y, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(16, y, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.add(12, 0, 0).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.add(2, 0, 0).toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.WOODEN_SHOVEL));

        context.waitAndRun(200, () -> {
            for (int y = 0; y <= 1; y++) {
                context.assertTrue(world.getBlockState(base.add(6, y, 0)).isAir(),
                        "The companion must open a player-sized hole in the wide wall, y=" + y);
            }
            context.assertTrue(companion.getX() > base.getX() + 6.5,
                    "The companion must walk through its tunnel, x=" + companion.getX()
                            + " state=" + companion.getState()
                            + " target=" + companion.getTarget()
                            + " hand=" + companion.getMainHandStack());
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 12, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 340)
    public void escapesTwoBlockPitByPillaring(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7200, 160, 7200);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        // A one-wide pit dug two blocks into a stone plateau.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 0 && z == 0) {
                    continue;
                }
                world.setBlockState(base.add(x, 0, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(2).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        // Stone needs a pickaxe it does not have, so the only way out is to
        // place these dirt blocks under its own feet and tower out.
        companion.addToInventory(new ItemStack(Items.DIRT, 8));

        context.waitAndRun(240, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 2,
                    "The companion must climb out of the two-block pit, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) < 8,
                    "Pillaring out must place at least one block");
            context.assertFalse(companion.isTrappedInPit(),
                    "The companion must no longer be trapped after climbing out");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 360)
    public void escapesTwoBlockPitByDiggingAStep(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7250, 160, 7250);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 0 && z == 0) {
                    continue;
                }
                world.setBlockState(base.add(x, 0, z), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.DIRT.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(2).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        // No building blocks: it has to dig the head-height block in front,
        // step up onto the wall and repeat until it reaches the surface.
        companion.addToInventory(new ItemStack(Items.IRON_SHOVEL));

        context.waitAndRun(260, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 2,
                    "The companion must dig its way out of the pit, y="
                            + companion.getBlockY());
            context.assertTrue(world.getBlockState(base.east().up()).isAir(),
                    "Digging out must remove the head-height block it steps over");
            context.assertTrue(companion.getToolTier(ToolKind.SHOVEL) >= 0,
                    "Digging the dirt step must use the shovel");
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) >= 1,
                    "The dug dirt must be collected");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void escapesDeepPitAfterFallingByPillaring(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7400, 160, 7400);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        // A one-wide shaft four blocks deep, the kind dug while mining.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 0 && z == 0) {
                    continue;
                }
                for (int y = 0; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(4).toBottomCenterPos());
        world.spawnEntity(owner);
        // Drop it in from above so the test covers a real fall, not a teleport.
        CompanionEntity companion = spawnCompanion(world, base.up(6).toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.DIRT, 8));

        context.waitAndRun(220, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 4,
                    "The companion must tower out of the four-block shaft, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) < 8,
                    "Escaping a deep shaft must place blocks under its feet");
            context.assertFalse(companion.isTrappedInPit(),
                    "The companion must no longer be trapped after climbing out");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void escapesWidePitByPillaring(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7450, 160, 7450);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        // A two-by-two hole three blocks deep: the companion only has walls on
        // two sides, but is still stuck below a rim too high to step onto.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x >= 0 && x <= 1 && z >= 0 && z <= 1) {
                    continue;
                }
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(3).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.DIRT, 8));

        context.waitAndRun(220, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 3,
                    "The companion must climb out of the wide pit, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) < 8,
                    "Climbing out of a wide pit must place blocks");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 440)
    public void escapesWidePitWhileStandingStill(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7520, 160, 7520);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        // The same two-by-two, three-deep hole as the visual QA scene. STAY
        // forbids wandering but must never be read as permission to stay
        // trapped: the owner is waiting on the rim above.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x >= 0 && x <= 1 && z >= 0 && z <= 1) {
                    continue;
                }
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(3).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.STAY);
        companion.addToInventory(new ItemStack(Items.SAND, 8));

        context.waitAndRun(340, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 3,
                    "STAY must still climb out of the wide pit, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.SAND) < 8,
                    "Pillaring out while standing still must place blocks");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 260)
    public void escapesPitBelowZeroHeight(TestContext context) {
        ServerWorld world = context.getWorld();
        // Deepslate layers are below Y=0, where a rim scan that used -1 as its
        // "no rim" marker would throw away every real rim.
        BlockPos base = new BlockPos(7500, -40, 7500);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 0 && z == 0) {
                    continue;
                }
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(3).up(3).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.DIRT, 8));

        context.assertTrue(base.getY() < 0, "The scenario must sit below Y=0");
        context.waitAndRun(220, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 3,
                    "The companion must climb out of a pit below Y=0, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) < 8,
                    "Escaping a pit below Y=0 must place blocks");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 440)
    public void climbsOntoTheBankFromDeepWater(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7300, 160, 7300);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        // A three-by-three pool two blocks deep, ringed by a bank whose top is
        // flush with the water surface.
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                world.setBlockState(base.add(x, 0, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
                    continue;
                }
                world.setBlockState(base.add(x, 0, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(2).up(2).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);

        context.waitAndRun(340, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 2,
                    "The companion must climb onto the bank, y=" + companion.getBlockY());
            context.assertFalse(companion.isTouchingWater(),
                    "The companion must end up out of the water");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 320)
    public void placesBlocksToClimbATallWaterBank(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(7350, 160, 7350);
        setRegionForced(world, base, 10, true);
        flatArea(world, base, 8);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                world.setBlockState(base.add(x, 0, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.setBlockState(base.add(x, 1, z), Blocks.WATER.getDefaultState(),
                        Block.NOTIFY_ALL);
            }
        }
        // The bank rises two blocks above the water surface: too high to jump.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
                    continue;
                }
                for (int y = 0; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.STONE.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.east(2).up(4).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity companion = spawnCompanion(world, base.toBottomCenterPos());
        companion.setOwner(owner);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.DIRT, 6));

        context.waitAndRun(280, () -> {
            context.assertTrue(companion.getBlockY() >= base.getY() + 4,
                    "The companion must build its way up the tall bank, y="
                            + companion.getBlockY());
            context.assertTrue(count(companion.getCompanionInventory(), Items.DIRT) < 6,
                    "Climbing the tall bank must spend placed blocks");
            companion.discard();
            owner.discard();
            setRegionForced(world, base, 10, false);
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void twelveCompanionsFormAlignedRowsOfFive(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(8600, 160, 8600);
        setRegionForced(world, base, 16, true);
        flatArea(world, base, 14);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.toBottomCenterPos());
        world.spawnEntity(owner);
        List<CompanionEntity> team = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            CompanionEntity npc = spawnCompanion(world, base.add(i - 6, 0, -4).toBottomCenterPos());
            npc.setOwner(owner);
            team.add(npc);
        }
        context.waitAndRun(50, () -> {
            world.setBlockState(base.add(3, -1, 3), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            team.get(0).addToInventory(new ItemStack(Items.DIRT));
            context.assertTrue(team.get(0).pillarStep(), "Start a real pending pillar before regrouping");
            for (float yaw : new float[]{0.0F, 90.0F}) {
                owner.setYaw(yaw);
                CompanionGroupOrders.lineUp(world, team, owner);
                for (int i = 0; i < team.size(); i++) {
                    CompanionEntity npc = team.get(i);
                    context.assertTrue(!npc.isPerformingPhysicalAction(),
                            "Regrouping must cancel the previous movement");
                    context.assertEquals(npc.getMode(), CompanionMode.STAY, "Formation must hold");
                    for (int j = i + 1; j < team.size(); j++) {
                        CompanionEntity other = team.get(j);
                        double rowDelta = yaw == 0 ? npc.getZ() - other.getZ()
                                : npc.getX() - other.getX();
                        context.assertTrue(Math.abs(rowDelta) < 0.01,
                                "All companions must form a single aligned horizontal row at yaw " + yaw);
                        context.assertTrue(npc.squaredDistanceTo(other) >= 0.99,
                                "No formation slots may overlap");
                    }
                }
            }
            CompanionGroupOrders.applyBulk(world, owner, CompanionGroupOrders.RECALL);
            team.forEach(npc -> context.assertEquals(npc.getMode(), CompanionMode.FOLLOW,
                    "Recall must cancel work and resume following"));
            team.forEach(CompanionEntity::discard);
            owner.discard();
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void seekBlockListEquipsCorrectToolsForWoodDirtAndOres(TestContext context) {
        ServerWorld world = context.getWorld();
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        CompanionEntity npc = ModEntities.COMPANION.create(world);
        npc.setOwner(owner);
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 4));
        npc.addToInventory(new ItemStack(Items.COBBLESTONE, 6));
        npc.addToInventory(new ItemStack(Items.IRON_INGOT, 6));

        context.assertTrue(!com.example.companion.entity.CompanionSeekBlocks.all().isEmpty(),
                "Seekable block list under Orders must not be empty");

        CompanionConversation.handle(npc, owner, "seek_block:oak_log");
        context.assertEquals(npc.getTask(), CompanionTask.SEEK, "seek_block:oak_log must start SEEK task");
        context.assertEquals(npc.getSeekBlock(), Blocks.OAK_LOG, "Seek target must be oak_log");
        context.assertTrue(npc.getToolTier(ToolKind.AXE) >= 0,
                "Seeking logs must automatically craft/equip an axe, held=" + npc.getMainHandStack());

        CompanionConversation.handle(npc, owner, "seek_block:sand");
        context.assertEquals(npc.getSeekBlock(), Blocks.SAND, "Seek target must switch to sand");
        context.assertTrue(npc.getToolTier(ToolKind.SHOVEL) >= 0,
                "Seeking sand/dirt must automatically craft/equip a shovel, held=" + npc.getMainHandStack());

        CompanionConversation.handle(npc, owner, "seek_block:diamond_ore");
        context.assertEquals(npc.getSeekBlock(), Blocks.DIAMOND_ORE, "Seek target must switch to diamond_ore");
        context.assertTrue(npc.getToolTier(ToolKind.PICKAXE) >= 2,
                "Seeking diamond ore must automatically craft/equip at least an iron pickaxe, held="
                        + npc.getMainHandStack());

        npc.discard();
        owner.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1400)
    public void woodcutterClearsTallTreeBranchesAndItsPillar(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(8700, 160, 8700);
        setRegionForced(world, base, 16, true);
        flatArea(world, base, 12);
        List<BlockPos> logs = new ArrayList<>();
        for (int y = 0; y < 13; y++) {
            BlockPos pos = base.add(2, y, 0);
            world.setBlockState(pos, Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
            logs.add(pos);
        }
        BlockPos branch = base.add(3, 12, 1);
        world.setBlockState(branch, Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
        logs.add(branch);
        world.setBlockState(base.up(3), Blocks.OAK_LEAVES.getDefaultState()
                .with(net.minecraft.block.LeavesBlock.PERSISTENT, true), Block.NOTIFY_ALL);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.west(4).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity npc = spawnCompanion(world, base.toBottomCenterPos());
        npc.setOwner(owner);
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        npc.setMode(CompanionMode.WOODCUT);
        context.waitAndRun(1250, () -> {
            for (BlockPos pos : logs) {
                context.assertTrue(world.getBlockState(pos).isAir(),
                        "Every trunk and diagonal branch must be chopped: " + pos
                                + "; npc=" + npc.getPos());
            }
            context.assertTrue(npc.getY() < base.getY() + 0.5,
                    "The woodcutter must return to ground after chopping");
            context.assertTrue(!npc.hasScaffold(), "Temporary pillars must be collected");
            context.assertTrue(count(npc.getCompanionInventory(), Items.OAK_LOG) > 2,
                    "Chopping must continue beyond the first two logs");
            npc.discard();
            owner.discard();
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1100)
    public void miningOrderKeepsBreakingAndDescendsSeveralSteps(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(8800, 160, 8800);
        setRegionForced(world, base, 24, true);
        flatArea(world, base, 22);
        for (BlockPos pos : BlockPos.iterate(base.add(-20, -20, -20), base.add(20, -1, 20))) {
            world.setBlockState(pos, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        }
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.add(-3, 60, 0).toBottomCenterPos());
        owner.setNoGravity(true);
        world.spawnEntity(owner);
        CompanionEntity npc = spawnCompanion(world, base.toBottomCenterPos());
        npc.setOwner(owner);
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        npc.setMode(CompanionMode.MINE_STONE);
        context.waitAndRun(950, () -> {
            context.assertTrue(npc.squaredDistanceTo(owner) > 40.0 * 40.0,
                    "Deep mining must keep running beyond the old 40-block leash");
            context.assertTrue(npc.getBlockY() <= base.getY() - 5,
                    "An actual mining order must descend at least five steps, npc=" + npc.getPos());
            context.assertTrue(count(npc.getCompanionInventory(), Items.COBBLESTONE) >= 10,
                    "The miner must finish timed breaks and collect rock");
            context.assertEquals(npc.getMode(), CompanionMode.MINE_STONE,
                    "The mining order must remain active");
            npc.discard();
            owner.discard();
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 350)
    public void minerFinishesEveryBlockOfAnOreVein(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(8900, 160, 8900);
        setRegionForced(world, base, 16, true);
        flatArea(world, base, 12);
        List<BlockPos> ores = List.of(base.east(2), base.east(3), base.east(3).up());
        ores.forEach(pos -> world.setBlockState(pos, Blocks.IRON_ORE.getDefaultState(), Block.NOTIFY_ALL));
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.west(3).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity npc = spawnCompanion(world, base.toBottomCenterPos());
        npc.setOwner(owner);
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        npc.setMode(CompanionMode.MINE_IRON);
        context.waitAndRun(280, () -> {
            ores.forEach(pos -> context.assertTrue(world.getBlockState(pos).isAir(),
                    "The same ore target must be retained until broken: " + pos));
            context.assertTrue(count(npc.getCompanionInventory(), Items.RAW_IRON) >= 3,
                    "All ore drops must reach the inventory");
            npc.discard();
            owner.discard();
            context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void smartFoodPrefersSafeFoodOverRottenFlesh(TestContext context) {
        CompanionEntity npc = spawnCompanion(context.getWorld(), Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(2, 2, 2))));
        npc.setHunger(6);
        npc.addToInventory(new ItemStack(Items.ROTTEN_FLESH, 4));
        npc.addToInventory(new ItemStack(Items.APPLE, 2));
        context.assertTrue(npc.eatBestFood(), "Companion should eat safe food");
        context.assertEquals(count(npc.getCompanionInventory(), Items.APPLE), 1,
                "Apple (safe, 4 nutrition) must be preferred over rotten flesh (toxic, 4 nutrition)");
        context.assertEquals(count(npc.getCompanionInventory(), Items.ROTTEN_FLESH), 4,
                "Rotten flesh must not be eaten while safe food exists");
        npc.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void smartCombatUpgradesSwordAndEquipsShield(TestContext context) {
        CompanionEntity npc = spawnCompanion(context.getWorld(), Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(2, 2, 2))));
        npc.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.WOODEN_SWORD));
        npc.addToInventory(new ItemStack(Items.DIAMOND_SWORD));
        npc.addToInventory(new ItemStack(Items.SHIELD));
        context.assertTrue(npc.ensureSword(), "ensureSword must succeed");
        context.assertTrue(npc.getMainHandStack().isOf(Items.DIAMOND_SWORD),
                "Stronger sword in inventory must replace weaker held sword");
        context.assertTrue(npc.equipShieldIfAvailable(), "Shield in inventory must equip to offhand");
        context.assertTrue(npc.getOffHandStack().isOf(Items.SHIELD),
                "Offhand must hold the shield");
        npc.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bridgePrefersNonFallingBlocksOverSand(TestContext context) {
        CompanionEntity npc = spawnCompanion(context.getWorld(), Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(2, 2, 2))));
        npc.addToInventory(new ItemStack(Items.SAND, 8));
        npc.addToInventory(new ItemStack(Items.COBBLESTONE, 4));
        ItemStack picked = npc.takeBuildingBlock(true);
        context.assertTrue(picked != null && picked.isOf(Items.COBBLESTONE),
                "Bridging must prefer solid cobblestone over gravity-affected sand");
        npc.discard();
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void fightModeDoesNotProvokeNeutralEnderman(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(9100, 160, 9100);
        setRegionForced(world, base, 12, true);
        flatArea(world, base, 10);
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(base.west(2).toBottomCenterPos());
        world.spawnEntity(owner);
        CompanionEntity npc = spawnCompanion(world, base.toBottomCenterPos());
        npc.setOwner(owner);
        npc.setMode(CompanionMode.FIGHT);
        var enderman = EntityType.ENDERMAN.create(world);
        enderman.refreshPositionAndAngles(base.getX() + 5.5, base.getY(), base.getZ() + 0.5, 0.0F, 0.0F);
        enderman.setAiDisabled(true);
        enderman.setPersistent();
        world.spawnEntity(enderman);
        context.waitAndRun(40, () -> {
            context.assertTrue(npc.getTarget() == null,
                    "Companion must not provoke an unprovoked neutral Enderman");
            enderman.discard();
            npc.discard();
            owner.discard();
            context.complete();
        });
    }

    private static CompanionEntity spawnCompanion(ServerWorld world, Vec3d position) {
        CompanionEntity companion = ModEntities.COMPANION.create(world);
        companion.refreshPositionAndAngles(position.x, position.y, position.z, 0.0F, 0.0F);
        if (!world.spawnEntity(companion)) {
            CompanionMod.LOGGER.warn("Could not add the test companion at {}", position);
        }
        return companion;
    }

    private static int count(SimpleInventory inventory, net.minecraft.item.Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isOf(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void flatArea(ServerWorld world, BlockPos base, int radius) {
        loadRegion(world, base, radius + 4);
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                world.setBlockState(base.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_ALL);
                for (int y = 0; y <= 3; y++) {
                    world.setBlockState(base.add(x, y, z), Blocks.AIR.getDefaultState(),
                            Block.NOTIFY_ALL);
                }
            }
        }
    }

    private static void loadRegion(ServerWorld world, BlockPos center, int radius) {
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                world.getChunk(x, z);
            }
        }
    }

    private static void setRegionForced(ServerWorld world, BlockPos center, int radius, boolean forced) {
        // Tests run concurrently in neighbouring coordinates, so releasing force
        // tickets at the end of one test would freeze another test's companions
        // mid-jump. The whole test world is discarded after the run instead.
        if (!forced) {
            return;
        }
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                world.setChunkForced(x, z, true);
            }
        }
    }
}
