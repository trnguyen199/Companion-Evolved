package com.example.companion;

import com.example.companion.entity.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

public final class CompanionFarmGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 450)
    public void autoKeepsItsAnchorAndReturnsFromTheHundredBlockBoundary(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(13100, 160, 13100);
        floor(world, base, 12);
        for (int x = 0; x <= 110; x++) {
            for (int z = -3; z <= 3; z++) {
                BlockPos pos = base.add(x, -1, z);
                world.getChunk(pos);
                world.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
                world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 3);
            }
        }
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        npc.setMode(CompanionMode.AUTO);
        context.assertTrue(npc.withinWorkArea(base.east(100)), "The boundary is 100 blocks");
        context.assertFalse(npc.withinWorkArea(base.east(101)), "Work outside the Auto radius is forbidden");
        BlockPos outside = base.add(101, 0, 2);
        world.setBlockState(outside, Blocks.OAK_LOG.getDefaultState(), 3);
        context.assertFalse(npc.harvestBlock(outside), "Auto may not harvest outside its area");
        npc.setFarmCenter(base.add(4, -1, 4));
        NbtCompound saved = new NbtCompound();
        npc.writeCustomDataToNbt(saved);
        CompanionEntity restored = ModEntities.COMPANION.create(world);
        restored.readCustomDataFromNbt(saved);
        context.assertEquals(restored.autonomy().anchor(), base, "The Auto anchor must survive reload");
        context.assertEquals(restored.getFarmCenter(), base.add(4, -1, 4), "The garden must survive reload");
        restored.discard();
        npc.setPosition(base.east(105).toBottomCenterPos());
        context.waitAndRun(250, () -> {
            context.assertTrue(npc.getX() < base.getX() + 94,
                    "A pushed NPC must walk back into its Auto area, position=" + npc.getPos());
            context.assertEquals(npc.getMode(), CompanionMode.AUTO, "Returning does not cancel Auto");
            context.assertEquals(npc.autonomy().anchor(), base, "Owner movement must not shift the anchor");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1300)
    public void farmerCraftsHoeAndBucketIrrigatesPlantsThenReplantsHarvest(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(13300, 160, 13300);
        floor(world, base, 22);
        BlockPos source = base.add(6, -1, 0);
        world.setBlockState(source, Blocks.WATER.getDefaultState(), 3);
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 8));
        npc.addToInventory(new ItemStack(Items.IRON_INGOT, 3));
        npc.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 32));
        npc.setMode(CompanionMode.FARM);
        final BlockPos[] harvest = {null};
        context.waitAndRun(950, () -> {
            BlockPos center = npc.getFarmCenter();
            context.assertTrue(center != null && world.getBlockState(center).isOf(Blocks.WATER),
                    "The crafted bucket must place actual irrigation water, npc=" + npc.getPos());
            context.assertEquals(count(npc.getCompanionInventory(), Items.IRON_INGOT), 0,
                    "A bucket consumes exactly three real ingots");
            context.assertTrue(count(npc.getCompanionInventory(), Items.BUCKET) >= 1,
                    "The empty bucket returns to the pack after irrigation");
            int farmland = 0;
            int crops = 0;
            for (BlockPos pos : BlockPos.iterate(center.add(-2, 0, -2), center.add(2, 0, 2))) {
                if (world.getBlockState(pos).isOf(Blocks.FARMLAND)) { farmland++; }
                if (world.getBlockState(pos.up()).isOf(Blocks.WHEAT)) { crops++; harvest[0] = pos.up().toImmutable(); }
            }
            context.assertTrue(farmland >= 12 && crops >= 8,
                    "The farmer must till and sow a real garden, soil=" + farmland + " crops=" + crops);
            world.setBlockState(harvest[0], Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7), 3);
        });
        context.waitAndRun(1150, () -> {
            context.assertTrue(count(npc.getCompanionInventory(), Items.WHEAT) >= 1,
                    "Mature crops must be harvested into the pack");
            context.assertTrue(world.getBlockState(harvest[0]).isOf(Blocks.WHEAT)
                            && world.getBlockState(harvest[0]).get(CropBlock.AGE) < 7,
                    "The harvested tile must be replanted");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 2300)
    public void farmerReallySmeltsRawIronBeforeCraftingWaterBucket(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(13500, 160, 13500);
        floor(world, base, 22);
        world.setBlockState(base.add(5, -1, 0), Blocks.WATER.getDefaultState(), 3);
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 12));
        npc.addToInventory(new ItemStack(Items.RAW_IRON, 3));
        npc.addToInventory(new ItemStack(Items.COBBLESTONE, 10));
        npc.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 16));
        npc.setMode(CompanionMode.FARM);
        context.waitAndRun(1950, () -> {
            context.assertTrue(npc.getFarmFurnace() != null
                            && world.getBlockState(npc.getFarmFurnace()).isOf(Blocks.FURNACE),
                    "The farmer must craft and place its own furnace");
            context.assertEquals(npc.getFarmSmeltCredit(), 0, "All three own smelt outputs must be collected");
            context.assertTrue(npc.getFarmCenter() != null
                            && world.getBlockState(npc.getFarmCenter()).isOf(Blocks.WATER),
                    "Raw iron must become ingots, then a bucket and real irrigation; npc=" + npc.getPos());
            context.assertEquals(count(npc.getCompanionInventory(), Items.RAW_IRON), 0,
                    "Raw iron must really be consumed");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 360)
    public void farmerAsksBeforeTakingSeedsFromADiscoveredPlayerChest(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(13700, 160, 13700);
        floor(world, base, 10);
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        BlockPos pos = base.east(2);
        world.setBlockState(pos, Blocks.CHEST.getDefaultState(), 3);
        Inventory chest = npc.getInventoryAt(pos);
        chest.setStack(0, new ItemStack(Items.WHEAT_SEEDS, 16));
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_HOE));
        npc.setMode(CompanionMode.FARM);
        context.waitAndRun(100, () -> {
            context.assertEquals(count(chest, Items.WHEAT_SEEDS), 16, "Player seeds must remain untouched before approval");
            CompanionRequest request = npc.getPendingRequest();
            context.assertTrue(request != null && request.item() == Items.WHEAT_SEEDS,
                    "A newly found seed chest must trigger the permission question");
            npc.answerRequest(request.id(), 0);
        });
        context.waitAndRun(220, () -> {
            context.assertEquals(count(chest, Items.WHEAT_SEEDS), 0, "Approved seed stock can be retrieved");
            context.assertTrue(npc.hasAnySeed(), "Retrieved seeds must be in the NPC inventory");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 260)
    public void farmerConvertsRealProduceIntoSeedWithoutCreatingItems(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(13900, 160, 13900);
        floor(world, base, 7);
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        world.setBlockState(base.east().down(), Blocks.FARMLAND.getDefaultState(), 3);
        npc.addToInventory(new ItemStack(Items.WHEAT));
        npc.setMode(CompanionMode.FARM);
        context.waitAndRun(100, () -> {
            context.assertTrue(world.getBlockState(base.east()).isOf(Blocks.WHEAT),
                    "One produce item must become one seed and be planted");
            context.assertEquals(count(npc.getCompanionInventory(), Items.WHEAT), 0,
                    "Conversion consumes the actual produce");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void seedlessFarmerBreaksGrassAndUsesRealLoot(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos base = new BlockPos(14100, 160, 14100);
        floor(world, base, 10);
        PlayerEntity owner = owner(context, base.west(4));
        CompanionEntity npc = npc(world, base, owner);
        java.util.List<BlockPos> grass = new java.util.ArrayList<>();
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 0 && z == 0) { continue; }
                BlockPos pos = base.add(x, 0, z);
                world.setBlockState(pos, Blocks.SHORT_GRASS.getDefaultState(), 3);
                grass.add(pos);
            }
        }
        npc.setMode(CompanionMode.FARM);
        context.waitAndRun(200, () -> {
            int removed = (int) grass.stream().filter(pos -> world.getBlockState(pos).isAir()).count();
            context.assertTrue(removed > 0, "A seedless farmer must search and break grass");
            context.assertTrue(count(npc.getCompanionInventory(), Items.WHEAT_SEEDS) <= removed,
                    "Seed quantities must come from real grass loot, not fabricated stacks");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    private static void floor(ServerWorld world, BlockPos base, int radius) {
        for (int x = (base.getX() - radius - 2) >> 4; x <= (base.getX() + radius + 2) >> 4; x++) {
            for (int z = (base.getZ() - radius - 2) >> 4; z <= (base.getZ() + radius + 2) >> 4; z++) {
                world.getChunk(x, z); world.setChunkForced(x, z, true);
            }
        }
        for (BlockPos pos : BlockPos.iterate(base.add(-radius, -3, -radius), base.add(radius, 5, radius))) {
            world.setBlockState(pos, pos.getY() == base.getY() - 1 ? Blocks.GRASS_BLOCK.getDefaultState()
                    : pos.getY() < base.getY() ? Blocks.DIRT.getDefaultState() : Blocks.AIR.getDefaultState(), 3);
        }
    }
    private static PlayerEntity owner(TestContext context, BlockPos pos) {
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(pos.toBottomCenterPos()); context.getWorld().spawnEntity(owner); return owner;
    }
    private static CompanionEntity npc(ServerWorld world, BlockPos pos, PlayerEntity owner) {
        CompanionEntity npc = ModEntities.COMPANION.create(world);
        npc.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        npc.setOwner(owner); world.spawnEntity(npc); return npc;
    }
    private static int count(Inventory pack, net.minecraft.item.Item item) {
        int result = 0;
        for (int i = 0; i < pack.size(); i++) { if (pack.getStack(i).isOf(item)) { result += pack.getStack(i).getCount(); } }
        return result;
    }
}
