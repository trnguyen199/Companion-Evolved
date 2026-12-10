package com.example.companion.entity.goal;

import com.example.companion.CompanionMod;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMiningPlan;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.ToolKind;
import com.example.companion.entity.TreeChopper;
import com.example.companion.entity.WorkPhase;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Autonomous miner for stone, iron and diamonds.
 *
 * <p>It plans a Y level from the 1.21.1 ore distribution, checks every visible
 * ore around itself first, mines the whole connected vein, and only then digs
 * down through a real 2-high staircase. At the target depth it carves 2-high
 * branch tunnels in a slowly turning pattern, so it keeps finding new rock
 * instead of hitting the same spot forever. Every move uses physics: stairs
 * are walked down, tunnels are walked through, and nothing is teleported.</p>
 */
public final class CompanionMiningGoal extends Goal {
    private static final int SCAN_RADIUS = 14;
    private static final int SCAN_HEIGHT = 8;
    private static final double REACH_SQUARED = 4.5 * 4.5;
    private static final int SCAN_INTERVAL = 10;
    private static final int MAX_APPROACH_TICKS = 160;
    private static final int BRANCH_LENGTH = 10;
    private static final int MAX_VEIN_BLOCKS = 48;
    private static final int MAX_FAILURES = 10;
    /** How far below the starting feet height a stone order digs before branching. */
    private static final int STONE_DEPTH = 16;
    private static final int BOOTSTRAP_RADIUS = 16;
    private static final int BOOTSTRAP_HEIGHT = 8;

    private final CompanionEntity companion;
    private final Deque<BlockPos> veinQueue = new ArrayDeque<>();
    private final Set<BlockPos> veinSeen = new HashSet<>();
    private final Set<BlockPos> unreachable = new HashSet<>();

    private CompanionMiningPlan plan;
    private CompanionMode activeMode;
    private BlockPos lastBranchPosition;
    private WorkPhase phase = WorkPhase.IDLE;
    @org.jetbrains.annotations.Nullable
    private BlockPos miningPos;
    @org.jetbrains.annotations.Nullable
    private BlockPos surfaceAnchor;

    private int scanCooldown;
    private int approachTicks;
    private int repathCooldown;
    private int swingCooldown;
    private int effectCooldown;
    private int breakTicks;
    private int breakProgress;
    private Direction digDirection = Direction.NORTH;
    private int branchSteps;
    private int branchTurnSign = 1;
    private int digCooldown;
    private int failures;
    private int messageCooldown;
    private boolean returning;
    private int returnTicks;
    private int returnCooldown;

    /** True while the companion gathers wood by hand to bootstrap a pickaxe. */
    private boolean bootstrapping;
    /** True when the lost pickaxe forces a trip up to the surface for wood. */
    private boolean surfaceTrip;
    private int stoneTargetY;
    @org.jetbrains.annotations.Nullable
    private BlockPos bootstrapLog;
    private int bootstrapBreakTicks;
    private int bootstrapProgress;
    private int bootstrapSwing;
    private int bootstrapEffect;
    private Vec3d progressPosition = Vec3d.ZERO;
    private long lastProgressTick;
    private long progressVersion;
    private BlockPos recoveryBlock;
    private Direction recoveryDirection;

    @Override
    public boolean shouldRunEveryTick() { return true; }

    public CompanionMiningGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    private CompanionMode requestedMode() {
        return companion.getWorkMode();
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !requestedMode().isMining()
                || companion.hasTask() || companion.isFleeing() || companion.isSleeping()
                || !companion.ownerIsNearby() || companion.getHazardCooldown() > 0
                || companion.isPerformingPhysicalAction()) {
            return false;
        }
        if (messageCooldown > 0) {
            messageCooldown--;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = SCAN_INTERVAL;
        CompanionMiningPlan candidate = CompanionMiningPlan.forMode(requestedMode());
        boolean toolReady = prepareTool(candidate);
        BlockPos wood = toolReady ? null : findBootstrapLog();
        if (!toolReady && wood == null) {
            notifyMissingTool(candidate);
            return false;
        }
        plan = candidate;
        activeMode = requestedMode();
        bootstrapping = !toolReady;
        bootstrapLog = wood;
        bootstrapProgress = 0;
        bootstrapBreakTicks = 0;
        if (surfaceAnchor == null) {
            surfaceAnchor = companion.getBlockPos();
        }
        stoneTargetY = companion.getBlockY() - STONE_DEPTH;
        digDirection = horizontalFacing();
        veinQueue.clear();
        veinSeen.clear();
        unreachable.clear();
        failures = 0;
        returning = false;
        return true;
    }

    @Override
    public boolean shouldContinue() {
        return !companion.getWorld().isClient && requestedMode() == activeMode
                && !companion.hasTask() && !companion.isFleeing() && !companion.isSleeping()
                && companion.ownerIsNearby() && companion.getHazardCooldown() <= 0;
    }

    @Override
    public void start() {
        CompanionMod.LOGGER.debug("[mine] start {} at {}, plan target y={}",
                requestedMode(), companion.getBlockPos(), plan.targetY(companion.getBlockY()));
        scanCooldown = 0;
        repathCooldown = 0;
        digCooldown = 0;
        branchSteps = 0;
        progressPosition = companion.getPos();
        lastProgressTick = companion.getWorld().getTime();
        progressVersion = companion.getWorkProgressVersion();
        recoveryBlock = null;
        lastBranchPosition = companion.getBlockPos();
        companion.getNavigation().stop();
    }

    @Override
    public void stop() {
        companion.setMiningVeinActive(false);
        companion.getNavigation().stop();
        companion.resetMiningProgress();
        miningPos = null;
        breakProgress = 0;
        breakTicks = 0;
        veinQueue.clear();
        visitedCaveSpots.clear();
        returning = false;
        returnCooldown = 0;
        surfaceAnchor = null;
        bootstrapping = false;
        surfaceTrip = false;
        bootstrapLog = null;
        bootstrapProgress = 0;
        bootstrapBreakTicks = 0;
    }

    @Override
    public void tick() {
        if (!(companion.getWorld() instanceof ServerWorld world) || plan == null) {
            return;
        }
        if (tickUnstuck(world)) { return; }
        if (companion.isPerformingPhysicalAction()) {
            return;
        }
        if (bootstrapping) {
            tickBootstrap(world);
            return;
        }
        if (surfaceTrip) {
            tickSurfaceTrip(world);
            return;
        }
        if (returning) {
            tickReturn(world);
            return;
        }
        if (returnCooldown > 0) {
            returnCooldown--;
        }
        // Return to the surface once the pack can no longer take the loot,
        // or when hunger drops low underground and there is no food in the pack.
        if (returnCooldown <= 0
                && (companion.usedSlots() >= CompanionEntity.INVENTORY_SIZE - 2
                || (companion.getHunger() <= 8 && !companion.hasFood()))
                && surfaceAnchor != null && companion.getBlockY() < surfaceAnchor.getY() - 2) {
            returning = true;
            returnTicks = 0;
            return;
        }
        // Automatically upgrade pickaxe tier (wood -> stone -> iron -> diamond) as materials are gathered.
        companion.upgradePickaxe();
        if (--digCooldown > 0) {
            return;
        }
        // 1. Finish a vein that was already detected.
        if (!veinQueue.isEmpty()) {
            BlockPos ore = nextVeinBlock(world);
            if (ore != null) {
                // A broken/lost pickaxe must stop the hammering instantly: fall
                // back to the bootstrap (craft a tool) instead of swinging at
                // rock with bare hands forever.
                if (!companion.prepareToolFor(world.getBlockState(ore))) {
                    bootstrapping = true;
                    bootstrapLog = null;
                    bootstrapProgress = 0;
                    bootstrapBreakTicks = 0;
                    miningPos = null;
                    return;
                }
                tickOre(world, ore);
                return;
            }
        }
        // 2. Look for new, visible ore around the current position (including in unified MINE_STONE mode).
        BlockPos seed = scanForOre(world);
        if (seed != null) {
            enqueueVein(world, seed);
            return;
        }
        // 2b. If underground and inside/next to an open cave, explore the cave to find ores.
        if (surfaceAnchor != null && companion.getBlockY() < surfaceAnchor.getY() - 3
                && tickExploreCave(world)) {
            return;
        }
        // 3. Nothing visible: descend to the planned level, then branch-mine.
        phase = WorkPhase.NAVIGATE;
        int y = companion.getBlockY();
        boolean stone = plan.resource() == CompanionMiningPlan.Resource.STONE;
        int targetY = stone ? stoneTargetY : plan.targetY(y);
        boolean descend = stone ? y > stoneTargetY + 1 : plan.shouldDescend(y);
        if (descend) {
            digDown(world, targetY);
        } else {
            digBranchTunnel(world);
        }
    }

    // ------------------------------------------------------------------
    // Surface trip: climb back up for wood when the pickaxe is lost
    // ------------------------------------------------------------------

    /**
     * Lost pickaxe underground with no log within reach: walk (and dig) back
     * up to the remembered surface anchor, punch logs into a fresh pickaxe,
     * then resume mining. The companion never stands still — movement or a
     * timed break happens every tick.
     */
    private void tickSurfaceTrip(ServerWorld world) {
        phase = WorkPhase.NAVIGATE;
        // A tool appeared in the pack meanwhile (owner gave one, chest loot…):
        // turn straight back down.
        if (prepareTool(plan)) {
            endSurfaceTrip("tool ready");
            return;
        }
        // Wood in the pack already? Craft on the spot.
        if (companion.countMatching(stack -> stack.isIn(net.minecraft.registry.tag.ItemTags.LOGS)
                || stack.isIn(net.minecraft.registry.tag.ItemTags.PLANKS)) > 0) {
            if (prepareTool(plan)) {
                endSurfaceTrip("crafted from carried wood");
            } else {
                notifyMissingTool(plan);
            }
            return;
        }
        BlockPos log = findBootstrapLog();
        if (log != null) {
            surfaceTrip = false;
            bootstrapping = true;
            bootstrapLog = log;
            bootstrapProgress = 0;
            bootstrapBreakTicks = 0;
            return;
        }
        // Walk toward the surface anchor; dig through anything blocking.
        BlockPos anchor = surfaceAnchor != null ? surfaceAnchor : companion.getBlockPos().up(8);
        if (companion.squaredDistanceTo(Vec3d.ofCenter(anchor)) <= REACH_SQUARED) {
            // Arrived at the anchor but no logs around: roam outward.
            if (companion.isNavigating()) { return; }
            if (roamForWood(world)) { return; }
            notifyMissingTool(plan);
            surfaceTrip = false;
            bootstrapping = false;
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 15;
            var path = companion.getNavigation().findPathTo(anchor, 1);
            if (path != null && path.reachesTarget()) {
                companion.getNavigation().startMovingTo(anchor.getX() + 0.5, anchor.getY(),
                        anchor.getZ() + 0.5, 1.2);
            } else {
                // Underground blocked route: dig a staircase upward toward the
                // anchor, or pillar up if horizontal steps are blocked.
                Direction direction = dominantDirection(anchor);
                if (!companion.digStaircaseUpStep(direction)) {
                    digDirection = direction;
                    boolean climbed = false;
                    for (Direction alternative : new Direction[]{direction.rotateYClockwise(),
                            direction.rotateYCounterclockwise(), direction.getOpposite()}) {
                        if (companion.digStaircaseUpStep(alternative)) {
                            digDirection = alternative;
                            climbed = true;
                            break;
                        }
                    }
                    if (!climbed && companion.ensureBuildingBlocks(1)) {
                        companion.pillarStep();
                    }
                }
            }
        }
        noteProgress(world);
    }

    private void endSurfaceTrip(String reason) {
        surfaceTrip = false;
        bootstrapping = false;
        bootstrapLog = null;
        failures = 0;
        digCooldown = 0;
        CompanionMod.LOGGER.debug("[mine] surface trip ended: {}", reason);
    }

    /** Short roaming sweep around the anchor when no trunk stands nearby. */
    private boolean roamForWood(ServerWorld world) {
        BlockPos origin = companion.getBlockPos();
        for (int attempt = 0; attempt < 12; attempt++) {
            int dx = companion.getRandom().nextInt(33) - 16;
            int dz = companion.getRandom().nextInt(33) - 16;
            BlockPos column = origin.add(dx, 0, dz);
            if (!companion.getWorld().isChunkLoaded(column)) { continue; }
            BlockPos stand = companion.getWorld().getTopPosition(
                    net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, column);
            var path = companion.getNavigation().findPathTo(stand, 0);
            if (path != null && path.reachesTarget()) {
                companion.getNavigation().startMovingAlong(path, 1.15);
                return true;
            }
        }
        return false;
    }

    private void noteProgress(ServerWorld world) {
        lastProgressTick = world.getTime();
        companion.noteWorkProgress();
    }

    // ------------------------------------------------------------------
    // Bootstrapping: punch the first logs to craft a pickaxe
    // ------------------------------------------------------------------

    /**
     * A companion sent to mine with empty hands behaves like a fresh player:
     * it finds the nearest log, chops it by hand and turns the wood into the
     * pickaxe the order needs. No tool is conjured and no coordinate is moved.
     */
    private void tickBootstrap(ServerWorld world) {
        if (prepareTool(plan)) {
            bootstrapping = false;
            bootstrapLog = null;
            failures = 0;
            CompanionMod.LOGGER.debug("[mine] bootstrap tool ready at {}, held={}",
                    companion.getBlockPos(), companion.getMainHandStack());
            return;
        }
        if (bootstrapLog == null || !world.getBlockState(bootstrapLog).isIn(BlockTags.LOGS)) {
            bootstrapLog = findBootstrapLog();
            bootstrapProgress = 0;
            bootstrapBreakTicks = 0;
        }
        if (bootstrapLog == null) {
            // No log within reach (typical when the pickaxe broke deep down):
            // climb back to the surface anchor, gather wood there and return.
            bootstrapping = false;
            surfaceTrip = true;
            if (surfaceAnchor == null) {
                surfaceAnchor = companion.getBlockPos();
            }
            CompanionMod.LOGGER.debug("[mine] no wood nearby, heading to surface {}",
                    surfaceAnchor);
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(bootstrapLog)) > REACH_SQUARED) {
            phase = WorkPhase.NAVIGATE;
            if (--repathCooldown <= 0) {
                repathCooldown = 10;
                BlockPos stand = findStandNear(world, bootstrapLog);
                if (stand != null) {
                    companion.getNavigation().startMovingTo(stand.getX() + 0.5, stand.getY(),
                            stand.getZ() + 0.5, 1.15);
                }
            }
            return;
        }
        phase = WorkPhase.EXECUTE;
        BlockState state = world.getBlockState(bootstrapLog);
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(bootstrapLog.getX() + 0.5,
                bootstrapLog.getY() + 0.5, bootstrapLog.getZ() + 0.5);
        if (--bootstrapSwing <= 0) {
            bootstrapSwing = 4;
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (--bootstrapEffect <= 0) {
            bootstrapEffect = 5;
            companion.playMiningEffects(bootstrapLog, state);
        }
        if (bootstrapBreakTicks <= 0) {
            bootstrapBreakTicks = breakTicksFor(world, state, bootstrapLog);
        }
        companion.noteWorkProgress();
        if (++bootstrapProgress < bootstrapBreakTicks) {
            lastProgressTick = world.getTime();
            return;
        }
        bootstrapProgress = 0;
        bootstrapBreakTicks = 0;
        boolean harvested = companion.harvestBlock(bootstrapLog);
        CompanionMod.LOGGER.debug("[mine] bootstrap chopped {} harvested={}", bootstrapLog,
                harvested);
        bootstrapLog = null;
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos findBootstrapLog() {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) BOOTSTRAP_RADIUS * BOOTSTRAP_RADIUS;
        for (BlockPos pos : BlockPos.iterate(origin.add(-BOOTSTRAP_RADIUS, -BOOTSTRAP_HEIGHT,
                        -BOOTSTRAP_RADIUS),
                origin.add(BOOTSTRAP_RADIUS, BOOTSTRAP_HEIGHT, BOOTSTRAP_RADIUS))) {
            if (!companion.withinWorkArea(pos) || !companion.getWorld().getBlockState(pos).isIn(BlockTags.LOGS)
                    || companion.isUnbreakable(pos)
                    || !(companion.getWorld() instanceof net.minecraft.server.world.ServerWorld scan)
                    || !TreeChopper.isNaturalTree(scan, pos)) {
                continue;
            }
            if (companion.getWorld() instanceof ServerWorld serverWorld
                    && CompanionEntity.hasLavaNeighbor(serverWorld, pos)) {
                continue;
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Ore detection and vein mining
    // ------------------------------------------------------------------

    private void enqueueVein(ServerWorld world, BlockPos seed) {
        Set<BlockPos> vein = TreeChopper.connectedVein(world, seed, plan::matchesOre,
                MAX_VEIN_BLOCKS);
        int added = 0;
        for (BlockPos pos : vein) {
            if (veinSeen.add(pos) && !world.getBlockState(pos).isAir()) {
                veinQueue.addLast(pos);
                added++;
            }
        }
        CompanionMod.LOGGER.debug("[mine] vein seed {} blocks={}", seed, added);
        companion.setMiningVeinActive(!veinQueue.isEmpty());
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos nextVeinBlock(ServerWorld world) {
        while (!veinQueue.isEmpty()) {
            BlockPos pos = veinQueue.peekFirst();
            if (unreachable.contains(pos) || world.getBlockState(pos).isAir()
                    || !plan.matchesOre(world.getBlockState(pos))) {
                veinQueue.removeFirst();
                companion.setMiningVeinActive(!veinQueue.isEmpty());
                continue;
            }
            return pos;
        }
        return null;
    }

    private void tickOre(ServerWorld world, BlockPos ore) {
        if (!companion.prepareToolFor(world.getBlockState(ore))) { return; }
        if (!companion.canHarvest(world.getBlockState(ore))) {
            prepareTool(plan);
            if (!companion.canHarvest(world.getBlockState(ore))) {
                unreachable.add(ore);
                miningPos = null;
                return;
            }
        }
        boolean visible = companion.canSeeWorkBlock(ore);
        if (companion.squaredDistanceTo(Vec3d.ofCenter(ore)) <= REACH_SQUARED && visible) {
            phase = WorkPhase.EXECUTE;
            if (mineTimed(world, ore)) {
                veinQueue.removeFirst();
                miningPos = null;
                approachTicks = 0;
                failures = 0;
                // The vein may continue behind this block; re-scan it next tick.
                scanAroundSeeds(world, ore);
                companion.setMiningVeinActive(!veinQueue.isEmpty());
            }
            return;
        }
        // Known veins can continue behind a rock face. Clear that visible face
        // first; never harvest a queued ore through an intervening block.
        if (!visible) {
            var hit = world.raycast(new net.minecraft.world.RaycastContext(companion.getEyePos(),
                    Vec3d.ofCenter(ore), net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                    net.minecraft.world.RaycastContext.FluidHandling.NONE, companion));
            if (!hit.getBlockPos().equals(ore) && companion.canClearWorkBlock(hit.getBlockPos())
                    && !companion.isUnbreakable(hit.getBlockPos())) {
                companion.mineWorkBlock(hit.getBlockPos());
                return;
            }
            // The covering block cannot be broken: skip this vein block so the
            // companion keeps working instead of swinging at it forever.
            companion.markUnbreakable(hit.getBlockPos());
            unreachable.add(ore);
            miningPos = null;
            return;
        }
        phase = WorkPhase.NAVIGATE;
        if (++approachTicks > MAX_APPROACH_TICKS) {
            approachTicks = 0;
            // Could not walk there: dig a traversable route toward the ore.
            digToward(world, ore);
            return;
        }
        BlockPos stand = findStandNear(world, ore);
        if (stand == null || --repathCooldown > 0) {
            if (repathCooldown <= 0) {
                repathCooldown = 12;
            }
            digToward(world, ore);
            return;
        }
        repathCooldown = 12;
        var path = companion.getNavigation().findPathTo(stand, 1);
        if (path == null || !path.reachesTarget()) {
            digToward(world, ore);
            return;
        }
        companion.getNavigation().startMovingTo(stand.getX() + 0.5, stand.getY(),
                stand.getZ() + 0.5, 1.15);
    }

    /** Re-seeds a vein from the neighbours of a freshly mined ore block. */
    private void scanAroundSeeds(ServerWorld world, BlockPos ore) {
        for (BlockPos neighbour : BlockPos.iterate(ore.add(-1, -1, -1), ore.add(1, 1, 1))) {
            BlockPos next = neighbour.toImmutable();
            BlockState state = world.getBlockState(next);
            if (plan.matchesOre(state) && !veinSeen.contains(next)) {
                enqueueVein(world, next);
            }
        }
    }

    /** Digs a real 2-high route toward an unreachable ore, or gives up on it. */
    private void digToward(ServerWorld world, BlockPos ore) {
        phase = WorkPhase.RECOVER;
        Direction direction = dominantDirection(ore);
        boolean dug;
        if (ore.getY() < companion.getBlockY() - 1) {
            dug = digStaircase(direction);
        } else if (Math.abs(ore.getY() - companion.getBlockY()) <= 1) {
            dug = digTunnel(direction);
        } else {
            // The ore is above the current tunnel; a branch tunnel plus normal
            // navigation is the only safe option. Mark it if that keeps failing.
            dug = digTunnel(direction);
        }
        if (!dug && ++failures >= MAX_FAILURES) {
            failures = 0;
            unreachable.add(ore);
            digDirection = digDirection.rotateYClockwise();
            CompanionMod.LOGGER.debug("[mine] giving up on ore {} for now", ore);
        }
    }

    // ------------------------------------------------------------------
    // Digging the route
    // ------------------------------------------------------------------

    private void digDown(ServerWorld world, int targetY) {
        phase = WorkPhase.NAVIGATE;
        Direction direction = digDirection;
        if (digStaircase(direction)) {
            failures = 0;
            return;
        }
        for (Direction alternative : new Direction[]{direction.rotateYClockwise(),
                direction.rotateYCounterclockwise(), direction.getOpposite()}) {
            if (digStaircase(alternative)) {
                digDirection = alternative;
                failures = 0;
                return;
            }
        }
        // Rock too hard or a hazard ahead: turn and try again shortly.
        digDirection = digDirection.rotateYClockwise();
        digCooldown = 30;
        if (++failures >= MAX_FAILURES) {
            failures = 0;
            CompanionMod.LOGGER.debug("[mine] staircase blocked at y={}, target={}",
                    companion.getBlockY(), targetY);
            // All four directions refused: usually a lost tool. Bootstrap a new
            // one (possibly a surface trip for wood) instead of idling.
            if (!prepareTool(plan)) {
                bootstrapping = true;
                bootstrapLog = null;
                bootstrapProgress = 0;
                bootstrapBreakTicks = 0;
            }
        }
    }

    private void digBranchTunnel(ServerWorld world) {
        phase = WorkPhase.EXECUTE;
        BlockPos position = companion.getBlockPos();
        if (!position.equals(lastBranchPosition)) {
            branchSteps++;
            lastBranchPosition = position;
        }
        if (branchSteps >= BRANCH_LENGTH) {
            branchSteps = 0;
            // Alternate the turn so the pattern stays near the current area.
            digDirection = branchTurnSign > 0
                    ? digDirection.rotateYClockwise()
                    : digDirection.rotateYCounterclockwise();
            branchTurnSign = -branchTurnSign;
        }
        if (digTunnel(digDirection)) {
            failures = 0;
            return;
        }
        for (Direction alternative : new Direction[]{digDirection.rotateYClockwise(),
                digDirection.rotateYCounterclockwise(), digDirection.getOpposite()}) {
            if (digTunnel(alternative)) {
                digDirection = alternative;
                failures = 0;
                return;
            }
        }
        digDirection = digDirection.rotateYClockwise();
        digCooldown = 30;
        failures++;
        if (failures >= MAX_FAILURES) {
            failures = 0;
            // Lost tool: rebuild one (bootstrap / surface trip) rather than
            // standing in a dead-end tunnel swinging at nothing.
            if (!prepareTool(plan)) {
                bootstrapping = true;
                bootstrapLog = null;
                bootstrapProgress = 0;
                bootstrapBreakTicks = 0;
            }
        }
    }

    private boolean digStaircase(Direction direction) {
        boolean dug = companion.digStaircaseStep(direction);
        if (dug) {
            CompanionMod.LOGGER.debug("[mine] staircase step {} at {}", direction,
                    companion.getBlockPos());
        }
        return dug;
    }

    private boolean digTunnel(Direction direction) {
        boolean dug = companion.digTunnelStep(direction);
        if (dug) {
            CompanionMod.LOGGER.debug("[mine] tunnel step {} at {}", direction,
                    companion.getBlockPos());
        }
        return dug;
    }

    // ------------------------------------------------------------------
    // Surface return through the mined path
    // ------------------------------------------------------------------

    private void tickReturn(ServerWorld world) {
        if (surfaceAnchor == null) {
            returning = false;
            return;
        }
        double distanceSq = companion.squaredDistanceTo(Vec3d.ofCenter(surfaceAnchor));
        if (distanceSq <= 9.0 || ++returnTicks > 1200) {
            CompanionMod.LOGGER.debug("[mine] reached surface anchor {} in {} ticks",
                    surfaceAnchor, returnTicks);
            returning = false;
            returnTicks = 0;
            returnCooldown = 200;
            surfaceAnchor = companion.getBlockPos();
            // Auto-deposit into a nearby chest when returning with a nearly full bag.
            if (companion.usedSlots() >= CompanionEntity.INVENTORY_SIZE - 2) {
                PlayerEntity owner = companion.getOwner();
                if (owner != null) {
                    companion.storage().orderDeposit(owner);
                }
            }
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 20;
            var path = companion.getNavigation().findPathTo(surfaceAnchor, 1);
            if (path != null && path.reachesTarget()) {
                companion.getNavigation().startMovingTo(surfaceAnchor.getX() + 0.5,
                        surfaceAnchor.getY(), surfaceAnchor.getZ() + 0.5, 1.2);
            } else {
                Direction direction = dominantDirection(surfaceAnchor);
                if (!companion.digStaircaseUpStep(direction)) {
                    for (Direction alt : new Direction[]{direction.rotateYClockwise(),
                            direction.rotateYCounterclockwise(), direction.getOpposite()}) {
                        if (companion.digStaircaseUpStep(alt)) {
                            break;
                        }
                    }
                }
            }
        }
    }

    private final Set<BlockPos> visitedCaveSpots = new HashSet<>();

    /** Explores open underground cave chambers when broken into during mining. */
    private boolean tickExploreCave(ServerWorld world) {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -8; dx <= 8; dx += 2) {
            for (int dz = -8; dz <= 8; dz += 2) {
                if (Math.abs(dx) < 3 && Math.abs(dz) < 3) {
                    continue;
                }
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    if (visitedCaveSpots.contains(pos) || !companion.withinWorkArea(pos)
                            || !isStandable(world, pos) || !world.getBlockState(pos.up(2)).isAir()) {
                        continue;
                    }
                    double d = origin.getSquaredDistance(pos);
                    if (d < bestDist) {
                        bestDist = d;
                        best = pos.toImmutable();
                    }
                }
            }
        }
        if (best == null) {
            return false;
        }
        var path = companion.getNavigation().findPathTo(best, 1);
        if (path == null || !path.reachesTarget()) {
            visitedCaveSpots.add(best);
            return false;
        }
        visitedCaveSpots.add(best);
        companion.getNavigation().startMovingAlong(path, 1.15);
        digCooldown = 12;
        return true;
    }

    // ------------------------------------------------------------------
    // Mining, tools and geometry
    // ------------------------------------------------------------------

    /** One tick of timed ore mining; returns true when the block was removed. */
    private boolean mineTimed(ServerWorld world, BlockPos pos) {
        if (!pos.equals(miningPos)) {
            miningPos = pos;
            breakProgress = 0;
            breakTicks = breakTicksFor(world, world.getBlockState(pos), pos);
        }
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            miningPos = null;
            return true;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(pos.getX() + 0.5, pos.getY() + 0.5,
                pos.getZ() + 0.5);
        if (--swingCooldown <= 0) {
            swingCooldown = 4;
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (--effectCooldown <= 0) {
            effectCooldown = 5;
            companion.playMiningEffects(pos, state);
        }
        lastProgressTick = world.getTime();
        companion.noteWorkProgress();
        if (++breakProgress < breakTicks) {
            return false;
        }
        breakProgress = 0;
        if (!companion.canHarvest(state)) {
            companion.markUnbreakable(pos);
            return false;
        }
        boolean harvested = companion.harvestBlock(pos);
        CompanionMod.LOGGER.debug("[mine] mined {} harvested={} at y={}",
                pos, harvested, pos.getY());
        return harvested;
    }

    private int breakTicksFor(ServerWorld world, BlockState state, BlockPos pos) {
        float hardness = Math.max(0.2F, state.getHardness(world, pos));
        ItemStack tool = companion.getMainHandStack();
        float speed = tool.getMiningSpeedMultiplier(state);
        if (speed < 1.0F) {
            speed = 1.0F;
        }
        return MathHelper.clamp((int) Math.ceil(hardness * 30.0F / speed), 5, 120);
    }

    private boolean prepareTool(CompanionMiningPlan miningPlan) {
        return switch (miningPlan.resource()) {
            case STONE -> companion.ensureTool(ToolKind.PICKAXE, 0);
            case IRON -> companion.ensureTool(ToolKind.PICKAXE, 1)
                    || companion.ensureTool(ToolKind.PICKAXE, 0);
            case DIAMOND -> companion.ensureTool(ToolKind.PICKAXE, 2)
                    || companion.ensureTool(ToolKind.PICKAXE, 1)
                    || companion.ensureTool(ToolKind.PICKAXE, 0);
        };
    }

    private void notifyMissingTool(CompanionMiningPlan miningPlan) {
        if (messageCooldown > 0) {
            return;
        }
        messageCooldown = 200;
        PlayerEntity owner = companion.getOwner();
        CompanionMod.LOGGER.debug("[mine] no suitable tool for {}", miningPlan.resource());
        if (owner != null) {
            owner.sendMessage(Text.translatable("message.companion.need_materials"), true);
        }
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos scanForOre(ServerWorld world) {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) SCAN_RADIUS * SCAN_RADIUS;
        for (BlockPos pos : BlockPos.iterate(origin.add(-SCAN_RADIUS, -SCAN_HEIGHT,
                        -SCAN_RADIUS),
                origin.add(SCAN_RADIUS, SCAN_HEIGHT, SCAN_RADIUS))) {
            BlockState state = world.getBlockState(pos);
            if (!companion.withinWorkArea(pos) || !plan.matchesOre(state) || unreachable.contains(pos)
                    || CompanionEntity.hasLavaNeighbor(world, pos)) {
                continue;
            }
            if (!companion.canHarvest(state)) {
                companion.prepareToolFor(state);
                if (!companion.canHarvest(state)) {
                    continue;
                }
            }
            if (!companion.canSeeWorkBlock(pos)) {
                continue;
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    /** Two-high standing space next to the ore, as close to it as possible. */
    @org.jetbrains.annotations.Nullable
    private BlockPos findStandNear(ServerWorld world, BlockPos ore) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(ore.add(-2, -2, -2), ore.add(2, 2, 2))) {
            if (pos.equals(ore) || !isStandable(world, pos)) {
                continue;
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    private boolean isStandable(ServerWorld world, BlockPos pos) {
        BlockPos below = pos.down();
        BlockState floor = world.getBlockState(below);
        if (floor.isAir() || !floor.isSolidBlock(world, below)
                || !floor.getFluidState().isEmpty()
                || CompanionEntity.hasLavaNeighbor(world, pos)) {
            return false;
        }
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        return feet.isAir() && head.isAir()
                && feet.getFluidState().isEmpty() && head.getFluidState().isEmpty();
    }

    private Direction dominantDirection(BlockPos target) {
        double dx = target.getX() + 0.5 - companion.getX();
        double dz = target.getZ() + 0.5 - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private Direction horizontalFacing() {
        Direction facing = companion.getHorizontalFacing();
        return facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
    }

    /** Five seconds without movement or real break progress triggers a safe escape cut. */
    private boolean tickUnstuck(ServerWorld world) {
        long now = world.getTime();
        long version = companion.getWorkProgressVersion();
        if (companion.squaredDistanceTo(progressPosition) > 0.04 || version != progressVersion) {
            progressPosition = companion.getPos();
            progressVersion = version;
            lastProgressTick = now;
        }
        if (recoveryBlock != null) {
            phase = WorkPhase.RECOVER;
            CompanionEntity.PathMineResult result = world.getBlockState(recoveryBlock).isAir()
                    ? CompanionEntity.PathMineResult.CLEARED : companion.mineWorkBlock(recoveryBlock);
            if (result != CompanionEntity.PathMineResult.MINING) {
                recoveryBlock = null;
                digCooldown = 0;
                lastProgressTick = now;
                if (result == CompanionEntity.PathMineResult.CLEARED) {
                    digDirection = recoveryDirection;
                    companion.digTunnelStep(recoveryDirection);
                }
            }
            return true;
        }
        if (now - lastProgressTick < 100 || (returning && surfaceAnchor != null
                && companion.squaredDistanceTo(Vec3d.ofCenter(surfaceAnchor)) <= 9.0)) {
            return false;
        }
        companion.getNavigation().stop();
        companion.resetMiningProgress();
        BlockPos feet = companion.getBlockPos();
        for (Direction direction : new Direction[]{digDirection, digDirection.rotateYClockwise(),
                digDirection.rotateYCounterclockwise(), digDirection.getOpposite()}) {
            for (BlockPos pos : new BlockPos[]{feet.offset(direction).up(), feet.offset(direction),
                    feet.offset(direction).up(2)}) {
                if (companion.canClearWorkBlock(pos)) {
                    recoveryDirection = direction;
                    recoveryBlock = pos;
                    phase = WorkPhase.RECOVER;
                    companion.mineWorkBlock(pos);
                    return true;
                }
            }
        }
        // Clear headroom when wedged below a low ceiling; preserve the floor.
        if (companion.canClearWorkBlock(feet.up(2))) {
            recoveryDirection = digDirection;
            recoveryBlock = feet.up(2);
            companion.mineWorkBlock(recoveryBlock);
            return true;
        }
        lastProgressTick = now;
        digDirection = digDirection.rotateYClockwise();
        companion.getNavigation().startMovingTo(companion.getX() + digDirection.getOffsetX() * 3,
                companion.getY(), companion.getZ() + digDirection.getOffsetZ() * 3, 1.15);
        return true;
    }
}
