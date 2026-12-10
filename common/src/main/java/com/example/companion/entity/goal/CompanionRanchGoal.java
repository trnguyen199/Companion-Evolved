package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionTask;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Animal husbandry. The companion finds a herd, brings the right breeding food
 * to lure the animals with, and either walks them into an existing fenced pen
 * (opening and closing its gate) or builds a new fence pen around them, one
 * block at a time like a player. Inside the pen it feeds pairs of adults so
 * vanilla breeding happens, and once the herd grows past six adults it culls
 * the extra ones with a sword, always leaving at least six to keep breeding.
 */
public final class CompanionRanchGoal extends Goal {
    private static final int PEN_RADIUS = 3;
    private static final int MAX_ADULTS = 6;
    private static final double REACH = 4.5;
    private static final int SEARCH_RADIUS = 24;
    private static final int PEN_SCAN_INTERVAL = 40;
    private static final int BUILD_PAUSE_MIN = 4;
    private static final int BUILD_PAUSE_SPREAD = 5;
    private static final int AIM_TICKS = 2;
    private static final int TRANSPORT_TIMEOUT = 1200;
    private static final List<Item> FOODS = List.of(
            Items.WHEAT, Items.CARROT, Items.POTATO, Items.BEETROOT,
            Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.MELON_SEEDS,
            Items.PUMPKIN_SEEDS, Items.HAY_BLOCK);

    private final CompanionEntity companion;

    @Nullable
    private Pen pen;
    @Nullable
    private Item foodItem;
    @Nullable
    private AnimalEntity transportTarget;
    private boolean transportLeashed;
    private int transportTicks;
    private boolean wantGateClosed;

    private int scanCooldown;
    private int messageCooldown;
    private long messageAt;
    private long nextBreedCheck;
    private long nextFoodAsk;
    private boolean announcedStart;
    private boolean announcedPen;
    private boolean announcedCull;

    @Nullable
    private BlockPos buildCenter;
    @Nullable
    private BlockPos buildGate;
    private Direction buildGateFacing = Direction.NORTH;
    private final List<BlockPos> buildFences = new ArrayList<>();
    private int placeCooldown;
    private int aimTicks;
    private int repathCooldown;

    @Nullable
    private BlockPos gatherBlock;
    private Predicate<BlockState> gatherFilter = state -> false;
    private int gatherProgress;
    private int gatherRepath;

    private int feedCooldown;
    private int cullCooldown;
    private long nextCollectAt;

    public CompanionRanchGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.getTask() != CompanionTask.RANCH
                || companion.getTarget() != null || companion.getHazardCooldown() > 0
                || companion.isSleeping() || companion.isFleeing() || !companion.ownerIsNearby()) {
            return false;
        }
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getTask() != CompanionTask.RANCH || companion.getTarget() != null
                || companion.getHazardCooldown() > 0 || companion.isSleeping()
                || companion.isFleeing() || !companion.ownerIsNearby()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        return owner == null || companion.squaredDistanceTo(owner) <= 64.0 * 64.0;
    }

    @Override
    public void start() {
        placeCooldown = 0;
        aimTicks = 0;
        repathCooldown = 0;
        transportTicks = 0;
        transportLeashed = false;
        if (!announcedStart) {
            announcedStart = true;
            CompanionDialogue.say(companion,
                    "Tôi bắt đầu chăn nuôi: sẽ tìm con vật, cầm thức ăn dụ nó và làm chuồng.",
                    "I am starting animal care: I will find animals, lure them with their food and build a pen.");
        }
    }

    @Override
    public void tick() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        long now = world.getTime();
        if (messageCooldown > 0) {
            messageCooldown--;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
        }
        collectDrops(now);

        if (pen == null) {
            if (!resolvePen()) {
                tickBuildPen();
            }
            return;
        }
        if (transportTarget != null || wantGateClosed) {
            tickTransport(now);
            return;
        }
        List<AnimalEntity> inside = animalsInside();
        int adults = countAdults(inside);
        if (adults >= 2 && adults <= MAX_ADULTS) {
            foodItem = chooseFood(inside);
        }
        if (manageWorkGate(inside, adults)) {
            return;
        }
        if (adults > MAX_ADULTS) {
            tickCull(inside, now);
            return;
        }
        if (adults < 2) {
            AnimalEntity candidate = findTransportCandidate();
            if (candidate != null) {
                beginTransport(candidate);
            } else if (now >= messageAt) {
                say("Tôi cần ít nhất 2 con vật nuôi trong chuồng để chúng sinh sản.",
                        "I need at least two animals in the pen so they can breed.", 1200);
            }
            return;
        }
        if (ensureFood(inside)) {
            tickFeed(inside, now);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        gatherBlock = null;
        gatherProgress = 0;
        aimTicks = 0;
        repathCooldown = 0;
        if (transportTarget != null) {
            releaseLead(transportTarget);
            transportTarget = null;
        }
        if (wantGateClosed) {
            if (pen != null && !pen.inside(companion.getBlockPos())) {
                setGate(false);
            }
            wantGateClosed = false;
        } else if (pen != null && !pen.inside(companion.getBlockPos())) {
            // Never leave the herd's gate standing open after the job pauses.
            setGate(false);
        }
    }

    // ------------------------------------------------------------------
    // Pen discovery
    // ------------------------------------------------------------------

    /** Returns true when a usable pen is known, setting {@link #pen}. */
    private boolean resolvePen() {
        if (pen != null) {
            return true;
        }
        BlockPos saved = companion.getRanchPenPos();
        if (saved != null) {
            Pen detected = detectPen(saved);
            if (detected != null) {
                pen = detected;
                return true;
            }
            companion.setRanchPenPos(null);
        }
        if (scanCooldown > 0) {
            return false;
        }
        scanCooldown = PEN_SCAN_INTERVAL;
        Pen found = findNearbyPen();
        if (found == null) {
            return false;
        }
        pen = found;
        companion.setRanchPenPos(found.gate());
        announcePen(found);
        return true;
    }

    @Nullable
    private Pen findNearbyPen() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockPos origin = companion.getBlockPos();
        Pen best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(origin.add(-SEARCH_RADIUS, -6, -SEARCH_RADIUS),
                origin.add(SEARCH_RADIUS, 6, SEARCH_RADIUS))) {
            if (!world.isChunkLoaded(pos) || !companion.withinWorkArea(pos)) {
                continue;
            }
            if (!(world.getBlockState(pos).getBlock() instanceof FenceGateBlock)) {
                continue;
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance >= bestDistance) {
                continue;
            }
            Pen candidate = detectPen(pos);
            if (candidate != null) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * Floods the walkable floor next to a gate and keeps the region only when it
     * is fully enclosed; an open field escapes the search bound and is rejected.
     */
    @Nullable
    private Pen detectPen(BlockPos gate) {
        if (!(companion.getWorld() instanceof ServerWorld world)
                || !world.isChunkLoaded(gate)
                || !(world.getBlockState(gate).getBlock() instanceof FenceGateBlock)) {
            return null;
        }
        Pen best = null;
        for (Direction side : Direction.Type.HORIZONTAL) {
            BlockPos start = gate.offset(side);
            if (!world.isChunkLoaded(start)) {
                continue;
            }
            Set<BlockPos> interior = floodInterior(start, gate);
            if (interior == null || interior.size() < 9) {
                continue;
            }
            if (best != null && interior.size() >= best.interior().size()) {
                continue;
            }
            BlockPos center = interiorCenter(interior, gate.getY());
            if (center == null) {
                continue;
            }
            best = new Pen(gate.toImmutable(), side, Set.copyOf(interior), center,
                    interiorBox(interior, gate.getY()), gate.getY());
        }
        return best;
    }

    @Nullable
    private Set<BlockPos> floodInterior(BlockPos start, BlockPos gate) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        int y = gate.getY();
        BlockPos origin = new BlockPos(start.getX(), y, start.getZ());
        if (!walkableInterior(origin, y)) {
            return null;
        }
        Set<BlockPos> visited = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        visited.add(origin);
        queue.add(origin);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (Direction dir : Direction.Type.HORIZONTAL) {
                BlockPos next = pos.offset(dir);
                if (next.equals(gate) || visited.contains(next)) {
                    continue;
                }
                if (Math.abs(next.getX() - origin.getX()) > 14
                        || Math.abs(next.getZ() - origin.getZ()) > 14) {
                    return null;
                }
                BlockState state = world.getBlockState(next);
                if (!walkableInterior(next, y)) {
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        return null;
                    }
                    continue;
                }
                visited.add(next);
                queue.add(next);
                if (visited.size() > 196) {
                    return null;
                }
            }
        }
        return visited;
    }

    private boolean walkableInterior(BlockPos pos, int y) {
        ServerWorld world = (ServerWorld) companion.getWorld();
        BlockPos feet = new BlockPos(pos.getX(), y, pos.getZ());
        BlockState state = world.getBlockState(feet);
        BlockState floor = world.getBlockState(feet.down());
        return (state.isAir() || (state.isReplaceable() && state.getFluidState().isEmpty()))
                && floor.isSolidBlock(world, feet.down())
                && floor.getFluidState().isEmpty()
                && !CompanionEntity.hasLavaNeighbor(world, feet);
    }

    @Nullable
    private BlockPos interiorCenter(Set<BlockPos> cells, int y) {
        int sumX = 0;
        int sumZ = 0;
        for (BlockPos pos : cells) {
            sumX += pos.getX();
            sumZ += pos.getZ();
        }
        BlockPos guess = new BlockPos(Math.round(sumX / (float) cells.size()), y,
                Math.round(sumZ / (float) cells.size()));
        if (cells.contains(guess)) {
            return guess;
        }
        BlockPos nearest = null;
        double best = Double.MAX_VALUE;
        for (BlockPos pos : cells) {
            double distance = pos.getSquaredDistance(guess);
            if (distance < best) {
                best = distance;
                nearest = pos;
            }
        }
        return nearest == null ? null : nearest.toImmutable();
    }

    private Box interiorBox(Set<BlockPos> cells, int y) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : cells) {
            minX = Math.min(minX, pos.getX());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        return new Box(minX, y, minZ, maxX + 1.0, y + 2.0, maxZ + 1.0);
    }

    // ------------------------------------------------------------------
    // Building a pen around the herd
    // ------------------------------------------------------------------

    private void tickBuildPen() {
        if (buildCenter == null || buildGate == null) {
            if (!planPen()) {
                return;
            }
        }
        int missingFences = countMissingFences();
        int missingGates = countMissingGates();
        if (missingFences == 0 && missingGates == 0) {
            finishBuilding();
            return;
        }
        if (!ensureFenceKit(missingFences, missingGates)) {
            gatherWood();
            return;
        }
        placeNextBlueprintBlock();
    }

    private boolean planPen() {
        AnimalEntity anchorAnimal = findNearestAnimal(null, 20);
        BlockPos anchor = anchorAnimal != null ? anchorAnimal.getBlockPos()
                : companion.getHomePos() != null ? companion.getHomePos() : companion.getBlockPos();
        BlockPos center = findFlatCenter(anchor);
        if (center == null) {
            center = findFlatCenter(companion.getBlockPos());
        }
        if (center == null) {
            say("Tôi cần một khoảng đất phẳng rộng 7×7 để làm chuồng.",
                    "I need a flat 7x7 patch of ground for the pen.", 1200);
            return false;
        }
        Direction side = gateSide(center);
        buildCenter = center;
        buildGate = center.offset(side, PEN_RADIUS);
        buildGateFacing = side;
        buildFences.clear();
        for (int dx = -PEN_RADIUS; dx <= PEN_RADIUS; dx++) {
            for (int dz = -PEN_RADIUS; dz <= PEN_RADIUS; dz++) {
                if (Math.abs(dx) != PEN_RADIUS && Math.abs(dz) != PEN_RADIUS) {
                    continue;
                }
                BlockPos pos = center.add(dx, 0, dz);
                if (!pos.equals(buildGate)) {
                    buildFences.add(pos);
                }
            }
        }
        // The gate is left for last so the companion can always step out.
        buildFences.sort((left, right) -> Double.compare(
                left.getSquaredDistance(buildGate), right.getSquaredDistance(buildGate)));
        return true;
    }

    private Direction gateSide(BlockPos center) {
        PlayerEntity owner = companion.getOwner();
        if (owner != null) {
            double dx = owner.getX() - (center.getX() + 0.5);
            double dz = owner.getZ() - (center.getZ() + 0.5);
            if (Math.abs(dx) >= Math.abs(dz)) {
                return dx >= 0 ? Direction.EAST : Direction.WEST;
            }
            return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
        }
        return companion.getHorizontalFacing();
    }

    @Nullable
    private BlockPos findFlatCenter(BlockPos anchor) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        PlayerEntity owner = companion.getOwner();
        for (int dy = 0; dy <= 2; dy++) {
            for (int radius = 0; radius <= 6; radius++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                            continue;
                        }
                        BlockPos center = anchor.add(dx, dy, dz);
                        if (owner != null && footprintContains(owner.getBlockPos(), center)) {
                            continue;
                        }
                        if (isFlatArea(center)) {
                            return center.toImmutable();
                        }
                    }
                }
            }
        }
        return null;
    }

    private boolean isFlatArea(BlockPos center) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        for (int dx = -PEN_RADIUS; dx <= PEN_RADIUS; dx++) {
            for (int dz = -PEN_RADIUS; dz <= PEN_RADIUS; dz++) {
                BlockPos floor = center.add(dx, -1, dz);
                BlockState ground = world.getBlockState(floor);
                if (!ground.isSolidBlock(world, floor) || !ground.getFluidState().isEmpty()) {
                    return false;
                }
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos pos = center.add(dx, dy, dz);
                    BlockState state = world.getBlockState(pos);
                    if (!state.isAir() && !(state.isReplaceable() && state.getFluidState().isEmpty())) {
                        return false;
                    }
                }
                if (CompanionEntity.hasLavaNeighbor(world, center.add(dx, 0, dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean footprintContains(BlockPos pos, BlockPos center) {
        return Math.abs(pos.getX() - center.getX()) <= PEN_RADIUS
                && Math.abs(pos.getZ() - center.getZ()) <= PEN_RADIUS
                && Math.abs(pos.getY() - center.getY()) <= 2;
    }

    private int countMissingFences() {
        int missing = 0;
        for (BlockPos pos : buildFences) {
            if (needsFence(pos)) {
                missing++;
            }
        }
        return missing;
    }

    private int countMissingGates() {
        if (buildGate == null) {
            return 0;
        }
        BlockState state = companion.getWorld().getBlockState(buildGate);
        return state.getBlock() instanceof FenceGateBlock ? 0 : 1;
    }

    private boolean needsFence(BlockPos pos) {
        BlockState state = companion.getWorld().getBlockState(pos);
        return state.isAir() || (state.isReplaceable() && state.getFluidState().isEmpty());
    }

    /** Crafts fences and a gate from planks and sticks when the pack is short. */
    private boolean ensureFenceKit(int missingFences, int missingGates) {
        int fences = companion.countMatching(stack -> stack.isIn(ItemTags.FENCES));
        int gates = companion.countMatching(stack -> stack.isIn(ItemTags.FENCE_GATES));
        if (fences >= missingFences && gates >= missingGates) {
            return true;
        }
        boolean crafted = false;
        int needFences = Math.max(0, missingFences - fences);
        if (needFences > 0) {
            int batches = (needFences + 2) / 3;
            if (companion.ensureSticks(batches * 2) && companion.ensurePlanks(batches * 4)) {
                companion.removeMatching(stack -> stack.isIn(ItemTags.PLANKS), batches * 4);
                companion.removeMatching(stack -> stack.isOf(Items.STICK), batches * 2);
                companion.giveItem(new ItemStack(Items.OAK_FENCE, batches * 3));
                crafted = true;
            }
        }
        if (gates < missingGates) {
            if (companion.ensureSticks(4) && companion.ensurePlanks(2)) {
                companion.removeMatching(stack -> stack.isIn(ItemTags.PLANKS), 2);
                companion.removeMatching(stack -> stack.isOf(Items.STICK), 4);
                companion.giveItem(new ItemStack(Items.OAK_FENCE_GATE));
                crafted = true;
            }
        }
        if (crafted) {
            if (companion.getWorld() instanceof ServerWorld world) {
                world.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                        SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.PLAYERS, 0.4F, 1.0F);
            }
        }
        return companion.countMatching(stack -> stack.isIn(ItemTags.FENCES)) >= missingFences
                && companion.countMatching(stack -> stack.isIn(ItemTags.FENCE_GATES)) >= missingGates;
    }

    private void gatherWood() {
        if (!tickGather(state -> state.isIn(BlockTags.LOGS), 20)) {
            if (companion.getWorld().getTime() >= messageAt) {
                say("Tôi cần gỗ để làm hàng rào và cổng chuồng.",
                        "I need wood to build fences and a gate.", 1200);
            }
        }
    }

    private void placeNextBlueprintBlock() {
        if (placeCooldown > 0) {
            placeCooldown--;
            return;
        }
        BlockPos target = null;
        boolean gate = false;
        for (BlockPos pos : buildFences) {
            if (needsFence(pos)) {
                target = pos;
                break;
            }
        }
        if (target == null) {
            if (countMissingGates() > 0) {
                target = buildGate;
                gate = true;
            } else {
                finishBuilding();
                return;
            }
        }
        if (target == null) {
            return;
        }
        Vec3d aim = Vec3d.ofCenter(target);
        if (companion.getEyePos().squaredDistanceTo(aim) > REACH * REACH) {
            aimTicks = 0;
            moveIntoReach(target);
            return;
        }
        if (!companion.isOnGround() || companion.isTouchingWater()) {
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(aim.x, aim.y, aim.z);
        if (aimTicks < AIM_TICKS) {
            aimTicks++;
            return;
        }
        if (!placeBlueprintBlock(target, gate)) {
            return;
        }
        aimTicks = 0;
        placeCooldown = BUILD_PAUSE_MIN + companion.getRandom().nextInt(BUILD_PAUSE_SPREAD);
    }

    private boolean placeBlueprintBlock(BlockPos target, boolean gate) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ItemStack stack = takeOne(stackIn -> gate
                ? stackIn.isIn(ItemTags.FENCE_GATES)
                : stackIn.isIn(ItemTags.FENCES));
        if (stack.isEmpty()) {
            return false;
        }
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            giveBack(stack);
            return false;
        }
        BlockState placed = blockItem.getBlock().getDefaultState();
        if (placed.getBlock() instanceof FenceGateBlock) {
            placed = placed.with(FenceGateBlock.FACING, buildGateFacing)
                    .with(FenceGateBlock.OPEN, false);
        }
        BlockState current = world.getBlockState(target);
        if (!current.isAir() && !(current.isReplaceable() && current.getFluidState().isEmpty())) {
            giveBack(stack);
            return false;
        }
        world.setBlockState(target, placed, Block.NOTIFY_ALL);
        world.playSound(null, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5,
                placed.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.8F,
                0.85F + companion.getRandom().nextFloat() * 0.3F);
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, placed),
                target.getX() + 0.5, target.getY() + 0.6, target.getZ() + 0.5,
                6, 0.25, 0.25, 0.25, 0.01);
        companion.swingHand(Hand.MAIN_HAND, true);
        return true;
    }

    private void finishBuilding() {
        if (buildGate == null) {
            return;
        }
        Pen detected = detectPen(buildGate);
        if (detected == null) {
            // A stray block or a missing piece invalidated the ring; plan again.
            buildCenter = null;
            buildGate = null;
            return;
        }
        pen = detected;
        companion.setRanchPenPos(detected.gate());
        announcePen(detected);
        buildCenter = null;
        buildGate = null;
        buildFences.clear();
        aimTicks = 0;
        placeCooldown = 0;
    }

    private void moveIntoReach(BlockPos target) {
        if (repathCooldown > 0) {
            repathCooldown--;
            return;
        }
        for (BlockPos spot : standSpots(target)) {
            if (companion.getNavigation().startMovingTo(spot.getX() + 0.5, spot.getY(),
                    spot.getZ() + 0.5, 1.1)) {
                repathCooldown = 8;
                return;
            }
        }
        repathCooldown = 16;
    }

    private List<BlockPos> standSpots(BlockPos target) {
        List<BlockPos> spots = new ArrayList<>(4);
        if (buildCenter == null) {
            return spots;
        }
        int dx = target.getX() - buildCenter.getX();
        int dz = target.getZ() - buildCenter.getZ();
        if (dx != 0) {
            addStandSpot(spots, target.offset(dx > 0 ? Direction.EAST : Direction.WEST, 1));
            addStandSpot(spots, target.offset(dx > 0 ? Direction.EAST : Direction.WEST, 2));
        }
        if (dz != 0) {
            addStandSpot(spots, target.offset(dz > 0 ? Direction.SOUTH : Direction.NORTH, 1));
            addStandSpot(spots, target.offset(dz > 0 ? Direction.SOUTH : Direction.NORTH, 2));
        }
        return spots;
    }

    private void addStandSpot(List<BlockPos> spots, BlockPos pos) {
        if (canStandAt(pos) && !spots.contains(pos)) {
            spots.add(pos);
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

    private void announcePen(Pen discovered) {
        if (announcedPen) {
            return;
        }
        announcedPen = true;
        CompanionDialogue.say(companion,
                "Chuồng đã sẵn sàng. Tôi sẽ mở cổng, dắt vật nuôi vào rồi đóng lại.",
                "The pen is ready. I will open the gate, lead the animals in and close it again.");
    }

    // ------------------------------------------------------------------
    // Transporting animals into the pen
    // ------------------------------------------------------------------

    /**
     * A player opens the gate, steps in, closes it, works, then opens it again
     * to leave. Doing the same keeps the herd from slipping out while the
     * companion feeds or culls inside.
     */
    private boolean inDoorway() {
        if (pen == null) {
            return false;
        }
        return companion.getBlockPos().equals(pen.gate())
                || companion.getBoundingBox().expand(0.08).intersects(new Box(pen.gate()));
    }

    private int countHungryAdults(List<AnimalEntity> inside) {
        int count = 0;
        for (AnimalEntity animal : inside) {
            if (!animal.isBaby() && !animal.isInLove() && animal.getBreedingAge() == 0) {
                count++;
            }
        }
        return count;
    }

    private boolean manageWorkGate(List<AnimalEntity> inside, int adults) {
        if (pen == null) {
            return false;
        }
        int hungryAdults = countHungryAdults(inside);
        boolean insideNow = pen.inside(companion.getBlockPos());
        boolean doorway = inDoorway();
        int neededFood = (insideNow || doorway) ? 1 : Math.min(2, Math.max(1, hungryAdults));
        boolean needInside = adults > MAX_ADULTS
                || (adults >= 2 && hungryAdults > 0 && countFood() >= neededFood);
        boolean needOutside = (adults < 2 && findTransportCandidate() != null)
                || (adults >= 2 && hungryAdults > 0 && countFood() < neededFood);
        boolean open = isGateOpen();
        if (needInside) {
            if (!insideNow || doorway) {
                if (!open) {
                    setGate(true);
                    return true;
                }
                Vec3d center = Vec3d.ofBottomCenter(pen.center());
                if (companion.squaredDistanceTo(center) > 2.25 || doorway) {
                    if (--repathCooldown <= 0) {
                        repathCooldown = 10;
                        companion.getNavigation().startMovingTo(pen.center().getX() + 0.5,
                                pen.center().getY(), pen.center().getZ() + 0.5, 1.1);
                    }
                    if (doorway || companion.squaredDistanceTo(Vec3d.ofBottomCenter(pen.gate())) <= 2.25) {
                        Vec3d step = center.subtract(companion.getPos());
                        double horiz = Math.hypot(step.x, step.z);
                        if (horiz > 0.1) {
                            companion.setVelocity(step.x / horiz * 0.18,
                                    companion.getVelocity().y, step.z / horiz * 0.18);
                        }
                    }
                    return true;
                }
                return false;
            }
            if (open) {
                setGate(false);
                return true;
            }
            return false;
        }
        if (needOutside && (insideNow || doorway)) {
            if (!open) {
                setGate(true);
                return true;
            }
            BlockPos out = pen.gate().offset(pen.inward().getOpposite(), 2);
            if (!canStandAt(out)) {
                out = pen.gate().offset(pen.inward().getOpposite());
            }
            Vec3d outPos = Vec3d.ofBottomCenter(out);
            if (companion.squaredDistanceTo(outPos) > 1.5 || insideNow || doorway) {
                if (--repathCooldown <= 0) {
                    repathCooldown = 10;
                    companion.getNavigation().startMovingTo(out.getX() + 0.5, out.getY(),
                            out.getZ() + 0.5, 1.1);
                }
                if (insideNow || doorway || companion.squaredDistanceTo(Vec3d.ofBottomCenter(pen.gate())) <= 2.5) {
                    Vec3d step = outPos.subtract(companion.getPos());
                    double horiz = Math.hypot(step.x, step.z);
                    if (horiz > 0.1) {
                        companion.setVelocity(step.x / horiz * 0.18,
                                companion.getVelocity().y, step.z / horiz * 0.18);
                    }
                }
                return true;
            }
            return false;
        }
        if (open && !doorway) {
            setGate(false);
            return true;
        }
        return false;
    }

    private boolean hasHungryAnimal(List<AnimalEntity> inside) {
        for (AnimalEntity animal : inside) {
            if (!animal.isBaby() && !animal.isInLove() && animal.getBreedingAge() == 0) {
                return true;
            }
        }
        return false;
    }

    private boolean isGateOpen() {
        if (pen == null) {
            return false;
        }
        BlockState state = companion.getWorld().getBlockState(pen.gate());
        return state.getBlock() instanceof FenceGateBlock && state.get(FenceGateBlock.OPEN);
    }

    private void beginTransport(AnimalEntity animal) {
        foodItem = foodFor(animal);
        boolean hasFood = ensureHeldFood();
        boolean hasLead = companion.hasItem(Items.LEAD)
                || (companion.countItem(Items.STRING) >= 4
                && companion.countItem(Items.SLIME_BALL) >= 1);
        if (!hasFood && !hasLead) {
            acquireFood();
            return;
        }
        // Reach the animal before attaching a lead or beginning the lure.
        if (companion.squaredDistanceTo(animal) > 2.5 * 2.5) {
            if (--repathCooldown <= 0) {
                repathCooldown = 10;
                companion.getNavigation().startMovingTo(animal, 1.1);
            }
            return;
        }
        transportTarget = animal;
        transportTicks = 0;
        transportLeashed = false;
        wantGateClosed = false;
        setGate(true);
        if (tryAttachLead(animal)) {
            transportLeashed = true;
        }
    }

    private void tickTransport(long now) {
        if (wantGateClosed) {
            tryCloseGate();
            return;
        }
        AnimalEntity animal = transportTarget;
        if (animal == null || !animal.isAlive() || animal.isRemoved()) {
            endTransport(false);
            return;
        }
        if (pen == null) {
            endTransport(false);
            return;
        }
        if (pen.inside(animal.getBlockPos())) {
            endTransport(true);
            return;
        }
        transportTicks++;
        if (transportTicks > TRANSPORT_TIMEOUT) {
            endTransport(false);
            say("Tôi chưa dắt được con vật vào chuồng, sẽ thử lại sau.",
                    "I could not lead that animal into the pen yet; I will try again later.", 600);
            return;
        }
        setGate(true);
        if (foodItem == null) {
            foodItem = foodFor(animal);
        }
        if (!ensureHeldFood() && !transportLeashed) {
            endTransport(false);
            return;
        }
        Vec3d lure = Vec3d.ofCenter(pen.center());
        double animalDistance = companion.squaredDistanceTo(animal);
        if (animalDistance > 10.0 * 10.0) {
            // The animal fell behind; walk back to it instead of abandoning it.
            if (--repathCooldown <= 0) {
                repathCooldown = 10;
                companion.getNavigation().startMovingTo(animal.getX(), animal.getY(),
                        animal.getZ(), 1.15);
            }
        } else {
            BlockPos pullSpot = pen.inside(pen.center().offset(pen.inward()))
                    ? pen.center().offset(pen.inward()) : pen.center();
            Vec3d pullTarget = Vec3d.ofBottomCenter(pullSpot);
            if (companion.squaredDistanceTo(pullTarget) > 1.0
                    && --repathCooldown <= 0) {
                repathCooldown = 10;
                companion.getNavigation().startMovingTo(pullSpot.getX() + 0.5,
                        pullSpot.getY(), pullSpot.getZ() + 0.5, 1.1);
            }
            // Food-guided or lead-guided lure: the animal follows the companion's
            // route through the open gate and into the pen.
            if (transportTicks % 5 == 0) {
                animal.getNavigation().startMovingTo(pen.center().getX() + 0.5,
                        pen.center().getY(), pen.center().getZ() + 0.5, 1.15);
            }
            if ((transportLeashed || pen.inside(companion.getBlockPos()))
                    && animalDistance <= 8.0 * 8.0 && !pen.inside(animal.getBlockPos())) {
                BlockPos waypoint = animal.squaredDistanceTo(Vec3d.ofBottomCenter(pen.gate())) <= 1.6 * 1.6
                        ? pen.center() : pen.gate();
                Vec3d step = Vec3d.ofBottomCenter(waypoint).subtract(animal.getPos());
                double horiz = Math.hypot(step.x, step.z);
                if (horiz > 0.1) {
                    animal.setVelocity(step.x / horiz * 0.16, animal.getVelocity().y,
                            step.z / horiz * 0.16);
                }
            }
            animal.getLookControl().lookAt(companion);
        }
        if (!transportLeashed && tryAttachLead(animal)) {
            transportLeashed = true;
        }
    }

    private void endTransport(boolean success) {
        AnimalEntity animal = transportTarget;
        if (animal != null) {
            releaseLead(animal);
        }
        transportTarget = null;
        transportLeashed = false;
        transportTicks = 0;
        // After a success the animal is inside; after a timeout closing the gate
        // again keeps the rest of the herd from wandering out.
        wantGateClosed = true;
    }

    private void tryCloseGate() {
        if (pen == null) {
            wantGateClosed = false;
            return;
        }
        if (inDoorway()) {
            BlockPos dest = pen.center();
            companion.getNavigation().startMovingTo(dest.getX() + 0.5, dest.getY(),
                    dest.getZ() + 0.5, 1.1);
            Vec3d step = Vec3d.ofBottomCenter(dest).subtract(companion.getPos());
            double horiz = Math.hypot(step.x, step.z);
            if (horiz > 0.1) {
                companion.setVelocity(step.x / horiz * 0.18, companion.getVelocity().y,
                        step.z / horiz * 0.18);
            }
            return;
        }
        setGate(false);
        wantGateClosed = false;
    }

    private boolean tryAttachLead(AnimalEntity animal) {
        if (animal.isLeashed()) {
            return animal.getLeashHolder() == companion;
        }
        if (companion.squaredDistanceTo(animal) > 2.5 * 2.5) {
            return false;
        }
        if (companion.countItem(Items.LEAD) <= 0 && companion.countItem(Items.STRING) >= 4
                && companion.countItem(Items.SLIME_BALL) >= 1) {
            companion.takeItems(Items.STRING, 4);
            companion.takeItems(Items.SLIME_BALL, 1);
            companion.giveItem(new ItemStack(Items.LEAD, 1));
        }
        if (companion.hasItem(Items.LEAD)) {
            companion.takeItem(Items.LEAD, 1);
            animal.attachLeash(companion, true);
            return true;
        }
        return false;
    }

    private void releaseLead(AnimalEntity animal) {
        if (transportLeashed && animal.isLeashed() && animal.getLeashHolder() == companion) {
            animal.detachLeash(true, false);
            companion.giveItem(new ItemStack(Items.LEAD));
        }
    }

    private void setGate(boolean open) {
        if (pen == null || !(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        BlockState state = world.getBlockState(pen.gate());
        if (!(state.getBlock() instanceof FenceGateBlock)) {
            pen = null;
            companion.setRanchPenPos(null);
            return;
        }
        if (state.get(FenceGateBlock.OPEN) == open) {
            return;
        }
        world.setBlockState(pen.gate(), state.with(FenceGateBlock.OPEN, open), Block.NOTIFY_ALL);
        world.playSound(null, pen.gate().getX() + 0.5, pen.gate().getY() + 0.5,
                pen.gate().getZ() + 0.5,
                open ? SoundEvents.BLOCK_FENCE_GATE_OPEN : SoundEvents.BLOCK_FENCE_GATE_CLOSE,
                SoundCategory.BLOCKS, 0.8F, 0.9F + companion.getRandom().nextFloat() * 0.2F);
    }

    @Nullable
    private AnimalEntity findTransportCandidate() {
        if (pen == null) {
            return null;
        }
        AnimalEntity best = null;
        double bestDistance = SEARCH_RADIUS * SEARCH_RADIUS;
        for (AnimalEntity animal : animalsNear(SEARCH_RADIUS)) {
            if (pen.inside(animal.getBlockPos()) || animal.isBaby() || animal.isLeashed()) {
                continue;
            }
            if (foodFor(animal) == null) {
                continue;
            }
            double distance = companion.squaredDistanceTo(animal);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = animal;
            }
        }
        return best;
    }

    private List<AnimalEntity> animalsNear(int radius) {
        return companion.getWorld().getEntitiesByClass(AnimalEntity.class,
                companion.getBoundingBox().expand(radius),
                animal -> animal.isAlive() && !animal.isRemoved()
                        && companion.withinWorkArea(animal.getBlockPos()));
    }

    private List<AnimalEntity> animalsInside() {
        if (pen == null) {
            return List.of();
        }
        return companion.getWorld().getEntitiesByClass(AnimalEntity.class, pen.box(),
                animal -> animal.isAlive() && !animal.isRemoved()
                        && pen.inside(animal.getBlockPos()));
    }

    @Nullable
    private AnimalEntity findNearestAnimal(@Nullable Item food, int radius) {
        AnimalEntity best = null;
        double bestDistance = radius * radius;
        for (AnimalEntity animal : animalsNear(radius)) {
            if (food != null && !animal.isBreedingItem(new ItemStack(food))) {
                continue;
            }
            double distance = companion.squaredDistanceTo(animal);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = animal;
            }
        }
        return best;
    }

    private int countAdults(List<AnimalEntity> animals) {
        int adults = 0;
        for (AnimalEntity animal : animals) {
            if (!animal.isBaby()) {
                adults++;
            }
        }
        return adults;
    }

    // ------------------------------------------------------------------
    // Feeding and breeding
    // ------------------------------------------------------------------

    /** Picks an accepted food and makes sure at least a couple are at hand. */
    private boolean ensureFood(List<AnimalEntity> inside) {
        if (foodItem == null || !inside.stream().anyMatch(animal -> !animal.isBaby()
                && !animal.isInLove() && animal.getBreedingAge() == 0
                && animal.isBreedingItem(new ItemStack(foodItem)))) {
            foodItem = chooseFood(inside);
        }
        if (foodItem == null) {
            if (companion.getWorld().getTime() >= messageAt) {
                say("Tôi cần lúa mì, cà rốt, khoai tây, củ cải hoặc hạt giống để cho vật nuôi ăn.",
                        "I need wheat, carrots, potatoes, beetroot or seeds to feed the animals.", 1200);
            }
            return false;
        }
        int needed = pen != null && !pen.inside(companion.getBlockPos())
                ? Math.min(2, Math.max(1, countHungryAdults(inside))) : 1;
        if (countFood() >= needed) {
            return true;
        }
        acquireFood();
        return countFood() >= needed;
    }

    @Nullable
    private Item chooseFood(List<AnimalEntity> inside) {
        Item best = null;
        int bestOwned = -1;
        int bestAccepted = 0;
        for (Item candidate : FOODS) {
            int accepted = 0;
            for (AnimalEntity animal : inside) {
                if (!animal.isBaby() && !animal.isInLove() && animal.getBreedingAge() == 0
                        && animal.isBreedingItem(new ItemStack(candidate))) {
                    accepted++;
                }
            }
            if (accepted == 0) {
                continue;
            }
            int owned = companion.countItem(candidate);
            if (companion.getMainHandStack().isOf(candidate)) {
                owned += companion.getMainHandStack().getCount();
            }
            if (candidate == Items.HAY_BLOCK && owned == 0) {
                // Hay is only useful when it is already in the pack.
                continue;
            }
            if (owned > bestOwned || (owned == bestOwned && accepted > bestAccepted)) {
                best = candidate;
                bestOwned = owned;
                bestAccepted = accepted;
            }
        }
        return best;
    }

    @Nullable
    private Item foodFor(AnimalEntity animal) {
        for (int slot = 0; slot < companion.getCompanionInventory().size(); slot++) {
            ItemStack stack = companion.getCompanionInventory().getStack(slot);
            if (!stack.isEmpty() && animal.isBreedingItem(stack)) {
                return stack.getItem();
            }
        }
        for (Item candidate : FOODS) {
            if (animal.isBreedingItem(new ItemStack(candidate))) {
                return candidate;
            }
        }
        return null;
    }

    private int countFood() {
        if (foodItem == null) {
            return 0;
        }
        int total = companion.countItem(foodItem);
        if (companion.getMainHandStack().isOf(foodItem)) {
            total += companion.getMainHandStack().getCount();
        }
        return total;
    }

    private void acquireFood() {
        if (foodItem == null) {
            return;
        }
        Predicate<BlockState> source = foodSource(foodItem);
        if (source != null && tickGather(source, 24)) {
            return;
        }
        // Try a crop that the current herd accepts and that grows nearby.
        for (Item candidate : FOODS) {
            if (candidate == foodItem) {
                continue;
            }
            Predicate<BlockState> alternate = foodSource(candidate);
            if (alternate == null || !herdAccepts(candidate)) {
                continue;
            }
            if (tickGather(alternate, 24)) {
                foodItem = candidate;
                return;
            }
        }
        if (companion.getWorld().getTime() >= nextFoodAsk) {
            nextFoodAsk = companion.getWorld().getTime() + 400;
            companion.storage().request(stack -> stack.isOf(foodItem), 8);
            companion.storage().discoverSupply(stack -> stack.isOf(foodItem), 8);
        }
        if (companion.getWorld().getTime() >= messageAt) {
            say("Tôi đang tìm thức ăn cho vật nuôi: lúa mì, cà rốt, khoai tây hoặc hạt giống.",
                    "I am looking for animal food: wheat, carrots, potatoes or seeds.", 1200);
        }
    }

    private boolean herdAccepts(Item food) {
        for (AnimalEntity animal : animalsInside()) {
            if (!animal.isBaby() && animal.isBreedingItem(new ItemStack(food))) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private Predicate<BlockState> foodSource(Item food) {
        if (food == Items.WHEAT) {
            return state -> state.isOf(Blocks.WHEAT) && isMature(state);
        }
        if (food == Items.CARROT) {
            return state -> state.isOf(Blocks.CARROTS) && isMature(state);
        }
        if (food == Items.POTATO) {
            return state -> state.isOf(Blocks.POTATOES) && isMature(state);
        }
        if (food == Items.BEETROOT || food == Items.BEETROOT_SEEDS) {
            return state -> state.isOf(Blocks.BEETROOTS) && isMature(state);
        }
        if (food == Items.WHEAT_SEEDS || food == Items.MELON_SEEDS || food == Items.PUMPKIN_SEEDS) {
            return state -> state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS)
                    || (state.isOf(Blocks.WHEAT) && isMature(state));
        }
        return null;
    }

    private static boolean isMature(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMature(state);
    }

    private void tickFeed(List<AnimalEntity> inside, long now) {
        if (foodItem == null) {
            return;
        }
        List<AnimalEntity> hungry = new ArrayList<>();
        for (AnimalEntity animal : inside) {
            if (!animal.isBaby() && !animal.isInLove() && animal.getBreedingAge() == 0
                    && animal.isBreedingItem(new ItemStack(foodItem))) {
                hungry.add(animal);
            }
        }
        if (hungry.isEmpty()) {
            if (now >= nextBreedCheck) {
                nextBreedCheck = now + 100;
                collectDrops(now);
            }
            return;
        }
        if (feedCooldown > 0) {
            feedCooldown--;
            return;
        }
        AnimalEntity animal = nearest(hungry);
        if (animal == null) {
            return;
        }
        if (companion.squaredDistanceTo(animal) > 2.5 * 2.5) {
            if (--repathCooldown <= 0) {
                repathCooldown = 8;
                companion.getNavigation().startMovingTo(animal.getX(), animal.getY(),
                        animal.getZ(), 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(animal);
        if (!ensureHeldFood()) {
            return;
        }
        if (!consumeOneFood()) {
            return;
        }
        animal.setLoveTicks(600);
        companion.getWorld().playSound(null, animal.getX(), animal.getY(), animal.getZ(),
                SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 0.7F, 1.0F);
        if (companion.getWorld() instanceof ServerWorld serverWorld) {
            serverWorld.spawnParticles(ParticleTypes.HEART, animal.getX(),
                    animal.getY() + 0.7, animal.getZ(), 4, 0.3, 0.3, 0.3, 0.02);
        }
        companion.swingHand(Hand.MAIN_HAND);
        feedCooldown = 10;
        nextBreedCheck = now + 120;
    }

    private boolean ensureHeldFood() {
        if (foodItem == null) {
            return false;
        }
        if (companion.getMainHandStack().isOf(foodItem)) {
            return true;
        }
        if (companion.countItem(foodItem) <= 0) {
            return false;
        }
        // Carry a stack in hand like a player would, so the visible wheat is
        // the same stack being used up one item per feed.
        int held = Math.min(16, companion.countItem(foodItem));
        ItemStack stack = companion.takeItem(foodItem, held);
        if (stack.isEmpty()) {
            return false;
        }
        companion.holdItem(stack);
        return true;
    }

    private boolean consumeOneFood() {
        if (foodItem == null) {
            return false;
        }
        ItemStack hand = companion.getMainHandStack();
        if (hand.isOf(foodItem)) {
            hand.decrement(1);
            if (hand.isEmpty()) {
                companion.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            }
            return true;
        }
        return companion.takeItems(foodItem, 1);
    }

    @Nullable
    private AnimalEntity nearest(List<AnimalEntity> animals) {
        AnimalEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (AnimalEntity animal : animals) {
            double distance = companion.squaredDistanceTo(animal);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = animal;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Culling, keeping six adults
    // ------------------------------------------------------------------

    private void tickCull(List<AnimalEntity> inside, long now) {
        List<AnimalEntity> adults = new ArrayList<>();
        for (AnimalEntity animal : inside) {
            if (!animal.isBaby()) {
                adults.add(animal);
            }
        }
        if (adults.size() <= MAX_ADULTS) {
            return;
        }
        if (!announcedCull) {
            announcedCull = true;
            CompanionDialogue.say(companion,
                    "Chuồng đã có " + adults.size() + " con. Tôi sẽ bớt lại, chỉ giữ 6 con để sinh sản.",
                    "The pen has " + adults.size() + " animals. I will cull the extra ones and keep six breeders.");
        }
        if (!companion.ensureSword()) {
            // Still culls with bare hands rather than letting the herd overgrow.
        }
        if (cullCooldown > 0) {
            cullCooldown--;
            return;
        }
        AnimalEntity victim = nearest(adults);
        if (victim == null) {
            return;
        }
        if (companion.squaredDistanceTo(victim) > 2.5 * 2.5) {
            if (--repathCooldown <= 0) {
                repathCooldown = 8;
                companion.getNavigation().startMovingTo(victim.getX(), victim.getY(),
                        victim.getZ(), 1.15);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(victim);
        companion.tryAttack(victim);
        cullCooldown = 20;
        collectDrops(now);
    }

    private void collectDrops(long now) {
        if (now < nextCollectAt) {
            return;
        }
        nextCollectAt = now + 20;
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        for (ItemEntity item : world.getEntitiesByClass(ItemEntity.class,
                companion.getBoundingBox().expand(3.0),
                entity -> entity.isAlive() && !entity.isRemoved()
                        && (!entity.cannotPickup() || entity.getOwner() != null)
                        && companion.canAccept(entity.getStack()))) {
            ItemStack remainder = companion.addToInventory(item.getStack().copy());
            if (remainder.isEmpty()) {
                item.discard();
            } else {
                item.setStack(remainder);
            }
        }
    }

    // ------------------------------------------------------------------
    // Generic gathering (wood, crops, grass)
    // ------------------------------------------------------------------

    /** Returns true while it is busy gathering; false when no source is left. */
    private boolean tickGather(Predicate<BlockState> filter, int radius) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        if (gatherBlock == null || gatherBlock.getSquaredDistance(companion.getBlockPos()) > radius * radius
                || !filter.test(world.getBlockState(gatherBlock))) {
            gatherBlock = companion.findNearestBlock(radius, 8, filter);
            gatherProgress = 0;
            gatherRepath = 0;
        }
        if (gatherBlock == null) {
            return false;
        }
        Vec3d center = Vec3d.ofCenter(gatherBlock);
        if (companion.squaredDistanceTo(center) > 3.5 * 3.5) {
            if (--gatherRepath <= 0) {
                gatherRepath = 10;
                companion.getNavigation().startMovingTo(center.x, center.y, center.z, 1.15);
            }
            return true;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(center.x, center.y, center.z);
        BlockState state = world.getBlockState(gatherBlock);
        if (state.isAir()) {
            gatherBlock = null;
            gatherProgress = 0;
            return true;
        }
        if (!companion.prepareToolFor(state)) {
            return true;
        }
        gatherProgress += 6;
        if (gatherProgress % 6 == 0) {
            companion.swingHand(Hand.MAIN_HAND);
            companion.playMiningEffects(gatherBlock, state);
        }
        float hardness = Math.max(0.1F, state.getHardness(world, gatherBlock));
        int ticks = Math.max(6, (int) Math.ceil(hardness * 20.0F));
        if (gatherProgress >= ticks) {
            companion.harvestBlock(gatherBlock);
            gatherBlock = null;
            gatherProgress = 0;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------

    private ItemStack takeOne(Predicate<ItemStack> matches) {
        var inventory = companion.getCompanionInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && matches.test(stack)) {
                return inventory.removeStack(slot, 1);
            }
        }
        return ItemStack.EMPTY;
    }

    private void giveBack(ItemStack stack) {
        ItemStack remainder = companion.addToInventory(stack);
        if (!remainder.isEmpty()) {
            companion.dropStack(remainder);
        }
    }

    private void say(String vi, String en, int cooldown) {
        long now = companion.getWorld().getTime();
        if (now < messageAt) {
            return;
        }
        messageAt = now + cooldown;
        CompanionDialogue.say(companion, vi, en);
    }

    private record Pen(BlockPos gate, Direction inward, Set<BlockPos> interior,
                       BlockPos center, Box box, int y) {
        boolean inside(BlockPos pos) {
            return interior.contains(new BlockPos(pos.getX(), y, pos.getZ()));
        }
    }
}
