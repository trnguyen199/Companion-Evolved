package com.example.companion.entity;

import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Goal-driven survival autonomy within a bounded 100-block home radius:
 * checks survival priorities first (night sleep/shelter, full inventory deposit,
 * food supply, wood bootstrapping, smelting ores), then chooses among genuinely
 * available productive jobs nearby before roaming.
 */
public final class CompanionAutonomy {
    public static final int RADIUS = 100;
    private final CompanionEntity companion;
    private BlockPos anchor;
    private CompanionMode work = CompanionMode.FOLLOW;
    private long nextDecision;
    private long lastProgress;
    private long progress;
    private Vec3d position = Vec3d.ZERO;

    public CompanionAutonomy(CompanionEntity companion) { this.companion = companion; }
    public CompanionMode workMode() { return work; }
    public BlockPos anchor() { return anchor == null ? companion.getBlockPos() : anchor; }
    public void enable() {
        anchor = companion.getBlockPos().toImmutable();
        work = CompanionMode.FOLLOW;
        nextDecision = 0;
        lastProgress = companion.getWorld().getTime();
        position = companion.getPos();
    }

    public boolean contains(BlockPos pos) {
        long dx = (long) pos.getX() - anchor().getX();
        long dz = (long) pos.getZ() - anchor().getZ();
        return dx * dx + dz * dz <= (long) RADIUS * RADIUS;
    }

    public void tick() {
        long now = companion.getWorld().getTime();
        if (companion.squaredDistanceTo(position) > 0.25 || progress != companion.getWorkProgressVersion()) {
            position = companion.getPos();
            progress = companion.getWorkProgressVersion();
            lastProgress = now;
        }
        double dx = companion.getX() - anchor().getX() - 0.5;
        double dz = companion.getZ() - anchor().getZ() - 0.5;
        if (dx * dx + dz * dz > 94.0 * 94.0) {
            if (work != CompanionMode.FOLLOW || companion.hasTask()) {
                companion.cancelWorkMotion();
                companion.storage().finishDeposit();
                companion.storage().finishNeed();
                companion.clearTask();
                work = CompanionMode.FOLLOW;
            }
            if (now % 10 == 0) {
                companion.getNavigation().startMovingTo(anchor().getX() + 0.5, anchor().getY(),
                        anchor().getZ() + 0.5, 1.15);
            }
            nextDecision = now + 120;
            return;
        }
        if (companion.equipment().active() || companion.getTarget() != null || companion.isFleeing() || companion.hasTask()
                || companion.hasPendingRequest() || companion.isPerformingPhysicalAction()) { return; }
        if (companion.storage().need() != null && companion.storage().findSupply(companion.storage().need()) != null) {
            return;
        }
        if ((work.isMining() && companion.isMiningVeinActive()
                || work == CompanionMode.WOODCUT && companion.isTreeWorkActive())
                && now - lastProgress < 100) { return; }
        if (work == CompanionMode.FISH && now < nextDecision) { return; }
        if (work == CompanionMode.FOLLOW && (!companion.isNavigating() || now >= nextDecision)) {
            choose(now);
        } else if (now >= nextDecision || now - lastProgress >= 100) {
            choose(now);
        }
    }

    private void choose(long now) {
        companion.cancelWorkMotion();
        companion.clearTask();

        // 1. Night safety: sleep in a nearby bed if available, or head home.
        if (companion.getWorld().isNight() && !companion.isSleeping()) {
            BlockPos bed = companion.findNearestBlock(16, 6, state -> state.isIn(BlockTags.BEDS));
            if (bed != null) {
                work = CompanionMode.FOLLOW;
                companion.setTask(CompanionTask.SLEEP);
                lastProgress = now;
                nextDecision = now + 240;
                return;
            }
            if (companion.getHomePos() != null && contains(companion.getHomePos())
                    && companion.squaredDistanceTo(Vec3d.ofCenter(companion.getHomePos())) > 36.0) {
                work = CompanionMode.FOLLOW;
                companion.setTask(CompanionTask.RETURN_HOME);
                lastProgress = now;
                nextDecision = now + 240;
                return;
            }
        }

        // 2. Inventory management: deposit surplus items when pack is nearly full and a chest is near.
        if (companion.usedSlots() >= CompanionEntity.INVENTORY_SIZE - 5
                && companion.getOwner() != null
                && companion.findNearestBlock(20, 6, CompanionStorage::isContainer) != null) {
            work = CompanionMode.FOLLOW;
            companion.setTask(CompanionTask.CHEST);
            lastProgress = now;
            nextDecision = now + 200;
            return;
        }

        // 3. Smelt carried raw ores when a furnace and fuel are available nearby.
        if (hasRawOre() && hasSmeltFuel()
                && companion.findNearestBlock(16, 6, state -> state.isOf(Blocks.FURNACE)) != null) {
            work = CompanionMode.FOLLOW;
            companion.setTask(CompanionTask.FURNACE);
            lastProgress = now;
            nextDecision = now + 240;
            return;
        }

        boolean canFarm = companion.hasAnySeed()
                || companion.findNearestBlock(20, 6, CompanionEntity::isMatureCrop) != null;
        int woodCount = companion.countMatching(stack -> stack.isIn(ItemTags.LOGS))
                + companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS)) / 4;
        boolean canChop = woodCount < 32
                && companion.findNearestBlock(20, 8, state -> state.isIn(BlockTags.LOGS)) != null;
        boolean canMineIron = visibleIronNearby();
        boolean canFish = (companion.hasFishingRodAnywhere() || companion.hasFishingMaterials())
                && companion.findNearestBlock(20, 5, state -> state.isOf(Blocks.WATER)) != null;

        // 4. Urgent survival needs: secure food first, then wood for tools/blocks.
        if (companion.countSafeFoodItems() < 4) {
            if (canFarm) {
                work = CompanionMode.FARM;
                scheduleNext(now);
                return;
            }
            if (canFish) {
                work = CompanionMode.FISH;
                scheduleNext(now);
                return;
            }
        }
        if (woodCount < 6 && canChop) {
            work = CompanionMode.WOODCUT;
            scheduleNext(now);
            return;
        }

        // 5. Pick among genuinely available productive jobs instead of rolling blindly.
        List<CompanionMode> candidates = new ArrayList<>();
        if (canFarm) { candidates.add(CompanionMode.FARM); }
        if (canChop) { candidates.add(CompanionMode.WOODCUT); }
        if (canMineIron) { candidates.add(CompanionMode.MINE_IRON); }
        if (canFish) { candidates.add(CompanionMode.FISH); }

        if (!candidates.isEmpty() && companion.getRandom().nextInt(5) != 0) {
            work = candidates.get(companion.getRandom().nextInt(candidates.size()));
        } else {
            work = CompanionMode.FOLLOW;
            roam();
        }
        scheduleNext(now);
    }

    private void scheduleNext(long now) {
        lastProgress = now;
        nextDecision = now + 300 + companion.getRandom().nextInt(401);
    }

    private boolean hasRawOre() {
        return companion.hasItem(Items.RAW_IRON) || companion.hasItem(Items.RAW_GOLD)
                || companion.hasItem(Items.RAW_COPPER);
    }

    private boolean hasSmeltFuel() {
        return companion.hasItem(Items.COAL) || companion.hasItem(Items.CHARCOAL)
                || companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS)) > 0;
    }

    private boolean visibleIronNearby() {
        BlockPos ore = companion.findNearestBlock(16, 8, CompanionMiningPlan::isIronOre);
        return ore != null && companion.canSeeWorkBlock(ore);
    }

    private void roam() {
        for (int attempt = 0; attempt < 20; attempt++) {
            double angle = companion.getRandom().nextDouble() * Math.PI * 2;
            int distance = 8 + companion.getRandom().nextInt(81);
            int x = anchor().getX() + (int) Math.round(Math.cos(angle) * distance);
            int z = anchor().getZ() + (int) Math.round(Math.sin(angle) * distance);
            BlockPos column = new BlockPos(x, anchor().getY(), z);
            if (!companion.getWorld().isChunkLoaded(column)) { continue; }
            BlockPos pos = companion.getWorld().getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, column);
            if (!contains(pos) || !companion.getWorld().getBlockState(pos).isAir()
                    || !companion.getWorld().getBlockState(pos.up()).isAir()
                    || !companion.getWorld().getBlockState(pos.down()).isSolidBlock(companion.getWorld(), pos.down())
                    || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            var path = companion.getNavigation().findPathTo(pos, 0);
            if (path != null && path.reachesTarget()) {
                companion.getNavigation().startMovingAlong(path, 1.0);
                return;
            }
        }
    }

    public void write(NbtCompound nbt) {
        if (anchor != null) { nbt.putLong("AutoAnchor", anchor.asLong()); }
        nbt.putString("AutoWork", work.id());
    }
    public void read(NbtCompound nbt) {
        if (nbt.contains("AutoAnchor")) { anchor = BlockPos.fromLong(nbt.getLong("AutoAnchor")); }
        work = CompanionMode.byId(nbt.getString("AutoWork"));
        if (work == CompanionMode.AUTO) { work = CompanionMode.FOLLOW; }
        nextDecision = 0;
    }
}
