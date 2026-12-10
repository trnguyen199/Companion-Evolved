package com.example.companion.entity.goal;

import com.example.companion.CompanionMod;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.ToolKind;
import com.example.companion.entity.TreeChopper;
import com.example.companion.entity.WorkPhase;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Chops one whole tree at a time. The connected log cluster is found by field
 * flood fill, so a neighbouring tree or a plank wall is never touched. The
 * companion walks to the trunk, chops from the bottom up, towers on real blocks
 * when the upper logs are out of reach, then walks back down and removes the
 * scaffolding it placed before declaring the tree finished.
 */
public final class CompanionTreeChopGoal extends Goal {
    private static final double REACH_SQUARED = 4.5 * 4.5;
    private static final int SEARCH_RADIUS = 24;
    private static final int SEARCH_HEIGHT = 12;
    private static final int SCAN_INTERVAL = 10;
    private static final int MAX_APPROACH_TICKS = 260;
    private static final int MAX_STUCK_PILLARS = 96;

    private final CompanionEntity companion;
    private final Set<BlockPos> skipped = new HashSet<>();

    private WorkPhase phase = WorkPhase.IDLE;
    private TreeChopper.Tree tree;
    @org.jetbrains.annotations.Nullable
    private BlockPos workSpot;
    @org.jetbrains.annotations.Nullable
    private BlockPos target;

    private int scanCooldown;
    private int repathCooldown;
    private int approachTicks;
    private int swingCooldown;
    private int effectCooldown;
    private int breakTicks;
    private int breakProgress;
    private int cleanupCooldown;
    private int cleanupProgress;
    private int pillarsPlaced;
    private BlockPos breakingPos;
    private boolean roaming;
    private int roamHeading;
    private int roamRepathCooldown;
    private BlockPos roamTarget;

    public CompanionTreeChopGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.getWorkMode() != CompanionMode.WOODCUT
                || companion.hasTask() || companion.isFleeing() || companion.isSleeping()
                || !companion.ownerIsNearby() || companion.getHazardCooldown() > 0
                || companion.isPerformingPhysicalAction()) {
            return false;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = SCAN_INTERVAL;
        if (companion.getWorld() instanceof ServerWorld resumeWorld
                && ((tree != null && !tree.isFinished(resumeWorld)) || companion.hasScaffold())) {
            roaming = false;
            companion.setExploringForWork(false);
            phase = WorkPhase.ANALYZE;
            return true;
        }
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        BlockPos seed = findNearestLog();
        if (seed == null) {
            if (hasNearbyDroppedItems(world)) {
                return false;
            }
            roaming = true;
            tree = null;
            target = null;
            phase = WorkPhase.NAVIGATE;
            return true;
        }
        // Player-built log walls and cabins have no canopy: never chop them.
        if (!TreeChopper.isNaturalTree(world, seed)) {
            skipped.add(seed);
            scanCooldown = 20;
            return false;
        }
        TreeChopper.Tree found = TreeChopper.findTree(world, seed);
        if (found == null) {
            return false;
        }
        roaming = false;
        companion.setExploringForWork(false);
        tree = found;
        workSpot = findWorkSpot(world, seed);
        target = null;
        skipped.clear();
        pillarsPlaced = 0;
        phase = WorkPhase.ANALYZE;
        if (companion.getToolTier(ToolKind.AXE) < 0) {
            // A player with empty hands can still punch the first log and craft
            // an axe from it; ensureTool does that as soon as wood is available.
            companion.ensureTool(ToolKind.AXE, 0);
        }
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getWorld().isClient || companion.getWorkMode() != CompanionMode.WOODCUT
                || companion.hasTask() || companion.isFleeing() || companion.isSleeping()
                || !companion.ownerIsNearby() || companion.getHazardCooldown() > 0) {
            return false;
        }
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return false;
        }
        if (tree != null && !tree.isFinished(world)) {
            return true;
        }
        if (companion.hasScaffold()) {
            return true;
        }
        return roaming && !hasNearbyDroppedItems(world);
    }

    @Override
    public void start() {
        companion.setTreeWorkActive(!roaming);
        companion.setExploringForWork(roaming);
        approachTicks = 0;
        breakProgress = 0;
        repathCooldown = 0;
        swingCooldown = 0;
        effectCooldown = 0;
        cleanupCooldown = 0;
        cleanupProgress = 0;
        roamRepathCooldown = 0;
        CompanionMod.LOGGER.debug("[tree] start at {}, tree logs={}, roaming={}",
                companion.getBlockPos(), tree == null ? 0 : tree.logs().size(), roaming);
        companion.getNavigation().stop();
    }

    @Override
    public void stop() {
        companion.setTreeWorkActive(false);
        companion.setExploringForWork(false);
        roaming = false;
        roamTarget = null;
    }

    @Override
    public void tick() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (companion.isPerformingPhysicalAction()) {
            return;
        }
        if (roaming) {
            tickRoamForTrees(world);
            return;
        }
        if (tree == null) {
            if (companion.hasScaffold()) {
                tickCleanup(world);
            } else {
                roaming = true;
                companion.setTreeWorkActive(false);
                companion.setExploringForWork(true);
            }
            return;
        }
        if (phase == WorkPhase.CLEANUP || tree.isFinished(world)) {
            tickCleanup(world);
            return;
        }
        List<BlockPos> remaining = TreeChopper.chopOrder(tree, world, companion.getPos());
        remaining.removeIf(skipped::contains);
        remaining.removeIf(pos -> !companion.withinWorkArea(pos));
        if (remaining.isEmpty()) {
            // Logs may be unreachable; verify before clearing the tree reference.
            if (skipped.isEmpty()) {
                tickCleanup(world);
            } else {
                abandonTree("no reachable logs left");
            }
            return;
        }
        target = remaining.get(0);
        BlockPos blockingLeaf = findBlockingLeaf(world, target);
        if (blockingLeaf != null) {
            phase = WorkPhase.EXECUTE;
            tickBreak(world, blockingLeaf);
            return;
        }
        double distanceSq = companion.squaredDistanceTo(Vec3d.ofCenter(target));
        if (distanceSq <= REACH_SQUARED && companion.canSeeWorkBlock(target)) {
            phase = WorkPhase.EXECUTE;
            tickBreak(world, target);
            return;
        }
        phase = WorkPhase.NAVIGATE;
        if (tryPillarToReach(world, target)) {
            approachTicks = 0;
            return;
        }
        if (distanceSq <= REACH_SQUARED) {
            phase = WorkPhase.EXECUTE;
            tickBreak(world, target);
            return;
        }
        tickApproach(world, target);
    }

    // ------------------------------------------------------------------
    // Chopping
    // ------------------------------------------------------------------

    private void tickBreak(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.isIn(BlockTags.LOGS) && !state.isIn(BlockTags.LEAVES)) {
            target = null;
            breakProgress = 0;
            return;
        }
        if (!companion.prepareToolFor(state)) { return; }
        if (!pos.equals(breakingPos)) {
            breakingPos = pos.toImmutable();
            breakProgress = 0;
            breakTicks = 0;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(pos.getX() + 0.5, pos.getY() + 0.5,
                pos.getZ() + 0.5);
        if (--swingCooldown <= 0) {
            swingCooldown = 4;
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (--effectCooldown <= 0) {
            effectCooldown = 6;
            companion.playMiningEffects(pos, state);
        }
        if (breakTicks <= 0) {
            breakTicks = breakTicksFor(world, state, pos);
        }
        companion.noteWorkProgress();
        if (++breakProgress < breakTicks) {
            return;
        }
        breakProgress = 0;
        breakTicks = 0;
        if (!companion.harvestBlock(pos)) {
            // Unbreakable (or out of area): remember and let the goal move on
            // instead of freezing with a swinging arm.
            companion.markUnbreakable(pos);
            if (tree != null && tree.isFinished(world)) {
                phase = WorkPhase.VERIFY;
                cleanupCooldown = 0;
            }
            target = null;
            return;
        }
        breakingPos = null;
        CompanionMod.LOGGER.debug("[tree] chopped {} harvested={} remaining={}",
                pos, true, tree.remaining(world).size() - 1);
        target = null;
        if (companion.getToolTier(ToolKind.AXE) < 0) {
            companion.ensureTool(ToolKind.AXE, 0);
        }
        if (tree.isFinished(world)) {
            phase = WorkPhase.VERIFY;
            cleanupCooldown = 0;
        }
    }

    private int breakTicksFor(ServerWorld world, BlockState state, BlockPos pos) {
        float hardness = Math.max(0.2F, state.getHardness(world, pos));
        ItemStack tool = companion.getMainHandStack();
        float speed = tool.getMiningSpeedMultiplier(state);
        if (speed < 1.0F) {
            speed = 1.0F;
        }
        float multiplier = companion.canHarvest(state) ? 24.0F : 70.0F;
        return MathHelper.clamp((int) Math.ceil(hardness * multiplier / speed), 4, 120);
    }

    // ------------------------------------------------------------------
    // Approach and scaffolding
    // ------------------------------------------------------------------

    private void tickApproach(ServerWorld world, BlockPos pos) {
        if (++approachTicks > MAX_APPROACH_TICKS) {
            abandonTree("approach timed out at " + pos);
            return;
        }
        BlockPos stand = workSpot;
        if (stand == null || !isStandable(world, stand)) {
            stand = findWorkSpot(world, pos);
            workSpot = stand;
        }
        if (stand == null) {
            abandonTree("no standing spot near " + pos);
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 12;
            companion.getNavigation().startMovingTo(stand.getX() + 0.5, stand.getY(),
                    stand.getZ() + 0.5, 1.15);
        }
    }

    /**
     * Towers one block when the next log is above the head but the companion is
     * already in the right column. Real jump plus a real block under the feet.
     */
    private boolean tryPillarToReach(ServerWorld world, BlockPos pos) {
        double dx = pos.getX() + 0.5 - companion.getX();
        double dz = pos.getZ() + 0.5 - companion.getZ();
        boolean closeEnough = dx * dx + dz * dz <= 3.5 * 3.5;
        int rise = pos.getY() + 1 - companion.getBlockY();
        if (!closeEnough || rise < 2 || !companion.isOnGround()) {
            return false;
        }
        if (findBlockingLeaf(world, pos) != null) {
            return false;
        }
        if (pillarsPlaced >= MAX_STUCK_PILLARS) {
            return false;
        }
        if (!companion.hasCraftableBuildingBlock()) {
            return false;
        }
        if (!companion.ensureBuildingBlocks(1)) {
            return false;
        }
        if (companion.pillarStep()) {
            pillarsPlaced++;
            CompanionMod.LOGGER.debug("[tree] pillar step {} to reach log at {}",
                    pillarsPlaced, pos);
            return true;
        }
        return false;
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos findBlockingLeaf(ServerWorld world, BlockPos logTarget) {
        if (logTarget.getY() > companion.getBlockY() + 1) {
            BlockPos head = companion.getBlockPos().up();
            if (world.getBlockState(head).isIn(BlockTags.LEAVES)) {
                return head;
            }
            BlockPos overhead = companion.getBlockPos().up(2);
            if (world.getBlockState(overhead).isIn(BlockTags.LEAVES)) {
                return overhead;
            }
        }
        var hit = world.raycast(new net.minecraft.world.RaycastContext(
                companion.getEyePos(), Vec3d.ofCenter(logTarget),
                net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
                net.minecraft.world.RaycastContext.FluidHandling.NONE, companion));
        if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
            if (!hitPos.equals(logTarget) && world.getBlockState(hitPos).isIn(BlockTags.LEAVES)
                    && companion.squaredDistanceTo(Vec3d.ofCenter(hitPos)) <= REACH_SQUARED) {
                return hitPos.toImmutable();
            }
        }
        if (!companion.canSeeWorkBlock(logTarget)) {
            double logDistSq = companion.squaredDistanceTo(Vec3d.ofCenter(logTarget));
            for (net.minecraft.util.math.Direction dir : net.minecraft.util.math.Direction.values()) {
                BlockPos adj = logTarget.offset(dir);
                if (world.getBlockState(adj).isIn(BlockTags.LEAVES)) {
                    double adjDistSq = companion.squaredDistanceTo(Vec3d.ofCenter(adj));
                    if (adjDistSq <= REACH_SQUARED && adjDistSq <= logDistSq + 1.0) {
                        return adj.toImmutable();
                    }
                }
            }
        }
        return null;
    }

    private void tickRoamForTrees(ServerWorld world) {
        companion.setTreeWorkActive(false);
        companion.setExploringForWork(true);
        if (--scanCooldown <= 0) {
            scanCooldown = 12;
            BlockPos seed = findNearestLog();
            if (seed != null && TreeChopper.isNaturalTree(world, seed)) {
                TreeChopper.Tree found = TreeChopper.findTree(world, seed);
                if (found != null) {
                    roaming = false;
                    roamTarget = null;
                    companion.setExploringForWork(false);
                    companion.setTreeWorkActive(true);
                    tree = found;
                    workSpot = findWorkSpot(world, seed);
                    target = null;
                    skipped.clear();
                    pillarsPlaced = 0;
                    phase = WorkPhase.ANALYZE;
                    if (companion.getToolTier(ToolKind.AXE) < 0) {
                        companion.ensureTool(ToolKind.AXE, 0);
                    }
                    return;
                }
            }
        }
        if (roamTarget != null && companion.squaredDistanceTo(Vec3d.ofBottomCenter(roamTarget)) <= 4.0) {
            roamTarget = null;
        }
        if (--roamRepathCooldown <= 0 || roamTarget == null || !companion.isNavigating()) {
            roamRepathCooldown = 25;
            BlockPos origin = companion.getBlockPos();
            for (int attempt = 0; attempt < 8; attempt++) {
                double angle = ((roamHeading + attempt) % 8) * (Math.PI / 4.0);
                int dx = (int) Math.round(Math.cos(angle) * 10.0);
                int dz = (int) Math.round(Math.sin(angle) * 10.0);
                for (int dy = 2; dy >= -2; dy--) {
                    BlockPos candidate = origin.add(dx, dy, dz);
                    if (companion.withinWorkArea(candidate) && isStandable(world, candidate)) {
                        roamTarget = candidate.toImmutable();
                        roamHeading = (roamHeading + attempt + 1) % 8;
                        companion.getNavigation().startMovingTo(
                                roamTarget.getX() + 0.5, roamTarget.getY(), roamTarget.getZ() + 0.5, 1.05);
                        return;
                    }
                }
            }
            roamHeading = (roamHeading + 1) % 8;
        }
    }

    private boolean hasNearbyDroppedItems(ServerWorld world) {
        return !world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
                companion.getBoundingBox().expand(10.0),
                item -> item.isAlive() && !item.isRemoved()
                        && !item.getStack().isEmpty()
                        && companion.canAccept(item.getStack())).isEmpty();
    }

    private void abandonTree(String reason) {
        companion.setTreeWorkActive(false);
        CompanionMod.LOGGER.debug("[tree] abandoning tree: {}", reason);
        tree = null;
        target = null;
        skipped.clear();
        breakProgress = 0;
        breakTicks = 0;
        scanCooldown = 40;
        phase = WorkPhase.IDLE;
        companion.getNavigation().stop();
    }

    // ------------------------------------------------------------------
    // Cleanup: verify the tree and remove the tower
    // ------------------------------------------------------------------

    private void tickCleanup(ServerWorld world) {
        phase = WorkPhase.CLEANUP;
        if (tree != null && !tree.isFinished(world)) {
            // Something reappeared under the tree; verify again from the top.
            phase = WorkPhase.ANALYZE;
            cleanupProgress = 0;
            return;
        }
        if (!companion.isOnGround()) {
            return;
        }
        if (--cleanupCooldown > 0) {
            return;
        }
        cleanupCooldown = 1;
        List<BlockPos> blocks = companion.scaffoldBlocksDescending();
        if (blocks.isEmpty()) {
            finishTree();
            return;
        }
        BlockPos pos = blocks.get(0);
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            companion.forgetScaffold(pos);
            return;
        }
        double distanceSq = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
        if (distanceSq > REACH_SQUARED) {
            BlockPos dest = workSpot != null ? workSpot : pos;
            companion.getNavigation().startMovingTo(dest.getX() + 0.5,
                    dest.getY(), dest.getZ() + 0.5, 1.15);
            return;
        }
        companion.getLookControl().lookAt(pos.getX() + 0.5, pos.getY() + 0.5,
                pos.getZ() + 0.5);
        companion.getNavigation().stop();
        if (++cleanupProgress < 8) {
            companion.swingHand(Hand.MAIN_HAND);
            companion.playMiningEffects(pos, state);
            return;
        }
        cleanupProgress = 0;
        companion.swingHand(Hand.MAIN_HAND, true);
        cleanupCooldown = 6;
        companion.harvestBlock(pos);
        companion.forgetScaffold(pos);
        CompanionMod.LOGGER.debug("[tree] removed scaffold block {} left={}",
                pos, companion.scaffoldBlocksDescending().size());
    }

    private void finishTree() {
        companion.setTreeWorkActive(false);
        phase = WorkPhase.COMPLETE;
        CompanionMod.LOGGER.debug("[tree] complete at {}", companion.getBlockPos());
        tree = null;
        target = null;
        skipped.clear();
        workSpot = null;
        pillarsPlaced = 0;
        scanCooldown = 20;
        companion.getNavigation().stop();
    }

    // ------------------------------------------------------------------
    // Search helpers
    // ------------------------------------------------------------------

    @org.jetbrains.annotations.Nullable
    private BlockPos findNearestLog() {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) SEARCH_RADIUS * SEARCH_RADIUS;
        for (BlockPos pos : BlockPos.iterate(origin.add(-SEARCH_RADIUS, -SEARCH_HEIGHT,
                        -SEARCH_RADIUS),
                origin.add(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (!companion.withinWorkArea(pos) || skipped.contains(pos)
                    || !companion.getWorld().getBlockState(pos).isIn(BlockTags.LOGS)
                    || companion.isUnbreakable(pos)
                    || !(companion.getWorld() instanceof net.minecraft.server.world.ServerWorld scanWorld)
                    || CompanionEntity.hasLavaNeighbor(scanWorld, pos)
                    || !TreeChopper.isNaturalTree(scanWorld, pos)) {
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

    /** A two-high standing space next to the tree, nearest to the companion. */
    @org.jetbrains.annotations.Nullable
    private BlockPos findWorkSpot(ServerWorld world, BlockPos seed) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(seed.add(-3, -2, -3), seed.add(3, 2, 3))) {
            if (!isStandable(world, pos)) {
                continue;
            }
            BlockState at = world.getBlockState(pos);
            if (at.isIn(BlockTags.LOGS)) {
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
        BlockState floor = world.getBlockState(pos.down());
        if (floor.isAir() || !floor.isSolidBlock(world, pos.down())
                || !floor.getFluidState().isEmpty()
                || CompanionEntity.hasLavaNeighbor(world, pos)) {
            return false;
        }
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        return feet.isAir() && head.isAir()
                && feet.getFluidState().isEmpty() && head.getFluidState().isEmpty();
    }
}
