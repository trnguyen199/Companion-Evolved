package com.example.companion;

import com.example.companion.client.CompanionManagerScreen;
import com.example.companion.client.CompanionMinimapHud;
import com.example.companion.client.CompanionScreen;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionGroupOrders;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionTask;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HuskEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Builds a lush scenic homestead diorama inside Minecraft and captures 5
 * high-resolution CurseForge showcase screenshots demonstrating the mod's key features.
 */
public final class ShowcaseQaHelper {
    private static int stepTicks = 0;
    private static final List<Integer> squadIds = new ArrayList<>();
    private static final List<Integer> mobIds = new ArrayList<>();
    private static BlockPos baseOrigin;

    private ShowcaseQaHelper() {
    }

    public static void tick(MinecraftClient client) {
        if (Boolean.getBoolean("companion.logoQa")) {
            tickLogoStudio(client);
            return;
        }
        stepTicks++;

        // Step 1: Build scenic homestead + squad for Shot 1 (Hero Homestead + GTA Radar Minimap)
        if (stepTicks == 5) {
            client.getServer().execute(() -> buildHomesteadAndSquad(client));
        }
        if (stepTicks == 20) {
            client.worldRenderer.reload();
        }
        if (stepTicks == 30) {
            if (!CompanionMinimapHud.isVisible()) {
                CompanionMinimapHud.toggle(client);
            }
            clearOverlayAndChat(client);
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
        if (stepTicks == 55) {
            clearOverlayAndChat(client);
            saveShot(client, "01-living-homestead-and-radar.png");
        }

        // Step 2: Open Companion Orders & Seek Block UI on Arthur (Shot 2)
        if (stepTicks == 65) {
            if (CompanionMinimapHud.isVisible()) {
                CompanionMinimapHud.toggle(client);
            }
            clearOverlayAndChat(client);
            client.getServer().execute(() -> frameForOrdersScreen(client));
        }
        if (stepTicks == 78) {
            if (!squadIds.isEmpty()) {
                client.setScreen(new CompanionScreen(squadIds.get(0)));
                InputUtil.setCursorParameters(client.getWindow().getHandle(),
                        InputUtil.GLFW_CURSOR_NORMAL, 8.0, 8.0);
            }
        }
        if (stepTicks == 95) {
            clearOverlayAndChat(client);
            saveShot(client, "02-orders-and-seek-block-ui.png");
        }

        // Step 3: Line up squad & open Multi-Companion Manager [G] (Shot 3)
        if (stepTicks == 105) {
            client.setScreen(null);
            client.getServer().execute(() -> stageManagerSquad(client));
        }
        if (stepTicks == 120) {
            client.setScreen(new CompanionManagerScreen());
            InputUtil.setCursorParameters(client.getWindow().getHandle(),
                    InputUtil.GLFW_CURSOR_NORMAL, 8.0, 8.0);
        }
        if (stepTicks == 140) {
            clearOverlayAndChat(client);
            saveShot(client, "03-multi-companion-manager.png");
        }

        // Step 4: Golden-hour Farming + Animal Ranching + Pond Fishing Panorama (Shot 5)
        if (stepTicks == 150) {
            client.setScreen(null);
            client.getServer().execute(() -> stageFarmingRanchingFishingScene(client));
        }
        if (stepTicks == 195) {
            clearOverlayAndChat(client);
            saveShot(client, "05-farming-ranching-and-fishing.png");
        }

        // Step 5: Dramatic Twilight Tactical Combat — Sword & Offhand Shield Squad vs Monsters & Creeper (Shot 4)
        if (stepTicks == 205) {
            client.getServer().execute(() -> stageTwilightCombatScene(client));
        }
        if (stepTicks == 230) {
            clearOverlayAndChat(client);
            saveShot(client, "04-tactical-combat-and-defense.png");
        }

        if (stepTicks == 255) {
            Runtime.getRuntime().halt(0);
        }
    }

    private static void clearOverlayAndChat(MinecraftClient client) {
        client.inGameHud.getChatHud().clear(true);
        client.inGameHud.setOverlayMessage(Text.empty(), false);
    }

    private static void saveShot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(),
                msg -> CompanionMod.LOGGER.info("Showcase screenshot saved: {}", msg.getString()));
    }

    private static void buildHomesteadAndSquad(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, client.getServer());
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, client.getServer());
        world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, client.getServer());
        world.setWeather(6000, 0, false, false);
        world.setTimeOfDay(2500); // Warm morning sunlight

        // Discard initial default QA companion so we control every companion cleanly
        for (CompanionEntity old : world.getEntitiesByClass(CompanionEntity.class,
                player.getBoundingBox().expand(128.0), e -> true)) {
            old.discard();
        }
        squadIds.clear();

        int y = Math.max(world.getBottomY() + 4,
                world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0));
        baseOrigin = new BlockPos(0, y, 0);

        // 1. Sculpt lush green meadow with gentle background hills so horizon looks natural
        for (int dx = -45; dx <= 45; dx++) {
            for (int dz = -45; dz <= 55; dz++) {
                BlockPos ground = baseOrigin.add(dx, -1, dz);
                world.setBlockState(ground.down(), Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
                world.setBlockState(ground, Blocks.GRASS_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
                for (int clearY = 0; clearY <= 14; clearY++) {
                    world.setBlockState(baseOrigin.add(dx, clearY, dz), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                }
                // Gentle rolling backdrop hills beyond z >= 26 or |dx| >= 26
                double dist = Math.sqrt(dx * dx + (dz - 8) * (dz - 8));
                if (dist > 25.0) {
                    int hillH = Math.min(5, (int) ((dist - 25.0) * 0.35 + ((dx * 7 + dz * 13) & 1)));
                    for (int h = 0; h < hillH; h++) {
                        BlockPos hp = baseOrigin.add(dx, h, dz);
                        world.setBlockState(hp, h == hillH - 1 ? Blocks.GRASS_BLOCK.getDefaultState() : Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
                    }
                }
            }
        }

        // 2. Winding dirt paths through the homestead
        for (int z = -10; z <= 16; z++) {
            setPath(world, baseOrigin.add(0, -1, z));
            setPath(world, baseOrigin.add(1, -1, z));
        }
        for (int x = -12; x <= 14; x++) {
            setPath(world, baseOrigin.add(x, -1, 4));
            setPath(world, baseOrigin.add(x, -1, 5));
        }

        // 3. Cozy 5x5 Villager House at (-8.. -4, 0, 10..14) facing South/East
        buildCozyHouse(world, baseOrigin.add(-8, 0, 10));

        // 4. Irrigated 5x5 Crop Garden at (-9..-5, 0, -2..2) + workstation blocks
        buildIrrigatedFarm(world, baseOrigin.add(-7, 0, 0));

        // 5. 7x7 Fenced Animal Pen at (4..10, 0, 8..14) with cows & hay bales
        buildAnimalPen(world, baseOrigin.add(7, 0, 11));

        // 6. Natural Pond & Wooden Dock at (9..16, 0, -4..3)
        buildFishingPond(world, baseOrigin.add(12, 0, -1));

        // 7. Surrounding Oak & Birch Trees, Lantern Posts, and Wildflowers
        int[][] treeSpots = {
                {-15, 8}, {-14, 18}, {-3, 21}, {4, 22}, {15, 18}, {18, 9},
                {-17, -4}, {18, -7}, {-11, 24}, {11, 25}, {0, 27}, {-19, 14}
        };
        for (int i = 0; i < treeSpots.length; i++) {
            BlockPos tp = topGround(world, baseOrigin.getX() + treeSpots[i][0], baseOrigin.getZ() + treeSpots[i][1]);
            placeNaturalTree(world, tp, i % 3 == 1);
        }
        placeLanternPost(world, baseOrigin.add(-2, 0, 6));
        placeLanternPost(world, baseOrigin.add(3, 0, 6));
        placeLanternPost(world, baseOrigin.add(-2, 0, -2));
        scatterFlowersAndGrass(world, baseOrigin);

        // 8. Spawn 5 Distinct Equipped Companions for the Homestead & Radar Shot
        CompanionEntity arthur = spawnStyledCompanion(world, player, "Arthur",
                baseOrigin.getX() + 0.5, baseOrigin.getY(), baseOrigin.getZ() + 2.5, 180.0F,
                CompanionMode.FOLLOW, CompanionTask.GUARD,
                Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
                new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.SHIELD));
        arthur.setTaskAnchor(baseOrigin.add(0, 0, 3));

        CompanionEntity elena = spawnStyledCompanion(world, player, "Elena",
                baseOrigin.getX() - 4.5, baseOrigin.getY(), baseOrigin.getZ() + 0.5, 155.0F,
                CompanionMode.FARM, CompanionTask.NONE,
                null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS,
                new ItemStack(Items.IRON_HOE), ItemStack.EMPTY);
        elena.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 16));

        CompanionEntity marcus = spawnStyledCompanion(world, player, "Marcus",
                baseOrigin.getX() + 3.5, baseOrigin.getY(), baseOrigin.getZ() + 3.5, 200.0F,
                CompanionMode.MINE_DIAMOND, CompanionTask.NONE,
                Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
                new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.TORCH, 16));

        CompanionEntity oscar = spawnStyledCompanion(world, player, "Oscar",
                baseOrigin.getX() + 7.5, baseOrigin.getY(), baseOrigin.getZ() + 10.5, 180.0F,
                CompanionMode.STAY, CompanionTask.RANCH,
                null, Items.GOLDEN_CHESTPLATE, null, Items.LEATHER_BOOTS,
                new ItemStack(Items.WHEAT, 8), ItemStack.EMPTY);
        oscar.setRanchPenPos(baseOrigin.add(7, 0, 8));

        CompanionEntity maya = spawnStyledCompanion(world, player, "Maya",
                baseOrigin.getX() + 8.5, baseOrigin.getY(), baseOrigin.getZ() - 0.5, -90.0F,
                CompanionMode.STAY, CompanionTask.NONE,
                null, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.IRON_BOOTS,
                new ItemStack(Items.FISHING_ROD), ItemStack.EMPTY);

        squadIds.add(arthur.getId());
        squadIds.add(elena.getId());
        squadIds.add(marcus.getId());
        squadIds.add(oscar.getId());
        squadIds.add(maya.getId());

        // Freeze Arthur, Marcus & Maya nicely on their marks for Shot 1 while Linh farms & Oscar ranches
        arthur.setMode(CompanionMode.STAY);
        marcus.setMode(CompanionMode.STAY);

        // Position spectator camera looking North-East/North across the vibrant homestead
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, baseOrigin.getX() + 0.5, baseOrigin.getY() + 2.4,
                baseOrigin.getZ() - 6.8, -4.0F, 11.0F);
    }

    private static void frameForOrdersScreen(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        if (!squadIds.isEmpty() && world.getEntityById(squadIds.get(0)) instanceof CompanionEntity arthur) {
            arthur.setMode(CompanionMode.AUTO);
            arthur.teleport(world, baseOrigin.getX() + 3.2, baseOrigin.getY(), baseOrigin.getZ() + 2.5,
                    Set.<PositionFlag>of(), 160.0F, 0.0F);
        }
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, baseOrigin.getX() + 0.2, baseOrigin.getY() + 2.2,
                baseOrigin.getZ() - 5.8, -5.0F, 10.0F);
    }

    private static void stageManagerSquad(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        List<CompanionEntity> companions = new ArrayList<>();
        for (int id : squadIds) {
            if (world.getEntityById(id) instanceof CompanionEntity c && c.isAlive()) {
                companions.add(c);
            }
        }
        // Assign diverse realistic jobs & states for the Manager roster table
        if (companions.size() >= 5) {
            companions.get(0).setMode(CompanionMode.FIGHT);
            companions.get(0).setHealth(19.0F);
            companions.get(0).setHunger(20);

            companions.get(1).setMode(CompanionMode.FARM);
            companions.get(1).setHealth(20.0F);
            companions.get(1).setHunger(18);

            companions.get(2).setMode(CompanionMode.MINE_DIAMOND);
            companions.get(2).setHealth(17.0F);
            companions.get(2).setHunger(16);

            companions.get(3).setMode(CompanionMode.FOLLOW);
            companions.get(3).setTask(CompanionTask.RANCH);
            companions.get(3).setHealth(20.0F);
            companions.get(3).setHunger(19);

            companions.get(4).setMode(CompanionMode.FISH);
            companions.get(4).setHealth(20.0F);
            companions.get(4).setHunger(20);
        }
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, baseOrigin.getX() + 0.5, baseOrigin.getY() + 2.6,
                baseOrigin.getZ() - 6.5, 0.0F, 12.0F);
    }

    private static void stageFarmingRanchingFishingScene(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        world.setTimeOfDay(4200);

        // Place Linh right at the irrigated farm harvesting/tending
        if (squadIds.size() > 1 && world.getEntityById(squadIds.get(1)) instanceof CompanionEntity linh) {
            linh.setTask(CompanionTask.NONE);
            linh.setMode(CompanionMode.FARM);
            linh.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_HOE));
            linh.teleport(world, baseOrigin.getX() - 5.5, baseOrigin.getY(), baseOrigin.getZ() + 0.5,
                    Set.<PositionFlag>of(), 120.0F, 15.0F);
        }
        // Place Oscar inside the cow pen feeding cows (trigger real love hearts!)
        if (squadIds.size() > 3 && world.getEntityById(squadIds.get(3)) instanceof CompanionEntity oscar) {
            oscar.setMode(CompanionMode.FOLLOW);
            oscar.setTask(CompanionTask.RANCH);
            oscar.setRanchPenPos(baseOrigin.add(7, 0, 8));
            oscar.getCompanionInventory().clear();
            oscar.addToInventory(new ItemStack(Items.WHEAT, 16));
            oscar.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.WHEAT, 8));
            oscar.teleport(world, baseOrigin.getX() + 7.5, baseOrigin.getY(), baseOrigin.getZ() + 11.5,
                    Set.<PositionFlag>of(), 180.0F, 10.0F);
        }
        for (CowEntity cow : world.getEntitiesByClass(CowEntity.class,
                new net.minecraft.util.math.Box(baseOrigin.add(3, -1, 7)).expand(6.0), CowEntity::isAlive)) {
            cow.lovePlayer(null);
        }
        // Place Maya on the fishing dock actively fishing
        if (squadIds.size() > 4 && world.getEntityById(squadIds.get(4)) instanceof CompanionEntity maya) {
            maya.setTask(CompanionTask.NONE);
            maya.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
            maya.teleport(world, baseOrigin.getX() + 9.5, baseOrigin.getY(), baseOrigin.getZ() - 0.5,
                    Set.<PositionFlag>of(), -90.0F, 10.0F);
            maya.setMode(CompanionMode.FISH);
        }
        // Place Arthur patrolling near the cottage
        if (!squadIds.isEmpty() && world.getEntityById(squadIds.get(0)) instanceof CompanionEntity arthur) {
            arthur.setMode(CompanionMode.STAY);
            arthur.teleport(world, baseOrigin.getX() - 1.5, baseOrigin.getY(), baseOrigin.getZ() + 7.5,
                    Set.<PositionFlag>of(), 180.0F, 0.0F);
        }

        // Elevated wide pastoral camera angle framing Farm (left), House & Pen (back/center), and Pond (right)
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, baseOrigin.getX() + 1.5, baseOrigin.getY() + 6.2,
                baseOrigin.getZ() - 9.5, -6.0F, 24.0F);
    }

    private static void stageTwilightCombatScene(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        client.getServer().setDifficulty(Difficulty.NORMAL, true);
        world.setTimeOfDay(12750); // Golden sunset / twilight with warm glowing lanterns!

        // Position 3 combat companions with Swords & Shields in front of the lantern-lit village plaza
        int[][] fighterOffsets = {{0, 2}, {-2, 3}, {2, 3}};
        for (int i = 0; i < Math.min(3, squadIds.size()); i++) {
            if (world.getEntityById(squadIds.get(i)) instanceof CompanionEntity fighter) {
                fighter.setTask(CompanionTask.NONE);
                fighter.setStackInHand(Hand.MAIN_HAND,
                        new ItemStack(i == 0 ? Items.DIAMOND_SWORD : Items.IRON_SWORD));
                fighter.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.SHIELD));
                fighter.equipStack(EquipmentSlot.HEAD,
                        new ItemStack(i == 0 ? Items.DIAMOND_HELMET : Items.IRON_HELMET));
                fighter.equipStack(EquipmentSlot.CHEST,
                        new ItemStack(i == 0 ? Items.DIAMOND_CHESTPLATE : Items.IRON_CHESTPLATE));
                fighter.equipStack(EquipmentSlot.LEGS,
                        new ItemStack(i == 0 ? Items.DIAMOND_LEGGINGS : Items.IRON_LEGGINGS));
                fighter.equipStack(EquipmentSlot.FEET,
                        new ItemStack(i == 0 ? Items.DIAMOND_BOOTS : Items.IRON_BOOTS));
                fighter.setHealth(20.0F);
                fighter.setHunger(20);
                fighter.teleport(world,
                        baseOrigin.getX() + fighterOffsets[i][0] + 0.5,
                        baseOrigin.getY(),
                        baseOrigin.getZ() + fighterOffsets[i][1] + 0.5,
                        Set.<PositionFlag>of(), 0.0F, 0.0F);
                fighter.setMode(CompanionMode.FIGHT);
            }
        }

        // Spawn 2 Armored Husks + 1 Creeper advancing toward the squad
        for (int i = 0; i < 2; i++) {
            HuskEntity husk = EntityType.HUSK.create(world);
            if (husk != null) {
                husk.refreshPositionAndAngles(
                        baseOrigin.getX() + (i == 0 ? -1.2 : 1.8),
                        baseOrigin.getY(),
                        baseOrigin.getZ() + 6.5,
                        180.0F, 0.0F);
                husk.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
                husk.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                husk.setHealth(40.0F);
                husk.setPersistent();
                world.spawnEntity(husk);
                mobIds.add(husk.getId());
            }
        }
        CreeperEntity creeper = EntityType.CREEPER.create(world);
        if (creeper != null) {
            creeper.refreshPositionAndAngles(
                    baseOrigin.getX() + 0.5, baseOrigin.getY(), baseOrigin.getZ() + 8.5,
                    180.0F, 0.0F);
            creeper.setHealth(40.0F);
            creeper.setPersistent();
            world.spawnEntity(creeper);
            mobIds.add(creeper.getId());
        }

        // Dynamic combat camera from the flank showing both armored shield-companions & monsters in front of lit cottage
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, baseOrigin.getX() - 4.8, baseOrigin.getY() + 2.5,
                baseOrigin.getZ() - 0.8, -36.0F, 13.0F);
    }

    // ------------------------------------------------------------------
    // Scenic village builders
    // ------------------------------------------------------------------

    private static void buildCozyHouse(ServerWorld world, BlockPos corner) {
        // 5x5 Villager-style cottage with oak log pillars, plank walls, windows, doorway & stepped roof
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                world.setBlockState(corner.add(x, -1, z), Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL);
                boolean border = x == 0 || x == 4 || z == 0 || z == 4;
                if (!border) {
                    continue;
                }
                boolean pillar = (x == 0 || x == 4) && (z == 0 || z == 4);
                boolean door = z == 0 && x == 2;
                boolean window = (z == 4 && x == 2) || (x == 0 && z == 2) || (x == 4 && z == 2);
                for (int y = 0; y <= 2; y++) {
                    if (door && y <= 1) {
                        continue;
                    }
                    if (window && y == 1) {
                        world.setBlockState(corner.add(x, y, z), Blocks.GLASS_PANE.getDefaultState(), Block.NOTIFY_ALL);
                        continue;
                    }
                    BlockState wall = pillar ? Blocks.OAK_LOG.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState();
                    world.setBlockState(corner.add(x, y, z), wall, Block.NOTIFY_ALL);
                }
            }
        }
        // Stepped gable roof
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                if (x == -1 || x == 5 || z == -1 || z == 5) {
                    world.setBlockState(corner.add(x, 2, z), Blocks.SPRUCE_SLAB.getDefaultState(), Block.NOTIFY_ALL);
                }
            }
        }
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                world.setBlockState(corner.add(x, 3, z), Blocks.SPRUCE_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
            }
        }
        for (int x = 1; x <= 3; x++) {
            for (int z = 0; z < 5; z++) {
                world.setBlockState(corner.add(x, 4, z), Blocks.SPRUCE_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
            }
        }
        for (int z = 0; z < 5; z++) {
            world.setBlockState(corner.add(2, 5, z), Blocks.SPRUCE_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
        }
        // Warm lanterns flanking doorway
        world.setBlockState(corner.add(1, 2, -1), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(corner.add(3, 2, -1), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
    }

    private static void buildIrrigatedFarm(ServerWorld world, BlockPos center) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                    world.setBlockState(center.add(dx, -1, dz), Blocks.OAK_LOG.getDefaultState(), Block.NOTIFY_ALL);
                    continue;
                }
                if (dx == 0 && dz == 0) {
                    world.setBlockState(center.down(), Blocks.WATER.getDefaultState(), Block.NOTIFY_ALL);
                    world.setBlockState(center, Blocks.LILY_PAD.getDefaultState(), Block.NOTIFY_ALL);
                    continue;
                }
                world.setBlockState(center.add(dx, -1, dz),
                        Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7), Block.NOTIFY_ALL);
                Block crop = dz < 0 ? Blocks.WHEAT : (dx < 0 ? Blocks.CARROTS : Blocks.POTATOES);
                int age = ((dx + dz) & 1) == 0 ? 7 : 5;
                world.setBlockState(center.add(dx, 0, dz),
                        crop.getDefaultState().with(CropBlock.AGE, age), Block.NOTIFY_ALL);
            }
        }
        // Utility blocks beside the garden
        world.setBlockState(center.add(4, 0, -2), Blocks.CRAFTING_TABLE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(4, 0, -1), Blocks.FURNACE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(4, 0, 0), Blocks.CHEST.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(4, 1, -2), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
    }

    private static void buildAnimalPen(ServerWorld world, BlockPos center) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (Math.abs(dx) != 3 && Math.abs(dz) != 3) {
                    continue;
                }
                BlockPos pos = center.add(dx, 0, dz);
                if (dx == 0 && dz == -3) {
                    world.setBlockState(pos, Blocks.OAK_FENCE_GATE.getDefaultState()
                            .with(FenceGateBlock.FACING, Direction.NORTH)
                            .with(FenceGateBlock.OPEN, false), Block.NOTIFY_ALL);
                } else {
                    world.setBlockState(pos, Blocks.OAK_FENCE.getDefaultState(), Block.NOTIFY_ALL);
                }
            }
        }
        world.setBlockState(center.add(-2, 0, 2), Blocks.HAY_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(-3, 1, -3), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(3, 1, -3), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);

        int[][] cowOffsets = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (int[] off : cowOffsets) {
            CowEntity cow = EntityType.COW.create(world);
            if (cow != null) {
                cow.refreshPositionAndAngles(center.getX() + off[0] + 0.5, center.getY(),
                        center.getZ() + off[1] + 0.5, 180.0F, 0.0F);
                cow.setPersistent();
                world.spawnEntity(cow);
            }
        }
    }

    private static void buildFishingPond(ServerWorld world, BlockPos center) {
        for (int dx = -3; dx <= 4; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double r = dx * dx * 0.8 + dz * dz;
                if (r <= 9.5) {
                    world.setBlockState(center.add(dx, -2, dz), Blocks.SAND.getDefaultState(), Block.NOTIFY_ALL);
                    world.setBlockState(center.add(dx, -1, dz), Blocks.WATER.getDefaultState(), Block.NOTIFY_ALL);
                } else if (r <= 14.5) {
                    world.setBlockState(center.add(dx, -1, dz), Blocks.SAND.getDefaultState(), Block.NOTIFY_ALL);
                }
            }
        }
        // Small wooden pier on the west bank
        for (int dx = -4; dx <= -2; dx++) {
            world.setBlockState(center.add(dx, -1, 0), Blocks.OAK_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
            world.setBlockState(center.add(dx, -1, -1), Blocks.OAK_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
        }
        world.setBlockState(center.add(1, 0, 1), Blocks.LILY_PAD.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(3, 0, 2), Blocks.SUGAR_CANE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(center.add(3, 1, 2), Blocks.SUGAR_CANE.getDefaultState(), Block.NOTIFY_ALL);
    }

    private static void placeNaturalTree(ServerWorld world, BlockPos base, boolean birch) {
        Block log = birch ? Blocks.BIRCH_LOG : Blocks.OAK_LOG;
        Block leaves = birch ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES;
        int height = birch ? 6 : 5;
        for (int y = 2; y <= height + 1; y++) {
            int radius = y >= height ? 1 : 2;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.abs(dx) == radius && Math.abs(dz) == radius && y < height) {
                        continue;
                    }
                    BlockPos lp = base.add(dx, y, dz);
                    if (world.getBlockState(lp).isAir()) {
                        world.setBlockState(lp, leaves.getDefaultState(), Block.NOTIFY_ALL);
                    }
                }
            }
        }
        for (int y = 0; y < height; y++) {
            world.setBlockState(base.up(y), log.getDefaultState(), Block.NOTIFY_ALL);
        }
    }

    private static void placeLanternPost(ServerWorld world, BlockPos pos) {
        world.setBlockState(pos, Blocks.OAK_FENCE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(pos.up(), Blocks.OAK_FENCE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(pos.up(2), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
    }

    private static void scatterFlowersAndGrass(ServerWorld world, BlockPos origin) {
        Block[] flora = {
                Blocks.SHORT_GRASS, Blocks.SHORT_GRASS, Blocks.POPPY,
                Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY
        };
        for (int dx = -18; dx <= 18; dx += 3) {
            for (int dz = -10; dz <= 22; dz += 3) {
                BlockPos pos = origin.add(dx + ((dz * 3) & 1), 0, dz);
                if (world.getBlockState(pos).isAir()
                        && world.getBlockState(pos.down()).isOf(Blocks.GRASS_BLOCK)) {
                    Block pick = flora[Math.abs(dx * 5 + dz * 7) % flora.length];
                    world.setBlockState(pos, pick.getDefaultState(), Block.NOTIFY_ALL);
                }
            }
        }
    }

    private static void setPath(ServerWorld world, BlockPos pos) {
        if (world.getBlockState(pos).isOf(Blocks.GRASS_BLOCK)) {
            world.setBlockState(pos, Blocks.DIRT_PATH.getDefaultState(), Block.NOTIFY_ALL);
        }
    }

    private static BlockPos topGround(ServerWorld world, int x, int z) {
        int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }

    private static CompanionEntity spawnStyledCompanion(
            ServerWorld world, ServerPlayerEntity owner, String name,
            double x, double y, double z, float yaw,
            CompanionMode mode, CompanionTask task,
            net.minecraft.item.Item head, net.minecraft.item.Item chest,
            net.minecraft.item.Item legs, net.minecraft.item.Item feet,
            ItemStack mainHand, ItemStack offHand) {
        CompanionEntity npc = ModEntities.COMPANION.create(world);
        if (npc == null) {
            throw new IllegalStateException("Failed to create showcase companion");
        }
        npc.refreshPositionAndAngles(x, y, z, yaw, 0.0F);
        npc.setHeadYaw(yaw);
        npc.setBodyYaw(yaw);
        npc.setOwner(owner);
        npc.setCompanionName(name);
        npc.setPersistent();
        if (head != null) { npc.equipStack(EquipmentSlot.HEAD, new ItemStack(head)); }
        if (chest != null) { npc.equipStack(EquipmentSlot.CHEST, new ItemStack(chest)); }
        if (legs != null) { npc.equipStack(EquipmentSlot.LEGS, new ItemStack(legs)); }
        if (feet != null) { npc.equipStack(EquipmentSlot.FEET, new ItemStack(feet)); }
        npc.setStackInHand(Hand.MAIN_HAND, mainHand);
        npc.setStackInHand(Hand.OFF_HAND, offHand);
        npc.addToInventory(new ItemStack(Items.COOKED_BEEF, 8));
        npc.setMode(mode);
        if (task != CompanionTask.NONE) {
            npc.setTask(task);
        }
        world.spawnEntity(npc);
        return npc;
    }

    private static ServerPlayerEntity serverPlayer(MinecraftClient client) {
        ServerPlayerEntity p = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        if (p == null) {
            throw new IllegalStateException("Missing showcase server player");
        }
        return p;
    }

    /**
     * Studio close-up 3D portrait for the CurseForge 1:1 Logo:
     * Telephoto FOV (36) framing 3 iconic Companion roles front-and-center:
     * 1. Center: Fighter (Diamond Armor + Diamond Sword + Shield)
     * 2. Left: Miner (Iron Helmet + Diamond Pickaxe + Diamond/Gold Ore backdrop)
     * 3. Right: Farmer/Builder (Leather Tunic + Iron Hoe & Wheat + Cozy Lantern Cottage backdrop)
     */
    private static void tickLogoStudio(MinecraftClient client) {
        stepTicks++;
        if (stepTicks == 5) {
            client.options.getFov().setValue(40);
            client.options.hudHidden = true;
            client.getServer().execute(() -> buildLogoStudioScene(client));
        }
        if (stepTicks == 22) {
            client.worldRenderer.reload();
        }
        if (stepTicks == 45) {
            client.options.hudHidden = true;
            saveShot(client, "logo-studio-raw.png");
        }
        if (stepTicks == 65) {
            Runtime.getRuntime().halt(0);
        }
    }

    private static void buildLogoStudioScene(MinecraftClient client) {
        ServerPlayerEntity player = serverPlayer(client);
        ServerWorld world = player.getServerWorld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, client.getServer());
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, client.getServer());
        world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, client.getServer());
        world.setWeather(6000, 0, false, false);
        world.setTimeOfDay(3500); // Bright warm morning lighting on faces

        for (CompanionEntity old : world.getEntitiesByClass(CompanionEntity.class,
                player.getBoundingBox().expand(128.0), e -> true)) {
            old.discard();
        }

        int y = Math.max(world.getBottomY() + 4,
                world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0));
        BlockPos origin = new BlockPos(0, y, 0);

        // Clean lush meadow & gentle backdrop hills
        for (int dx = -28; dx <= 28; dx++) {
            for (int dz = -12; dz <= 32; dz++) {
                world.setBlockState(origin.add(dx, -2, dz), Blocks.DIRT.getDefaultState(), Block.NOTIFY_ALL);
                world.setBlockState(origin.add(dx, -1, dz), Blocks.GRASS_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
                for (int cy = 0; cy <= 12; cy++) {
                    world.setBlockState(origin.add(dx, cy, dz), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                }
                if (dz >= 14) {
                    int hill = Math.min(4, (dz - 13) / 3 + ((Math.abs(dx) > 6) ? 1 : 0));
                    for (int h = 0; h < hill; h++) {
                        world.setBlockState(origin.add(dx, h, dz),
                                h == hill - 1 ? Blocks.GRASS_BLOCK.getDefaultState() : Blocks.DIRT.getDefaultState(),
                                Block.NOTIFY_ALL);
                    }
                }
            }
        }

        // Center cobblestone/dirt path under the trio
        for (int dz = 0; dz <= 8; dz++) {
            setPath(world, origin.add(0, -1, dz));
            setPath(world, origin.add(-1, -1, dz));
            setPath(world, origin.add(1, -1, dz));
        }

        // LEFT BACKDROP (x > 0 when looking +Z -> wait: camera at z=-2.6 looking +Z (yaw=0):
        // screen-LEFT is +X, screen-RIGHT is -X!)
        // Screen-LEFT (+X): Rich Mining Outcrop with Diamond Ore, Gold Ore, Iron Ore, Lantern & Oak Tree!
        BlockPos mineBase = origin.add(2, 0, 6);
        world.setBlockState(mineBase.add(0, 0, 0), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(1, 0, 0), Blocks.DIAMOND_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(2, 0, 0), Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(0, 1, 0), Blocks.DIAMOND_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(1, 1, 0), Blocks.GOLD_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(2, 1, 0), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(1, 2, 0), Blocks.IRON_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(2, 2, 0), Blocks.DIAMOND_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(mineBase.add(0, 2, 0), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
        placeNaturalTree(world, origin.add(5, 0, 9), false);

        // Screen-RIGHT (-X): Cozy Cottage Facade + Golden Mature Wheat Farm + Crafting Table + Lantern!
        buildCozyHouse(world, origin.add(-6, 0, 7));
        for (int fx = -4; fx <= -2; fx++) {
            for (int fz = 4; fz <= 6; fz++) {
                world.setBlockState(origin.add(fx, -1, fz),
                        Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7), Block.NOTIFY_ALL);
                world.setBlockState(origin.add(fx, 0, fz),
                        Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7), Block.NOTIFY_ALL);
            }
        }
        world.setBlockState(origin.add(-3, 0, 5), Blocks.CRAFTING_TABLE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(origin.add(-3, 1, 5), Blocks.LANTERN.getDefaultState(), Block.NOTIFY_ALL);
        placeNaturalTree(world, origin.add(-7, 0, 10), true);
        placeNaturalTree(world, origin.add(1, 0, 12), false);

        // HERO TRIO — AI disabled so they hold crisp iconic studio poses with role labels!
        // 1. Center Front: Tactical Combat Leader (Diamond Armor + Diamond Sword + Shield)
        CompanionEntity leader = spawnLogoCompanion(world, player, "FIGHTER",
                origin.getX() + 0.0, origin.getY(), origin.getZ() + 2.6, 180.0F,
                Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
                new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.SHIELD));

        // 2. Screen-Left (+X): Miner & Woodcutter (Iron Helmet, Diamond Pickaxe + Torch, Diamond Ore behind)
        CompanionEntity miner = spawnLogoCompanion(world, player, "MINER",
                origin.getX() + 1.35, origin.getY(), origin.getZ() + 3.3, 160.0F,
                Items.IRON_HELMET, null, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
                new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.TORCH));

        // 3. Screen-Right (-X): Farmer & Builder (Leather Tunic, Golden Hoe + Wheat, Cottage & Farm behind)
        CompanionEntity farmer = spawnLogoCompanion(world, player, "FARMER",
                origin.getX() - 1.35, origin.getY(), origin.getZ() + 3.3, 200.0F,
                null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS,
                new ItemStack(Items.GOLDEN_HOE), new ItemStack(Items.WHEAT));

        // Frame full upper/full bodies + held tools clearly in the center with room at bottom for badge!
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, origin.getX() + 0.0, origin.getY() + 1.65,
                origin.getZ() - 3.25, 0.0F, 11.5F);
    }

    private static CompanionEntity spawnLogoCompanion(
            ServerWorld world, ServerPlayerEntity owner, String roleLabel,
            double x, double y, double z, float yaw,
            net.minecraft.item.Item head, net.minecraft.item.Item chest,
            net.minecraft.item.Item legs, net.minecraft.item.Item feet,
            ItemStack mainHand, ItemStack offHand) {
        CompanionEntity npc = ModEntities.COMPANION.create(world);
        if (npc == null) {
            throw new IllegalStateException("Failed to create logo companion");
        }
        npc.refreshPositionAndAngles(x, y, z, yaw, 0.0F);
        npc.setHeadYaw(yaw);
        npc.setBodyYaw(yaw);
        npc.setOwner(owner);
        npc.setCompanionName(roleLabel);
        npc.setMode(CompanionMode.STAY);
        npc.setAiDisabled(true);
        npc.setCustomNameVisible(false);
        npc.setPersistent();
        if (head != null) { npc.equipStack(EquipmentSlot.HEAD, new ItemStack(head)); }
        if (chest != null) { npc.equipStack(EquipmentSlot.CHEST, new ItemStack(chest)); }
        if (legs != null) { npc.equipStack(EquipmentSlot.LEGS, new ItemStack(legs)); }
        if (feet != null) { npc.equipStack(EquipmentSlot.FEET, new ItemStack(feet)); }
        npc.setStackInHand(Hand.MAIN_HAND, mainHand);
        npc.setStackInHand(Hand.OFF_HAND, offHand);
        world.spawnEntity(npc);
        return npc;
    }
}
