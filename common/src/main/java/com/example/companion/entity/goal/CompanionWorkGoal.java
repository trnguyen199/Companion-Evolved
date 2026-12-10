package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.ToolKind;
import com.example.companion.entity.TreeChopper;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Shared worker for chopping logs, mining stone or diamond ore and harvesting crops.
 * The companion crafts and holds the right tool, swings its arm with hit particles,
 * and, in mining modes, digs a staircase down when nothing is left around it.
 */
public final class CompanionWorkGoal extends Goal {
    private static final int SEARCH_RADIUS = 16;
    private static final int SEARCH_HEIGHT = 8;
    private static final int WOODCUT_SEARCH_RADIUS = 24;
    private static final int WOODCUT_SEARCH_HEIGHT = 12;

    private final CompanionEntity companion;
    private final Map<BlockPos, Long> skipUntil = new HashMap<>();
    private BlockPos target;
    private int blockBreakTicks;
    private int breakProgress;
    private int scanCooldown;
    private int repathCooldown;
    private int approachTicks;
    private int swingCooldown;
    private int effectCooldown;
    private int toolMessageCooldown;

    private boolean staircase;
    private boolean bootstrapping;
    private Direction digDirection;
    private int stairCooldown;
    private int stairScanCooldown;

    public CompanionWorkGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().isWorkMode() || companion.getWorkMode().isFishing()
                || companion.getWorkMode().isSheltering() || companion.hasTask()
                // Whole-tree chopping and deep mining are owned by their own
                // state-machine goals; this worker only harvests crops now.
                || companion.getWorkMode() == CompanionMode.WOODCUT
                || companion.getWorkMode().isMining()
                || !companion.ownerIsNearby() || companion.getHazardCooldown() > 0
                || companion.isPerformingPhysicalAction()) {
            return false;
        }
        if (toolMessageCooldown > 0) {
            toolMessageCooldown--;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = 10;
        target = findTarget(SEARCH_RADIUS, SEARCH_HEIGHT, 0);
        if (target == null && companion.getWorkMode() == CompanionMode.WOODCUT) {
            // No tree within reach: sweep a wider ring before giving up on the order.
            target = findTarget(WOODCUT_SEARCH_RADIUS, WOODCUT_SEARCH_HEIGHT,
                    SEARCH_RADIUS + 1);
        }
        staircase = false;
        bootstrapping = false;
        if (target != null) {
            if (!prepareTool()) {
                // No tool yet. Like a player starting out, punch a log by hand and
                // craft from that wood instead of silently refusing the order.
                if (companion.getWorkMode() == CompanionMode.WOODCUT) {
                    bootstrapping = true;
                    startBreaking();
                    return true;
                }
                BlockPos log = findLogTarget(SEARCH_RADIUS, SEARCH_HEIGHT);
                if (log != null) {
                    target = log;
                    bootstrapping = true;
                    startBreaking();
                    return true;
                }
                notifyMissingMaterials();
                target = null;
                return false;
            }
            startBreaking();
            return true;
        }
        if (companion.getWorkMode().isMining()) {
            if (!prepareTool()) {
                BlockPos log = findLogTarget(SEARCH_RADIUS, SEARCH_HEIGHT);
                if (log != null) {
                    target = log;
                    bootstrapping = true;
                    startBreaking();
                    return true;
                }
                notifyMissingMaterials();
                return false;
            }
            target = findTarget(SEARCH_RADIUS, SEARCH_HEIGHT, 0);
            if (target != null) {
                startBreaking();
                return true;
            }
            staircase = true;
            digDirection = horizontalFacing();
            digProgressReset();
            stairCooldown = 0;
            stairScanCooldown = 30;
            return true;
        }
        return false;
    }

    @Override
    public boolean shouldContinue() {
        if (!companion.getWorkMode().isWorkMode() || companion.getWorkMode().isFishing()
                || companion.getWorkMode().isSheltering() || companion.hasTask()
                || !companion.ownerIsNearby() || companion.getHazardCooldown() > 0) {
            return false;
        }
        if (staircase) {
            return companion.getWorkMode().isMining()
                    && companion.getBlockPos().getY() > companion.getWorld().getBottomY() + 3;
        }
        if (target == null) {
            return false;
        }
        BlockState state = companion.getWorld().getBlockState(target);
        if (bootstrapping) {
            return state.isIn(BlockTags.LOGS)
                    && companion.squaredDistanceTo(Vec3d.ofCenter(target)) < 32.0 * 32.0;
        }
        return isTarget(state, target)
                && companion.squaredDistanceTo(Vec3d.ofCenter(target)) < 32.0 * 32.0;
    }

    @Override
    public void tick() {
        if (staircase) {
            tickStaircase();
            return;
        }
        if (target == null) {
            return;
        }
        BlockState state = companion.getWorld().getBlockState(target);
        boolean stillValid = bootstrapping ? state.isIn(BlockTags.LOGS) : isTarget(state, target);
        if (!stillValid) {
            target = null;
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) > 6.25) {
            if (++approachTicks > (companion.getWorkMode().isMining() ? 80 : 260)) {
                skipUntil.put(target, companion.getWorld().getTime() + 220);
                target = null;
                return;
            }
            if (--repathCooldown <= 0) {
                repathCooldown = 10;
                companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY(),
                        target.getZ() + 0.5, 1.15);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5);
        if (--swingCooldown <= 0) {
            swingCooldown = 4;
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (--effectCooldown <= 0) {
            effectCooldown = 6;
            companion.playMiningEffects(target, state);
        }
        if (++breakProgress >= blockBreakTicks) {
            if (!companion.harvestBlock(target)) {
                // Stop the endless swing loop on an unbreakable target.
                companion.markUnbreakable(target);
                target = null;
                breakProgress = 0;
                scanCooldown = 20;
                return;
            }
            target = null;
            breakProgress = 0;
            scanCooldown = 4;
            if (bootstrapping && prepareTool()) {
                bootstrapping = false;
            }
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        target = null;
        staircase = false;
        bootstrapping = false;
        breakProgress = 0;
    }

    // ------------------------------------------------------------------
    // Staircase mining
    // ------------------------------------------------------------------

    private void tickStaircase() {
        if (--stairScanCooldown <= 0) {
            stairScanCooldown = 30;
            upgradePickaxe();
            BlockPos found = findTarget(SEARCH_RADIUS, SEARCH_HEIGHT, 0);
            if (found != null) {
                target = found;
                staircase = false;
                if (!prepareTool()) {
                    target = null;
                    return;
                }
                startBreaking();
                return;
            }
        }
        if (--stairCooldown > 0) {
            return;
        }
        stairCooldown = 8;
        Direction direction = digDirection == null ? horizontalFacing() : digDirection;
        if (companion.digStaircaseStep(direction)) {
            digDirection = direction;
            return;
        }
        for (Direction alternative : new Direction[]{direction.rotateYClockwise(),
                direction.rotateYCounterclockwise(), direction.getOpposite()}) {
            if (companion.digStaircaseStep(alternative)) {
                digDirection = alternative;
                return;
            }
        }
        stairCooldown = 40;
    }

    private void upgradePickaxe() {
        int tier = companion.getToolTier(ToolKind.PICKAXE);
        int wanted = companion.getWorkMode() == CompanionMode.MINE_STONE ? 1 : 2;
        if (tier >= wanted) {
            return;
        }
        if (!companion.ensureTool(ToolKind.PICKAXE, wanted) && tier < 1) {
            companion.ensureTool(ToolKind.PICKAXE, 1);
        }
        if (companion.getToolTier(ToolKind.PICKAXE) < 0) {
            companion.ensureTool(ToolKind.PICKAXE, 0);
        }
    }

    private void digProgressReset() {
        breakProgress = 0;
        approachTicks = 0;
        swingCooldown = 0;
        effectCooldown = 0;
    }

    private Direction horizontalFacing() {
        Direction facing = companion.getHorizontalFacing();
        return facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
    }

    // ------------------------------------------------------------------
    // Tools and targets
    // ------------------------------------------------------------------

    private boolean prepareTool() {
        return switch (companion.getWorkMode()) {
            case WOODCUT -> companion.ensureTool(ToolKind.AXE, 0);
            case MINE_STONE -> companion.ensureTool(ToolKind.PICKAXE, 0);
            case MINE_DIAMOND -> companion.ensureTool(ToolKind.PICKAXE, 2)
                    || companion.ensureTool(ToolKind.PICKAXE, 1)
                    || companion.ensureTool(ToolKind.PICKAXE, 0);
            case FARM -> true;
            default -> false;
        };
    }

    private void notifyMissingMaterials() {
        if (toolMessageCooldown > 0) {
            return;
        }
        toolMessageCooldown = 200;
        PlayerEntity owner = companion.getOwner();
        if (owner != null) {
            owner.sendMessage(Text.translatable("message.companion.need_materials"), true);
        }
    }

    private void startBreaking() {
        blockBreakTicks = breakTicksFor(companion.getWorld().getBlockState(target), target);
        digProgressReset();
        scanCooldown = 4;
    }

    private int breakTicksFor(BlockState state, BlockPos pos) {
        float hardness = state.getHardness(companion.getWorld(), pos);
        ItemStack tool = companion.getMainHandStack();
        float speed = tool.getMiningSpeedMultiplier(state);
        if (speed < 1.0F) {
            speed = 1.0F;
        }
        float multiplier = companion.canHarvest(state) ? 30.0F : 90.0F;
        return MathHelper.clamp((int) Math.ceil(Math.max(0.2F, hardness) * multiplier / speed),
                6, 160);
    }

    private boolean isTarget(BlockState state, BlockPos pos) {
        if (state.isAir() || state.getHardness(companion.getWorld(), pos) < 0) {
            return false;
        }
        CompanionMode mode = companion.getWorkMode();
        return switch (mode) {
            case WOODCUT -> state.isIn(BlockTags.LOGS)
                    && companion.getWorld() instanceof net.minecraft.server.world.ServerWorld sw
                    && TreeChopper.isNaturalTree(sw, pos);
            case MINE_STONE -> isStone(state) && companion.canHarvest(state);
            case MINE_DIAMOND -> (isDiamondOre(state) || isIronOre(state))
                    && companion.canHarvest(state);
            case FARM -> CompanionEntity.isMatureCrop(state);
            default -> false;
        };
    }

    private static boolean isStone(BlockState state) {
        return state.isOf(Blocks.STONE) || state.isOf(Blocks.DEEPSLATE)
                || state.isOf(Blocks.GRANITE) || state.isOf(Blocks.DIORITE)
                || state.isOf(Blocks.ANDESITE) || state.isOf(Blocks.TUFF)
                || state.isOf(Blocks.CALCITE);
    }

    private static boolean isDiamondOre(BlockState state) {
        return state.isOf(Blocks.DIAMOND_ORE) || state.isOf(Blocks.DEEPSLATE_DIAMOND_ORE);
    }

    private static boolean isIronOre(BlockState state) {
        return state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE);
    }

    private BlockPos findLogTarget(int radius, int height) {
        return findTarget(radius, height, 0, (state, pos) -> state.isIn(BlockTags.LOGS)
                && companion.getWorld() instanceof net.minecraft.server.world.ServerWorld sw
                && TreeChopper.isNaturalTree(sw, pos));
    }

    private BlockPos findTarget(int radius, int height, int minRadius) {
        return findTarget(radius, height, minRadius, this::isTarget);
    }

    private BlockPos findTarget(int radius, int height, int minRadius,
                                BiPredicate<BlockState, BlockPos> matches) {
        BlockPos origin = companion.getBlockPos();
        long now = companion.getWorld().getTime();
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        BlockPos best = null;
        double bestDistance = (double) radius * radius;
        int innerSquared = minRadius * minRadius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int horizontal = dx * dx + dz * dz;
                if (horizontal > radius * radius || horizontal < innerSquared) {
                    continue;
                }
                for (int dy = -height; dy <= height; dy++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    // Never mine the block it is standing on: a player digs forward,
                    // not straight down into its own footing.
                    if (companion.getWorkMode().isMining() && dy == -1 && dx == 0 && dz == 0) {
                        continue;
                    }
                    Long skip = skipUntil.get(cursor);
                    if (skip != null && skip > now) {
                        continue;
                    }
                    BlockState state = companion.getWorld().getBlockState(cursor);
                    if (state.isAir() || state.getHardness(companion.getWorld(), cursor) < 0
                            || !matches.test(state, cursor)
                            || companion.isUnbreakable(cursor.toImmutable())
                            || CompanionEntity.hasLavaNeighbor(companion.getWorld(), cursor)) {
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
}
