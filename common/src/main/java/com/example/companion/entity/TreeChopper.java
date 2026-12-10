package com.example.companion.entity;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds a whole tree as one connected cluster of logs. A vanilla tree trunk is
 * a connected group of log blocks, including diagonal branches, so flood filling the log tag
 * finds every log of the tree without pulling in nearby, separate trees or the
 * player's plank walls.
 */
public final class TreeChopper {
    /** Sanity caps so a giant player-built log tower cannot hang the server. */
    private static final int MAX_LOGS = 256;
    private static final int MAX_RADIUS = 12;
    private static final int MAX_HEIGHT = 96;
    private static final int MAX_DEPTH = 6;

    private TreeChopper() {
    }

    /** A tree and the log block type it was seeded from. */
    public record Tree(Set<BlockPos> logs, net.minecraft.block.Block logBlock) {
        public boolean isFinished(ServerWorld world) {
            for (BlockPos pos : logs) {
                if (world.getBlockState(pos).isIn(BlockTags.LOGS)) {
                    return false;
                }
            }
            return true;
        }

        public List<BlockPos> remaining(ServerWorld world) {
            List<BlockPos> left = new ArrayList<>();
            for (BlockPos pos : logs) {
                if (world.getBlockState(pos).isIn(BlockTags.LOGS)) {
                    left.add(pos);
                }
            }
            return left;
        }
    }

    /** Flood-fills the connected log cluster that contains {@code seed}. */
    public static Tree findTree(ServerWorld world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.isIn(BlockTags.LOGS)) {
            return null;
        }
        Set<BlockPos> logs = new LinkedHashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        open.add(seed.toImmutable());
        int minX = seed.getX() - MAX_RADIUS;
        int maxX = seed.getX() + MAX_RADIUS;
        int minZ = seed.getZ() - MAX_RADIUS;
        int maxZ = seed.getZ() + MAX_RADIUS;
        int minY = seed.getY() - MAX_DEPTH;
        int maxY = seed.getY() + MAX_HEIGHT;
        while (!open.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos pos = open.poll();
            if (!logs.add(pos)) {
                continue;
            }
            for (BlockPos neighbour : BlockPos.iterate(pos.add(-1, -1, -1), pos.add(1, 1, 1))) {
                BlockPos next = neighbour.toImmutable();
                if (next.getX() < minX || next.getX() > maxX
                        || next.getZ() < minZ || next.getZ() > maxZ
                        || next.getY() < minY || next.getY() > maxY
                        || logs.contains(next)) {
                    continue;
                }
                if (world.getBlockState(next).isIn(BlockTags.LOGS)) {
                    open.add(next.toImmutable());
                }
            }
        }
        return logs.isEmpty() ? null : new Tree(Set.copyOf(logs), seedState.getBlock());
    }

    /**
     * A real forest tree has leaves attached to its trunk, or is a small
     * standalone vertical trunk not connected to any player building blocks.
     * Player-built log walls, log cabins and house pillars are rejected.
     */
    public static boolean isNaturalTree(ServerWorld world, BlockPos seed) {
        Tree tree = findTree(world, seed);
        return tree != null && (hasLeaves(world, tree) || isStandaloneTrunk(world, tree));
    }

    private static boolean isStandaloneTrunk(ServerWorld world, Tree tree) {
        if (tree.logs().isEmpty() || tree.logs().size() > 8) {
            return false;
        }
        BlockPos first = tree.logs().iterator().next();
        for (BlockPos log : tree.logs()) {
            if (log.getX() != first.getX() || log.getZ() != first.getZ()) {
                return false;
            }
            for (BlockPos neighbour : BlockPos.iterate(log.add(-1, -1, -1), log.add(1, 1, 1))) {
                BlockState state = world.getBlockState(neighbour);
                if (state.isIn(BlockTags.PLANKS) || state.isIn(BlockTags.DOORS)
                        || state.isIn(BlockTags.FENCES) || state.isIn(BlockTags.FENCE_GATES)
                        || state.isIn(BlockTags.STAIRS) || state.isIn(BlockTags.SLABS)
                        || state.isIn(BlockTags.BEDS)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** True when any log of the cluster touches leaves within two blocks. */
    public static boolean hasLeaves(ServerWorld world, Tree tree) {
        for (BlockPos log : tree.logs()) {
            for (BlockPos neighbour : BlockPos.iterate(log.add(-2, -2, -2), log.add(2, 2, 2))) {
                if (world.getBlockState(neighbour).isIn(BlockTags.LEAVES)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Remaining logs ordered for a player-like chop: lowest first, then nearest,
     * so the companion works up the trunk instead of trying the crown first.
     */
    public static List<BlockPos> chopOrder(Tree tree, ServerWorld world, Vec3d from) {
        List<BlockPos> left = tree.remaining(world);
        left.sort(Comparator
                .comparingInt(BlockPos::getY)
                .thenComparingDouble(pos -> Vec3d.ofCenter(pos).squaredDistanceTo(from)));
        return left;
    }

    /** Connected ore blocks of the same material, used for vein mining. */
    public static Set<BlockPos> connectedVein(ServerWorld world, BlockPos seed,
                                              java.util.function.Predicate<BlockState> matches,
                                              int maxBlocks) {
        Set<BlockPos> found = new LinkedHashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        BlockState seedState = world.getBlockState(seed);
        if (!matches.test(seedState)) {
            return found;
        }
        open.add(seed.toImmutable());
        int minX = seed.getX() - 8;
        int maxX = seed.getX() + 8;
        int minZ = seed.getZ() - 8;
        int maxZ = seed.getZ() + 8;
        int minY = seed.getY() - 8;
        int maxY = seed.getY() + 8;
        while (!open.isEmpty() && found.size() < maxBlocks) {
            BlockPos pos = open.poll();
            if (!found.add(pos)) {
                continue;
            }
            for (BlockPos neighbour : BlockPos.iterate(pos.add(-1, -1, -1), pos.add(1, 1, 1))) {
                BlockPos next = neighbour.toImmutable();
                if (next.getX() < minX || next.getX() > maxX
                        || next.getZ() < minZ || next.getZ() > maxZ
                        || next.getY() < minY || next.getY() > maxY
                        || found.contains(next)) {
                    continue;
                }
                if (matches.test(world.getBlockState(next))) {
                    open.add(next.toImmutable());
                }
            }
        }
        return found;
    }
}
