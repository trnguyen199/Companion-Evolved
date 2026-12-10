package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Builds a small villager-style house: a 5x5 footprint with two-block walls, a
 * 1x2 doorway facing the owner, three windows in the other three walls, and a
 * stepped gable roof. Every
 * block is placed the way a player would: walk to the site, look at the spot,
 * swing the arm and place exactly one block, then pause before the next one.
 * When the pack lacks blocks it asks the owner in chat (gather yourself /
 * borrow from a chest / wait) and then follows that choice.
 */
public final class CompanionShelterGoal extends Goal {
    private static final int SIZE = 5;
    private static final int WALL_HEIGHT = 2;
    private static final int ROOF_HEIGHT = 3;
    private static final double REACH = 5.0;
    private static final int AIM_TICKS = 3;
    private static final int SEARCH_RADIUS = 8;
    private static final int CHEST_RADIUS = 16;
    private static final int GATHER_RADIUS = 24;

    private final CompanionEntity companion;

    @Nullable
    private Site site;
    private int scanCooldown;
    private int askCooldown;
    private int askWaitTicks;
    private int nextHousePause;
    private int placeCooldown;
    private int aimTicks;
    private int repathCooldown;
    private int layerPause;
    private int lastPlacedY = Integer.MIN_VALUE;

    @Nullable
    private BlockPos gatherTarget;
    private int gatherProgress;
    private int gatherRepath;

    @Nullable
    private BlockPos chestTarget;
    private int messageCooldown;
    private boolean announced;
    private boolean announcedComplete;

    public CompanionShelterGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !companion.getWorkMode().isSheltering()
                || companion.hasTask() || companion.getHazardCooldown() > 0) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || !companion.ownerIsNearby()) {
            return false;
        }
        if (nextHousePause > 0) {
            nextHousePause--;
            return false;
        }
        if (site == null) {
            BlockPos activeOrigin = companion.getShelterBuildOrigin();
            if (activeOrigin != null) {
                site = buildSite(activeOrigin, owner, false, companion.getShelterDoorSide());
                if (site != null && countMissingBlocks() == 0) {
                    companion.addVillageHouse(activeOrigin);
                    companion.setShelterBuildOrigin(null);
                    companion.setShelterDoorSide(null);
                    site = null;
                }
            }
        }
        if (site == null) {
            BlockPos home = companion.getHomePos();
            if (home != null && !companion.getVillageHouses().contains(home)) {
                Site homeSite = buildSite(home, owner, false, null);
                if (homeSite != null) {
                    site = homeSite;
                    if (countMissingBlocks() == 0) {
                        companion.addVillageHouse(home);
                        site = null;
                    } else {
                        companion.setShelterBuildOrigin(homeSite.origin);
                        companion.setShelterDoorSide(homeSite.doorSide);
                    }
                }
            }
        }
        if (site == null) {
            if (scanCooldown > 0) {
                scanCooldown--;
                return false;
            }
            scanCooldown = 20;
            site = findSite(owner);
            if (site != null) {
                companion.setShelterBuildOrigin(site.origin);
                companion.setShelterDoorSide(site.doorSide);
            }
        }
        return site != null;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getWorkMode() != CompanionMode.SHELTER || site == null
                || companion.getHazardCooldown() > 0) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        return owner != null && owner.isAlive()
                && companion.squaredDistanceTo(owner) <= 48.0 * 48.0;
    }

    @Override
    public void start() {
        placeCooldown = 0;
        aimTicks = 0;
        repathCooldown = 0;
        layerPause = 0;
        lastPlacedY = Integer.MIN_VALUE;
        if (!announced) {
            announced = true;
            CompanionDialogue.shelterStarted(companion);
        }
    }

    @Override
    public void tick() {
        if (site == null) {
            return;
        }
        if (messageCooldown > 0) {
            messageCooldown--;
        }
        int missing = countMissingBlocks();
        if (missing == 0) {
            completeShelter();
            return;
        }
        if (missing > companion.countBuildingBlocks()) {
            companion.ensureBuildingBlocks(missing);
        }
        if (companion.countBuildingBlocks() < missing) {
            obtainMaterials(missing);
            return;
        }
        askWaitTicks = 0;
        clearGatherState();
        buildOneBlock(missing);
    }

    // ------------------------------------------------------------------
    // Obtaining materials
    // ------------------------------------------------------------------

    private void obtainMaterials(int missing) {
        switch (companion.getShelterSupply()) {
            case GATHER -> tickGather(missing);
            case CHEST -> tryChest(missing);
            case WAIT -> {
                if (companion.getWorld().getTime() - companion.getShelterSupplyAt() > 200) {
                    companion.setShelterSupply(CompanionEntity.ShelterSupply.GATHER);
                }
            }
            default -> askForMaterials(missing);
        }
    }

    private void askForMaterials(int missing) {
        if (companion.hasPendingRequest()) {
            if (++askWaitTicks >= 200) {
                askWaitTicks = 0;
                companion.setShelterSupply(CompanionEntity.ShelterSupply.GATHER);
            }
            return;
        }
        if (askCooldown > 0) {
            askCooldown--;
            if (++askWaitTicks >= 200) {
                askWaitTicks = 0;
                companion.setShelterSupply(CompanionEntity.ShelterSupply.GATHER);
            }
            return;
        }
        askCooldown = 200;
        askWaitTicks = 0;
        CompanionDialogue.askShelterMaterials(companion, missing);
    }

    private void tickGather(int missing) {
        if (companion.countBuildingBlocks() >= missing) {
            companion.setShelterSupply(CompanionEntity.ShelterSupply.NONE);
            return;
        }
        if (gatherTarget == null || !isGatherable(gatherTarget)) {
            gatherTarget = findGatherTarget();
            gatherProgress = 0;
            gatherRepath = 0;
        }
        if (gatherTarget == null) {
            if (messageCooldown <= 0) {
                messageCooldown = 1200;
                CompanionDialogue.chestEmpty(companion);
            }
            companion.setShelterSupply(CompanionEntity.ShelterSupply.NONE);
            return;
        }
        Vec3d center = Vec3d.ofCenter(gatherTarget);
        if (companion.squaredDistanceTo(center) > 3.2 * 3.2) {
            if (--gatherRepath <= 0) {
                gatherRepath = 10;
                companion.getNavigation().startMovingTo(center.x, center.y, center.z, 1.15);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(center.x, center.y, center.z);
        BlockState state = companion.getWorld().getBlockState(gatherTarget);
        if (++gatherProgress % 5 == 0) {
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (gatherProgress % 8 == 0) {
            companion.playMiningEffects(gatherTarget, state);
        }
        if (gatherProgress >= gatherTicksFor(state)) {
            companion.harvestBlock(gatherTarget);
            gatherTarget = null;
            gatherProgress = 0;
        }
    }

    private int gatherTicksFor(BlockState state) {
        float hardness = state.getHardness(companion.getWorld(), gatherTarget);
        return (int) Math.max(8.0F, Math.min(70.0F, hardness * 14.0F));
    }

    private boolean isGatherable(BlockPos pos) {
        BlockState state = companion.getWorld().getBlockState(pos);
        return !state.isAir() && state.getHardness(companion.getWorld(), pos) >= 0
                && state.getHardness(companion.getWorld(), pos) <= 3.0F
                && state.getFluidState().isEmpty()
                && !CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos);
    }

    @Nullable
    private BlockPos findGatherTarget() {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) GATHER_RADIUS * GATHER_RADIUS;
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        for (int dx = -GATHER_RADIUS; dx <= GATHER_RADIUS; dx++) {
            for (int dz = -GATHER_RADIUS; dz <= GATHER_RADIUS; dz++) {
                for (int dy = -4; dy <= 3; dy++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!companion.withinWorkArea(cursor) || companion.isUnbreakable(cursor)
                            || cursor.equals(origin.down()) || isPartOfShelter(cursor)) {
                        continue;
                    }
                    BlockState state = companion.getWorld().getBlockState(cursor);
                    if (!isGatherSource(state)) {
                        continue;
                    }
                    if (CompanionEntity.hasLavaNeighbor(companion.getWorld(), cursor)) {
                        continue;
                    }
                    double distance = companion.squaredDistanceTo(Vec3d.ofCenter(cursor));
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = cursor.toImmutable();
                    }
                }
            }
        }
        return best;
    }

    /** Never mine blocks that belong to the shelter currently being built. */
    private boolean isPartOfShelter(BlockPos pos) {
        if (site == null) {
            return false;
        }
        int dx = pos.getX() - site.origin.getX();
        int dz = pos.getZ() - site.origin.getZ();
        int dy = pos.getY() - site.origin.getY();
        return dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE
                && dy >= 0 && dy <= WALL_HEIGHT + ROOF_HEIGHT;
    }

    /** Logs are best; dirt, sand and gravel can be dug without any tool. */
    private static boolean isGatherSource(BlockState state) {
        if (state.isIn(BlockTags.LOGS)) {
            return true;
        }
        return state.isOf(Blocks.DIRT) || state.isOf(Blocks.GRASS_BLOCK)
                || state.isOf(Blocks.COARSE_DIRT) || state.isOf(Blocks.SAND)
                || state.isOf(Blocks.RED_SAND) || state.isOf(Blocks.GRAVEL)
                || state.isOf(Blocks.STONE) || state.isOf(Blocks.ANDESITE)
                || state.isOf(Blocks.DIORITE) || state.isOf(Blocks.GRANITE);
    }

    // ------------------------------------------------------------------
    // Chests: withdraw only deposited quantities or an exact permission grant
    // ------------------------------------------------------------------

    private void tryChest(int missing) {
        if (chestTarget == null || !isContainer(chestTarget)) {
            chestTarget = findChest();
        }
        if (chestTarget == null) {
            if (messageCooldown <= 0) {
                messageCooldown = 1200;
                CompanionDialogue.chestEmpty(companion);
            }
            companion.setShelterSupply(CompanionEntity.ShelterSupply.GATHER);
            return;
        }
        Inventory chest = chestInventory(chestTarget);
        if (chest == null) {
            chestTarget = null;
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(chestTarget)) > 9.0) {
            companion.getNavigation().startMovingTo(chestTarget.getX() + 0.5,
                    chestTarget.getY(), chestTarget.getZ() + 0.5, 1.1);
            return;
        }
        int wanted = Math.max(0, missing - companion.countBuildingBlocks());
        int taken = companion.storage().withdraw(chestTarget, CompanionEntity::isBuildingMaterial, wanted);
        if (taken > 0) {
            companion.setShelterSupply(CompanionEntity.ShelterSupply.NONE);
            chestTarget = null;
        } else if (companion.isChestDenied(companion.storage().canonical(chestTarget))) {
            companion.setShelterSupply(CompanionEntity.ShelterSupply.GATHER);
            chestTarget = null;
        }
    }

    @Nullable
    private BlockPos findChest() {
        BlockPos origin = companion.getBlockPos();
        for (BlockPos pos : BlockPos.iterate(origin.add(-CHEST_RADIUS, -5, -CHEST_RADIUS),
                origin.add(CHEST_RADIUS, 5, CHEST_RADIUS))) {
            if (!isContainer(pos) || companion.isChestDenied(pos)) {
                continue;
            }
            Inventory chest = chestInventory(pos);
            if (chest == null) {
                continue;
            }
            for (int slot = 0; slot < chest.size(); slot++) {
                if (CompanionEntity.isBuildingMaterial(chest.getStack(slot))) {
                    return pos.toImmutable();
                }
            }
        }
        return null;
    }

    private boolean isContainer(BlockPos pos) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        BlockState state = world.getBlockState(pos);
        return state.isOf(Blocks.CHEST) || state.isOf(Blocks.TRAPPED_CHEST)
                || state.isOf(Blocks.BARREL);
    }

    @Nullable
    private Inventory chestInventory(BlockPos pos) {
        return companion.getInventoryAt(pos);
    }

    // ------------------------------------------------------------------
    // Building, one block at a time like a player
    // ------------------------------------------------------------------

    private void buildOneBlock(int missing) {
        if (placeCooldown > 0) {
            placeCooldown--;
            return;
        }
        if (layerPause > 0) {
            layerPause--;
            return;
        }
        BlockPos target = nextBlueprintPos();
        if (target == null) {
            completeShelter();
            return;
        }
        Vec3d center = Vec3d.ofCenter(target);

        if (isInsideShelter(companion.getBlockPos())) {
            // A player never walls themselves in: walk out through the doorway first.
            if (moveIntoReach(target)) {
                companion.getLookControl().lookAt(center.x, center.y, center.z);
            }
            return;
        }
        if (companion.getEyePos().squaredDistanceTo(center) > REACH * REACH) {
            aimTicks = 0;
            if (moveIntoReach(target)) {
                companion.getLookControl().lookAt(center.x, center.y, center.z);
            }
            return;
        }
        if (!companion.isOnGround() || companion.isTouchingWater()) {
            return;
        }
        companion.getLookControl().lookAt(center.x, center.y, center.z);
        // Aim for a moment, then place a single block.
        if (aimTicks < AIM_TICKS) {
            aimTicks++;
            return;
        }
        if (!placeBlock(target)) {
            askForMaterials(missing);
            return;
        }
        aimTicks = 0;
        if (lastPlacedY != target.getY()) {
            lastPlacedY = target.getY();
            // A short breather between courses, like a player stepping back to look.
            layerPause = 14 + companion.getRandom().nextInt(14);
        }
        placeCooldown = 5 + companion.getRandom().nextInt(8);
        repathCooldown = 0;
    }

    @Nullable
    private BlockPos nextBlueprintPos() {
        if (site == null) {
            return null;
        }
        for (BlockPos pos : site.blocks) {
            if (canBuildAt(companion.getWorld().getBlockState(pos))) {
                return pos;
            }
        }
        return null;
    }

    /** Walks toward a stand spot outside the walls that can reach {@code target}. */
    private boolean moveIntoReach(BlockPos target) {
        if (repathCooldown > 0) {
            repathCooldown--;
            return false;
        }
        for (Vec3d spot : standSpots(target)) {
            if (companion.getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.1)) {
                repathCooldown = 10;
                return true;
            }
        }
        repathCooldown = 20;
        return false;
    }

    /**
     * Spots one and two blocks outside the footprint, nearest to the target
     * first, so the companion can reach the walls and stepped roof on foot.
     */
    private List<Vec3d> standSpots(BlockPos target) {
        List<Vec3d> spots = new ArrayList<>(8);
        if (site == null) {
            return spots;
        }
        BlockPos origin = site.origin;
        for (int out = 1; out <= 2; out++) {
            addStandSpot(spots, new BlockPos(origin.getX() - out, origin.getY() + 1,
                    target.getZ()));
            addStandSpot(spots, new BlockPos(origin.getX() + SIZE - 1 + out,
                    origin.getY() + 1, target.getZ()));
            addStandSpot(spots, new BlockPos(target.getX(), origin.getY() + 1,
                    origin.getZ() - out));
            addStandSpot(spots, new BlockPos(target.getX(), origin.getY() + 1,
                    origin.getZ() + SIZE - 1 + out));
        }
        Vec3d center = Vec3d.ofCenter(target);
        spots.sort((left, right) -> Double.compare(left.squaredDistanceTo(center),
                right.squaredDistanceTo(center)));
        return spots;
    }

    private void addStandSpot(List<Vec3d> spots, BlockPos pos) {
        if (canStandAt(pos)) {
            Vec3d spot = Vec3d.ofBottomCenter(pos);
            for (Vec3d existing : spots) {
                if (existing.squaredDistanceTo(spot) < 0.01) {
                    return;
                }
            }
            spots.add(spot);
        }
    }

    private boolean canStandAt(BlockPos pos) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        BlockPos floor = pos.down();
        BlockState ground = world.getBlockState(floor);
        return (feet.isAir() || feet.isReplaceable())
                && (head.isAir() || head.isReplaceable())
                && ground.isSolidBlock(world, floor)
                && ground.getFluidState().isEmpty()
                && feet.getFluidState().isEmpty()
                && head.getFluidState().isEmpty()
                && !CompanionEntity.hasLavaNeighbor(world, pos);
    }

    private boolean placeBlock(BlockPos pos) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ItemStack block = companion.takeBuildingBlock();
        if (block == null) {
            return false;
        }
        if (!(block.getItem() instanceof BlockItem blockItem)) {
            addBack(block);
            return false;
        }
        BlockState placed = blockItem.getBlock().getDefaultState();
        if (!placed.isSolidBlock(world, pos)) {
            addBack(block);
            return false;
        }
        world.setBlockState(pos, placed, Block.NOTIFY_ALL);
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                placed.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.8F,
                0.85F + companion.getRandom().nextFloat() * 0.3F);
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, placed),
                pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                6, 0.25, 0.25, 0.25, 0.01);
        companion.swingHand(Hand.MAIN_HAND, true);
        return true;
    }

    private void addBack(ItemStack stack) {
        ItemStack remainder = companion.addToInventory(stack);
        if (!remainder.isEmpty()) {
            companion.dropStack(remainder);
        }
    }

    private boolean canBuildAt(BlockState state) {
        if (state.isAir()) {
            return true;
        }
        return state.isReplaceable() && state.getFluidState().isEmpty();
    }

    private int countMissingBlocks() {
        int missing = 0;
        for (BlockPos pos : site.blocks) {
            if (canBuildAt(companion.getWorld().getBlockState(pos))) {
                missing++;
            }
        }
        return missing;
    }

    private void completeShelter() {
        if (site == null) {
            return;
        }
        if (companion.getHomePos() == null) {
            companion.setHomePos(site.origin);
        }
        companion.addVillageHouse(site.origin);
        companion.setShelterBuildOrigin(null);
        companion.setShelterDoorSide(null);
        companion.setShelterSupply(CompanionEntity.ShelterSupply.NONE);
        if (!announcedComplete) {
            announcedComplete = true;
            CompanionDialogue.shelterDone(companion);
        }
        site = null;
        nextHousePause = 240;
        aimTicks = 0;
        repathCooldown = 0;
        layerPause = 0;
        lastPlacedY = Integer.MIN_VALUE;
    }

    @Override
    public void stop() {
        clearGatherState();
        aimTicks = 0;
        repathCooldown = 0;
        companion.getNavigation().stop();
    }

    private void clearGatherState() {
        gatherTarget = null;
        gatherProgress = 0;
    }

    private boolean isInsideShelter(BlockPos pos) {
        if (site == null) {
            return false;
        }
        int dx = pos.getX() - site.origin.getX();
        int dz = pos.getZ() - site.origin.getZ();
        int dy = pos.getY() - site.origin.getY();
        return dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE
                && dy >= 0 && dy <= WALL_HEIGHT;
    }

    // ------------------------------------------------------------------
    // Site selection and blueprint (persistent village expansion)
    // ------------------------------------------------------------------

    @Nullable
    private Site findSite(PlayerEntity owner) {
        List<BlockPos> built = companion.getVillageHouses();
        if (!built.isEmpty()) {
            Site nextPlot = findNextVillagePlot(owner, built);
            if (nextPlot != null) {
                return nextPlot;
            }
        }
        BlockPos origin = companion.getBlockPos();
        Site best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz > SEARCH_RADIUS * SEARCH_RADIUS) {
                    continue;
                }
                int groundY = findGroundLevel(origin.getX() + dx, origin.getZ() + dz);
                if (groundY == Integer.MIN_VALUE) {
                    continue;
                }
                BlockPos corner = new BlockPos(origin.getX() + dx, groundY, origin.getZ() + dz);
                if (footprintContains(owner.getBlockPos(), corner) || overlapsExistingHouses(corner)) {
                    // Do not bury the owner or overlap an existing village house.
                    continue;
                }
                Site candidate = buildSite(corner, owner, true, null);
                if (candidate == null) {
                    continue;
                }
                double distance = companion.squaredDistanceTo(candidate.center());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
        }
        return best;
    }

    /** Expands the village outward in an orderly grid from previously built houses. */
    @Nullable
    private Site findNextVillagePlot(PlayerEntity owner, List<BlockPos> built) {
        int[][] offsets = {
                {8, 0}, {-8, 0}, {0, 8}, {0, -8},
                {8, 8}, {-8, 8}, {8, -8}, {-8, -8}
        };
        for (int index = built.size() - 1; index >= 0; index--) {
            BlockPos baseHouse = built.get(index);
            for (int[] off : offsets) {
                int x = baseHouse.getX() + off[0];
                int z = baseHouse.getZ() + off[1];
                int groundY = findGroundLevel(x, z);
                if (groundY == Integer.MIN_VALUE) {
                    continue;
                }
                BlockPos corner = new BlockPos(x, groundY, z);
                if (footprintContains(owner.getBlockPos(), corner)
                        || overlapsExistingHouses(corner)
                        || !companion.withinWorkArea(corner)) {
                    continue;
                }
                Site candidate = buildSite(corner, owner, true, null);
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private boolean overlapsExistingHouses(BlockPos corner) {
        for (BlockPos existing : companion.getVillageHouses()) {
            if (Math.abs(corner.getX() - existing.getX()) < SIZE + 2
                    && Math.abs(corner.getZ() - existing.getZ()) < SIZE + 2) {
                return true;
            }
        }
        return false;
    }

    private int findGroundLevel(int x, int z) {
        int startY = companion.getBlockPos().getY() + 2;
        for (int y = startY; y >= startY - 6; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = companion.getWorld().getBlockState(pos);
            if (!state.isSolidBlock(companion.getWorld(), pos)
                    || !state.getFluidState().isEmpty()) {
                continue;
            }
            if (isClearAbove(pos.up(), WALL_HEIGHT + ROOF_HEIGHT)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private boolean isClearAbove(BlockPos pos, int height) {
        for (int index = 0; index < height; index++) {
            BlockState state = companion.getWorld().getBlockState(pos.up(index));
            if (!state.isAir() && !state.isReplaceable()) {
                return false;
            }
            if (!state.getFluidState().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean footprintContains(BlockPos pos, BlockPos corner) {
        int dx = pos.getX() - corner.getX();
        int dz = pos.getZ() - corner.getZ();
        int dy = pos.getY() - corner.getY();
        return dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE
                && dy >= 0 && dy <= WALL_HEIGHT + ROOF_HEIGHT;
    }

    /** Builds the blueprint at a corner, or returns null when the ground is uneven. */
    @Nullable
    private Site buildSite(BlockPos corner, PlayerEntity owner, boolean checkClear,
                           @Nullable Direction forcedDoorSide) {
        int groundY = corner.getY();
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                BlockPos floor = corner.add(x, 0, z);
                BlockState state = companion.getWorld().getBlockState(floor);
                if (!state.isSolidBlock(companion.getWorld(), floor)
                        || !state.getFluidState().isEmpty()) {
                    return null;
                }
                if (checkClear
                        && !isClearAbove(floor.up(), WALL_HEIGHT + ROOF_HEIGHT)) {
                    return null;
                }
            }
        }
        Direction doorSide = forcedDoorSide;
        if (doorSide == null || !doorSide.getAxis().isHorizontal()) {
            double centerX = corner.getX() + (SIZE - 1) / 2.0;
            double centerZ = corner.getZ() + (SIZE - 1) / 2.0;
            double ox = owner.getX() - centerX;
            double oz = owner.getZ() - centerZ;
            if (Math.abs(ox) >= Math.abs(oz)) {
                doorSide = ox >= 0 ? Direction.EAST : Direction.WEST;
            } else {
                doorSide = oz >= 0 ? Direction.SOUTH : Direction.NORTH;
            }
        }
        int middle = SIZE / 2;
        int doorX;
        int doorZ;
        if (doorSide.getAxis() == Direction.Axis.X) {
            doorX = doorSide == Direction.EAST ? SIZE - 1 : 0;
            doorZ = middle;
        } else {
            doorZ = doorSide == Direction.SOUTH ? SIZE - 1 : 0;
            doorX = middle;
        }

        List<int[]> ring = new ArrayList<>();
        for (int x = 0; x < SIZE; x++) {
            ring.add(new int[]{x, 0});
        }
        for (int z = 1; z < SIZE; z++) {
            ring.add(new int[]{SIZE - 1, z});
        }
        for (int x = SIZE - 2; x >= 0; x--) {
            ring.add(new int[]{x, SIZE - 1});
        }
        for (int z = SIZE - 2; z >= 1; z--) {
            ring.add(new int[]{0, z});
        }

        List<BlockPos> blocks = new ArrayList<>();
        // Two courses of walls, bottom first, with a doorway and three windows.
        for (int y = 1; y <= WALL_HEIGHT; y++) {
            for (int[] cell : ring) {
                int x = cell[0];
                int z = cell[1];
                boolean door = x == doorX && z == doorZ;
                boolean window = y == WALL_HEIGHT && !door && isWallMiddle(x, z);
                if (door || window) {
                    continue;
                }
                blocks.add(new BlockPos(corner.getX() + x, groundY + y, corner.getZ() + z));
            }
        }
        // Eaves cover the whole footprint.
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                blocks.add(new BlockPos(corner.getX() + x, groundY + WALL_HEIGHT + 1,
                        corner.getZ() + z));
            }
        }
        // Stepped gable roof: a three-wide strip, then a one-wide ridge.
        if (doorSide.getAxis() == Direction.Axis.X) {
            for (int z = 0; z < SIZE; z++) {
                for (int x = 1; x <= SIZE - 2; x++) {
                    blocks.add(new BlockPos(corner.getX() + x,
                            groundY + WALL_HEIGHT + 2, corner.getZ() + z));
                }
            }
            for (int z = 0; z < SIZE; z++) {
                blocks.add(new BlockPos(corner.getX() + middle,
                        groundY + WALL_HEIGHT + 3, corner.getZ() + z));
            }
        } else {
            for (int x = 0; x < SIZE; x++) {
                for (int z = 1; z <= SIZE - 2; z++) {
                    blocks.add(new BlockPos(corner.getX() + x,
                            groundY + WALL_HEIGHT + 2, corner.getZ() + z));
                }
            }
            for (int x = 0; x < SIZE; x++) {
                blocks.add(new BlockPos(corner.getX() + x,
                        groundY + WALL_HEIGHT + 3, corner.getZ() + middle));
            }
        }
        return new Site(corner, doorSide, doorX, doorZ, blocks);
    }

    /** The middle of a wall carries the doorway or a window. */
    private static boolean isWallMiddle(int x, int z) {
        int middle = SIZE / 2;
        return (x == 0 || x == SIZE - 1) && z == middle
                || (z == 0 || z == SIZE - 1) && x == middle;
    }

    private record Site(BlockPos origin, Direction doorSide, int doorX, int doorZ,
                        List<BlockPos> blocks) {
        Vec3d center() {
            return new Vec3d(origin.getX() + SIZE / 2.0, origin.getY() + 1.0,
                    origin.getZ() + SIZE / 2.0);
        }
    }
}
