package com.example.companion.entity;

import com.example.companion.entity.goal.CompanionAggressiveTargetGoal;
import com.example.companion.entity.goal.CompanionAutoDefenseGoal;
import com.example.companion.entity.goal.CompanionBreakThroughGoal;
import com.example.companion.entity.goal.CompanionCombatGoal;
import com.example.companion.entity.goal.CompanionDescendGoal;
import com.example.companion.entity.goal.CompanionEatGoal;
import com.example.companion.entity.goal.CompanionFishGoal;
import com.example.companion.entity.goal.CompanionFleeGoal;
import com.example.companion.entity.goal.CompanionFollowGoal;
import com.example.companion.entity.goal.CompanionForageGoal;
import com.example.companion.entity.goal.CompanionMiningGoal;
import com.example.companion.entity.goal.CompanionOwnerDefendGoal;
import com.example.companion.entity.goal.CompanionPickupGoal;
import com.example.companion.entity.goal.CompanionRevengeGoal;
import com.example.companion.entity.goal.CompanionSelfEscapeGoal;
import com.example.companion.entity.goal.CompanionShelterGoal;
import com.example.companion.entity.goal.CompanionSleepGoal;
import com.example.companion.entity.goal.CompanionSwimGoal;
import com.example.companion.entity.goal.CompanionTaskGoal;
import com.example.companion.entity.goal.CompanionTaskTargetGoal;
import com.example.companion.entity.goal.CompanionTraverseGoal;
import com.example.companion.entity.goal.CompanionTreeChopGoal;
import com.example.companion.entity.goal.CompanionWanderGoal;
import com.example.companion.net.OpenCompanionScreenPayload;
import com.example.companion.platform.Services;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A player-shaped survival companion. It owns an inventory, gets hungry, eats,
 * fights for its owner, avoids lava and cliffs, and can be ordered to work.
 */
public final class CompanionEntity extends PathAwareEntity {
    public static final int INVENTORY_SIZE = 27;
    public static final int MAX_HUNGER = 20;
    public static final Direction[] HORIZONTAL_DIRECTIONS = {
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };
    /** Sentinel for "no rim found"; world Y may be negative, so -1 is unsafe. */
    private static final int NO_RIM = Integer.MIN_VALUE;

    private static final TrackedData<Integer> MODE = DataTracker.registerData(
            CompanionEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> HUNGER = DataTracker.registerData(
            CompanionEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> LANGUAGE = DataTracker.registerData(
            CompanionEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> STATE = DataTracker.registerData(
            CompanionEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private final SimpleInventory inventory = new SimpleInventory(INVENTORY_SIZE);

    @Nullable
    private UUID ownerUuid;
    @Nullable
    private PlayerEntity cachedOwner;

    private int hungerTimer = 400;
    private int starvationTimer;
    private int regenerationTimer;
    private int teleportCooldown;
    private int stuckTimer;
    private int stuckCheckTimer = 40;
    private Vec3d lastStuckCheck = Vec3d.ZERO;
    /** Watchdog for work modes: repath, step or break free instead of idling. */
    private int workStuckTimer = 60;
    private int workStuck;
    private Vec3d lastWorkCheck = Vec3d.ZERO;

    private boolean isBlockAhead(Direction facing) {
        BlockPos pos = getBlockPos().offset(facing);
        BlockState state = getWorld().getBlockState(pos);
        return !state.isAir() && state.getFluidState().isEmpty() && !state.isOf(Blocks.BEDROCK);
    }

    // Multi-tick physical movements. A jump, a pillar or a bridge is performed
    // by moving the entity with real velocity and placing a real block, never
    // by snapping its coordinates.
    private PhysicalAction physicalAction = PhysicalAction.NONE;
    private int physicalActionTicks;
    private int physicalActionCooldown;
    private double physicalActionStartY;
    @Nullable
    private BlockPos physicalActionAnchor;
    @Nullable
    private BlockState physicalActionBlock;
    /**
     * Centre of the block the current step wants to end on. The step steers
     * toward it every tick instead of applying one impulse that is lost against
     * a ledge face, and it stops steering once it is above the target so it
     * never overshoots onto the next block.
     */
    @Nullable
    private Vec3d physicalActionTarget;
    private boolean physicalActionPlaced;
    /** Blocks the companion towered on; they are removed after the job is done. */
    private final Set<BlockPos> scaffoldBlocks = new LinkedHashSet<>();

    @Nullable
    private BlockPos miningTarget;
    @Nullable
    private Block miningTargetBlock;
    private float miningProgress;
    private int miningEffectCooldown;

    private final Set<Item> gatheredItems = new HashSet<>();
    @Nullable
    private BlockPos homePos;
    @Nullable
    private BlockPos craftingTablePos;

    @Nullable
    private CompanionRequest pendingRequest;
    private int nextRequestId = 1;
    private ShelterSupply shelterSupply = ShelterSupply.NONE;
    private long shelterSupplyAt;
    @Nullable
    private BlockPos approvedChest;
    private Item approvedChestItem;
    private int approvedChestAmount;
    private long approvedChestUntil;
    private final Map<BlockPos, Long> deniedChests = new HashMap<>();
    private final CompanionStorage storage = new CompanionStorage(this);
    private final CompanionEquipment equipment = new CompanionEquipment(this);
    private final CompanionAutonomy autonomy = new CompanionAutonomy(this);
    private final CompanionCrafting crafting = new CompanionCrafting(this);
    private BlockPos farmCenter;
    private BlockPos farmFurnace;
    @Nullable
    private BlockPos ranchPenPos;
    @Nullable
    private BlockPos shelterBuildOrigin;
    @Nullable
    private Direction shelterDoorSide;
    private final List<BlockPos> villageHouses = new ArrayList<>();
    private int farmSmeltCredit;
    private long workProgressVersion;
    private boolean miningVeinActive;
    private boolean treeWorkActive;
    public boolean isMiningVeinActive() { return miningVeinActive; }
    public void setMiningVeinActive(boolean active) { miningVeinActive = active; }
    public boolean isTreeWorkActive() { return treeWorkActive; }
    public void setTreeWorkActive(boolean active) { treeWorkActive = active; }

    public CompanionStorage storage() { return storage; }
    public CompanionEquipment equipment() { return equipment; }
    public CompanionAutonomy autonomy() { return autonomy; }
    /** Craft knowledge: recipes for armor and utility items the NPC can make itself. */
    public CompanionCrafting crafting() { return crafting; }
    public CompanionMode getWorkMode() { return getMode() == CompanionMode.AUTO ? autonomy.workMode() : getMode(); }
    /** True unless autonomous mode restricts the companion to its 100-block anchor radius. */
    public boolean withinWorkArea(BlockPos pos) { return getMode() != CompanionMode.AUTO || autonomy.contains(pos); }
    public BlockPos getFarmCenter() { return farmCenter; }
    public void setFarmCenter(BlockPos pos) { farmCenter = pos == null ? null : pos.toImmutable(); }
    public BlockPos getFarmFurnace() { return farmFurnace; }
    public void setFarmFurnace(BlockPos pos) { farmFurnace = pos == null ? null : pos.toImmutable(); }
    @Nullable
    public BlockPos getRanchPenPos() { return ranchPenPos; }
    public void setRanchPenPos(@Nullable BlockPos pos) {
        ranchPenPos = pos == null ? null : pos.toImmutable();
    }
    @Nullable
    public BlockPos getShelterBuildOrigin() { return shelterBuildOrigin; }
    public void setShelterBuildOrigin(@Nullable BlockPos pos) {
        shelterBuildOrigin = pos == null ? null : pos.toImmutable();
    }
    @Nullable
    public Direction getShelterDoorSide() { return shelterDoorSide; }
    public void setShelterDoorSide(@Nullable Direction side) {
        shelterDoorSide = side;
    }
    public List<BlockPos> getVillageHouses() { return villageHouses; }
    public void addVillageHouse(BlockPos origin) {
        BlockPos immutable = origin.toImmutable();
        if (!villageHouses.contains(immutable)) {
            villageHouses.add(immutable);
        }
    }
    public int getFarmSmeltCredit() { return farmSmeltCredit; }
    public void setFarmSmeltCredit(int count) { farmSmeltCredit = Math.max(0, count); }
    public long getWorkProgressVersion() { return workProgressVersion; }
    public void noteWorkProgress() { workProgressVersion++; }

    // ------------------------------------------------------------------
    // Unbreakable block memory: keeps work goals from endlessly re-picking
    // a block that can never be harvested (chests, out-of-area, wrong tool)
    // which made the NPC freeze in place while its arm kept swinging.
    // ------------------------------------------------------------------

    private static final int UNBREAKABLE_CAPACITY = 128;
    private static final long UNBREAKABLE_TTL = 1200;
    private final java.util.Map<BlockPos, Long> unbreakableBlocks = new java.util.HashMap<>();

    /** Marks a block as unharvestable for a while; nearest goals skip it. */
    public void markUnbreakable(BlockPos pos) {
        markUnbreakable(pos, UNBREAKABLE_TTL);
    }

    /** Marks a block with a custom expiry (short when only the tool was missing). */
    public void markUnbreakable(BlockPos pos, long ttl) {
        if (unbreakableBlocks.size() >= UNBREAKABLE_CAPACITY) {
            unbreakableBlocks.values().removeIf(expiry -> expiry < getWorld().getTime());
            if (unbreakableBlocks.size() >= UNBREAKABLE_CAPACITY) {
                unbreakableBlocks.clear();
            }
        }
        unbreakableBlocks.put(pos.toImmutable(), getWorld().getTime() + ttl);
    }

    /** True when the block recently refused to be harvested. */
    public boolean isUnbreakable(BlockPos pos) {
        Long expiry = unbreakableBlocks.get(pos);
        if (expiry == null) { return false; }
        if (expiry < getWorld().getTime()) {
            unbreakableBlocks.remove(pos);
            return false;
        }
        return true;
    }

    /** Filters out recently failed blocks from a position list. */
    public java.util.List<BlockPos> filterUnbreakable(java.util.List<BlockPos> positions) {
        if (unbreakableBlocks.isEmpty()) { return positions; }
        positions.removeIf(this::isUnbreakable);
        return positions;
    }

    public void cancelWorkMotion() {
        getNavigation().stop();
        finishPhysicalAction(false);
        resetMiningProgress();
        setVelocity(0.0, getVelocity().y, 0.0);
    }

    private int gearCheckTimer = 40;
    private int gearChatCooldown;
    private int shieldBlockCooldown;
    @Nullable
    private net.minecraft.entity.ItemEntity activeBobber;

    public void setActiveBobber(@Nullable net.minecraft.entity.ItemEntity bobber) {
        this.activeBobber = bobber;
    }

    public void clearActiveBobber() {
        if (activeBobber != null && !activeBobber.isRemoved()) {
            activeBobber.discard();
        }
        activeBobber = null;
    }

    private CompanionTask task = CompanionTask.NONE;
    @Nullable
    private BlockPos taskAnchor;
    @Nullable
    private Block seekBlock;
    private boolean seekFlowers;
    private boolean seekLogs;
    @Nullable
    private Block lastSeekBlock;
    private boolean lastSeekFlowers;
    private boolean lastSeekLogs;

    private boolean pvpEnabled;
    private int pvpCooldown;
    private int pvpRepath;
    private boolean sitting;
    private boolean fleeing;
    private boolean eating;
    private boolean exploringForWork;
    private int fleeChatCooldown;
    private long foodAskedAt = -1L;
    private boolean foodSelfForageApproved;

    private CompanionPersonality personality = CompanionPersonality.CHEERFUL;
    private final List<CompanionMemory> memory = new ArrayList<>();
    private long lastChatTick;
    private int proactiveCooldown = 600;
    private int proactiveCheck = 100;

    /** One remembered exchange, used for light conversational context. */
    public record CompanionMemory(long time, String player, String reply, String topic) {
    }

    /** How the owner asked the companion to obtain shelter materials. */
    public enum ShelterSupply {
        NONE,
        GATHER,
        CHEST,
        WAIT
    }

    /** Outcome of one tick of mining a block that blocks the walking path. */
    public enum PathMineResult {
        /** The way forward is open (block removed or nothing there). */
        CLEARED,
        /** The block is being mined; call again next tick. */
        MINING,
        /** The block cannot be removed with what the companion has. */
        BLOCKED
    }

    /** A scripted but fully physical movement, ticked by the server. */
    public enum PhysicalAction {
        NONE,
        /** Jump and place the block under the original feet position. */
        PILLAR,
        /** The same, but starting while swimming in water. */
        PILLAR_WATER,
        /** Jump forward onto a one-block ledge. */
        STEP_UP,
        /** Place a support block across a gap and walk onto it. */
        BRIDGE,
        /** Place a support below a drop and step down onto it. */
        DESCEND,
        /** Jump onto a bank or another higher standing spot. */
        HOP
    }

    public CompanionEntity(EntityType<? extends CompanionEntity> type, World world) {
        super(type, world);
        setCanPickUpLoot(false);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return PathAwareEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 4.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new CompanionSelfEscapeGoal(this));
        goalSelector.add(1, new CompanionSwimGoal(this));
        goalSelector.add(2, new CompanionFleeGoal(this));
        goalSelector.add(3, new CompanionEatGoal(this));
        goalSelector.add(4, new com.example.companion.entity.goal.CompanionEquipmentGoal(this));
        goalSelector.add(4, new CompanionSleepGoal(this));
        goalSelector.add(5, new com.example.companion.entity.goal.CompanionStorageGoal(this));
        goalSelector.add(5, new CompanionTaskGoal(this));
        goalSelector.add(5, new com.example.companion.entity.goal.CompanionRanchGoal(this));
        goalSelector.add(6, new CompanionCombatGoal(this));
        goalSelector.add(7, new CompanionForageGoal(this));
        goalSelector.add(8, new CompanionShelterGoal(this));
        goalSelector.add(9, new CompanionTreeChopGoal(this));
        goalSelector.add(10, new CompanionMiningGoal(this));
        goalSelector.add(11, new com.example.companion.entity.goal.CompanionFarmGoal(this));
        goalSelector.add(12, new CompanionFishGoal(this));
        goalSelector.add(14, new CompanionPickupGoal(this));
        goalSelector.add(15, new CompanionDescendGoal(this));
        goalSelector.add(16, new CompanionBreakThroughGoal(this));
        goalSelector.add(17, new CompanionTraverseGoal(this));
        goalSelector.add(18, new CompanionFollowGoal(this));
        goalSelector.add(19, new com.example.companion.entity.goal.CompanionArmorGoal(this));
        goalSelector.add(19, new LookAtEntityGoal(this, PlayerEntity.class, 8.0F));
        goalSelector.add(20, new CompanionWanderGoal(this, 0.8));
        goalSelector.add(21, new LookAroundGoal(this));

        targetSelector.add(0, new CompanionRevengeGoal(this));
        targetSelector.add(1, new CompanionOwnerDefendGoal(this));
        targetSelector.add(2, new CompanionAggressiveTargetGoal(this));
        targetSelector.add(3, new CompanionAutoDefenseGoal(this));
        targetSelector.add(4, new CompanionTaskTargetGoal(this));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(MODE, CompanionMode.FOLLOW.ordinal());
        builder.add(HUNGER, MAX_HUNGER);
        builder.add(LANGUAGE, CompanionLanguage.EN.ordinal());
        builder.add(STATE, CompanionState.IDLE.ordinal());
    }

    // ------------------------------------------------------------------
    // Orders and survival state
    // ------------------------------------------------------------------

    public CompanionMode getMode() {
        return CompanionMode.byIndex(dataTracker.get(MODE));
    }

    public void setMode(CompanionMode mode) {
        dataTracker.set(MODE, mode.ordinal());
        if (!getWorld().isClient) {
            getNavigation().stop();
            storage.cancelNeed();
            equipment.cancel();
            clearEquipmentQuestion();
            if (mode == CompanionMode.AUTO) { autonomy.enable(); }
            finishPhysicalAction(false);
            resetMiningProgress();
            setVelocity(0.0, getVelocity().y, 0.0);
            if (task != CompanionTask.NONE) {
                clearTask();
            }
            pvpEnabled = false;
            setSitting(false);
            if (!mode.fights()) {
                setTarget(null);
            }
            if (mode == CompanionMode.FIGHT || mode == CompanionMode.WOODCUT
                    || mode == CompanionMode.MINE_STONE
                    || mode == CompanionMode.MINE_IRON
                    || mode == CompanionMode.MINE_DIAMOND) {
                gearCheckTimer = 0;
            }
            // Equip the matching tool right away so the order is visible in the hand.
            prepareModeTool(getWorkMode());
        }
    }

    private void prepareModeTool(CompanionMode mode) {
        switch (mode) {
            case WOODCUT -> ensureTool(ToolKind.AXE, 0);
            case MINE_STONE -> ensureTool(ToolKind.PICKAXE, 0);
            case MINE_IRON -> ensureTool(ToolKind.PICKAXE, 1);
            case MINE_DIAMOND -> {
                if (!ensureTool(ToolKind.PICKAXE, 2)) {
                    ensureTool(ToolKind.PICKAXE, 1);
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------
    // AI state, extra tasks and social behaviour
    // ------------------------------------------------------------------

    public CompanionState getState() {
        return CompanionState.byIndex(dataTracker.get(STATE));
    }

    private void setState(CompanionState state) {
        dataTracker.set(STATE, state.ordinal());
    }

    /** Recomputes the visible AI state from orders, tasks and immediate dangers. */
    public void refreshState() {
        if (getWorld().isClient) {
            return;
        }
        CompanionState next;
        if (isSleeping()) {
            next = CompanionState.SLEEPING;
        } else if (pvpEnabled) {
            next = CompanionState.COMBAT;
        } else if (eating && fleeing) {
            // Stopped at a safe distance and chewing: show the recovery phase.
            next = CompanionState.EATING;
        } else if (fleeing || (getHealth() <= 6.0F
                && (getTarget() != null || nearestHostile(8.0) != null))) {
            next = CompanionState.FLEEING;
        } else if (eating) {
            next = CompanionState.EATING;
        } else if (getTarget() != null) {
            next = CompanionState.COMBAT;
        } else if (task == CompanionTask.SEEK) {
            next = isMiningSeek() ? CompanionState.MINING : CompanionState.GATHERING;
        } else if (task == CompanionTask.PATROL) {
            next = CompanionState.PATROL;
        } else if (task == CompanionTask.GUARD) {
            next = CompanionState.GUARD;
        } else if (task == CompanionTask.EXPLORE) {
            next = CompanionState.EXPLORING;
        } else if (task == CompanionTask.RETURN_HOME) {
            next = CompanionState.RETURNING_HOME;
        } else if (task == CompanionTask.CHEST || task == CompanionTask.FURNACE
                || task == CompanionTask.STORE_RESOURCES) {
            next = CompanionState.GATHERING;
        } else if (task == CompanionTask.RANCH) {
            next = CompanionState.RANCHING;
        } else {
            switch (getWorkMode()) {
                case FARM -> next = CompanionState.FARMING;
                case WOODCUT -> next = exploringForWork ? CompanionState.EXPLORING : CompanionState.CHOPPING;
                case FISH -> next = CompanionState.GATHERING;
                case MINE_STONE, MINE_IRON, MINE_DIAMOND -> next = CompanionState.MINING;
                case SHELTER -> next = CompanionState.BUILDING;
                default -> next = getMode() == CompanionMode.AUTO && isNavigating() ? CompanionState.EXPLORING
                        : isNavigating() && canFollowOwner()
                        ? CompanionState.FOLLOW : CompanionState.IDLE;
            }
        }
        setState(next);
    }

    /**
     * Called when this companion enters combat: every other companion within ten
     * blocks that is allowed to fight joins in on the same threat. Allies are only
     * pointed at the enemy; they keep their own orders and goals otherwise.
     */
    public void alertAllies(@Nullable LivingEntity threat) {
        if (threat == null || threat == this || getWorld().isClient) {
            return;
        }
        if (threat instanceof CompanionEntity ally
                && (ally.isPvpEnabled() || java.util.Objects.equals(ally.getOwnerUuid(), this.ownerUuid))) {
            return;
        }
        for (CompanionEntity ally : getWorld().getEntitiesByClass(CompanionEntity.class,
                getBoundingBox().expand(10.0), other -> other != this && other != threat
                        && other.isAlive() && !other.isRemoved()
                        && squaredDistanceTo(other) <= 10.0 * 10.0
                        && other.getOwner() != threat && other.getWorkMode().fights()
                        && !other.isSleeping() && !other.isFleeing())) {
            LivingEntity current = ally.getTarget();
            if (current == null || !current.isAlive()) {
                ally.setTarget(threat);
            }
        }
    }

    private boolean isMiningSeek() {
        return seekBlock != null && (seekBlock.getDefaultState().isIn(BlockTags.PICKAXE_MINEABLE)
                || seekBlock == Blocks.STONE || seekBlock == Blocks.DEEPSLATE
                || seekBlock == Blocks.OBSIDIAN || seekBlock == Blocks.DIAMOND_ORE
                || seekBlock == Blocks.DEEPSLATE_DIAMOND_ORE
                || seekBlock == Blocks.IRON_ORE || seekBlock == Blocks.DEEPSLATE_IRON_ORE
                || seekBlock == Blocks.COAL_ORE || seekBlock == Blocks.DEEPSLATE_COAL_ORE
                || seekBlock == Blocks.GOLD_ORE || seekBlock == Blocks.DEEPSLATE_GOLD_ORE);
    }

    public CompanionTask getTask() {
        return task;
    }

    public boolean hasTask() {
        return task != CompanionTask.NONE;
    }

    public void setTask(CompanionTask newTask) {
        if (getWorld().isClient) {
            return;
        }
        if (isSleeping()) {
            wakeUp();
        }
        pvpEnabled = false;
        equipment.cancel();
        clearEquipmentQuestion();
        if (newTask != CompanionTask.STORE_RESOURCES) {
            storage.finishNeed();
        }
        if (newTask == CompanionTask.NONE) {
            clearTask();
            return;
        }
        task = newTask;
        taskAnchor = homePos != null ? homePos : getBlockPos();
        seekBlock = null;
        seekFlowers = false;
        seekLogs = false;
        setSitting(false);
        getNavigation().stop();
        refreshState();
    }

    public void clearTask() {
        task = CompanionTask.NONE;
        taskAnchor = null;
        seekBlock = null;
        seekFlowers = false;
        seekLogs = false;
        if (!getWorld().isClient) {
            getNavigation().stop();
        }
    }

    @Nullable
    public BlockPos getTaskAnchor() {
        return taskAnchor;
    }

    public void setTaskAnchor(@Nullable BlockPos pos) {
        taskAnchor = pos == null ? null : pos.toImmutable();
    }

    public void setSeek(@Nullable Block block, boolean flowers, boolean logs) {
        if (getWorld().isClient) {
            return;
        }
        setTask(CompanionTask.SEEK);
        seekBlock = block;
        seekFlowers = flowers;
        seekLogs = logs;
        lastSeekBlock = block;
        lastSeekFlowers = flowers;
        lastSeekLogs = logs;
        taskAnchor = getBlockPos();
        if (block != null) {
            prepareToolFor(block.getDefaultState());
        } else if (logs) {
            prepareToolFor(Blocks.OAK_LOG.getDefaultState());
        } else if (flowers) {
            prepareToolFor(Blocks.POPPY.getDefaultState());
        }
        refreshState();
    }

    @Nullable
    public Block getSeekBlock() {
        return seekBlock;
    }

    public boolean isSeekFlowers() {
        return seekFlowers;
    }

    public boolean isSeekLogs() {
        return seekLogs;
    }

    public boolean hasLastSeek() {
        return lastSeekBlock != null || lastSeekFlowers || lastSeekLogs;
    }

    @Nullable
    public Block getLastSeekBlock() {
        return lastSeekBlock;
    }

    public boolean isLastSeekFlowers() {
        return lastSeekFlowers;
    }

    public boolean isLastSeekLogs() {
        return lastSeekLogs;
    }

    public boolean isPvpEnabled() {
        return pvpEnabled;
    }

    public void setPvpEnabled(boolean enabled) {
        pvpEnabled = enabled;
        pvpCooldown = 20;
        pvpRepath = 0;
        if (enabled) {
            if (isSleeping()) {
                wakeUp();
            }
            setSitting(false);
            getNavigation().stop();
        }
        refreshState();
    }

    public boolean isSitting() {
        return sitting;
    }

    public void setSitting(boolean value) {
        if (sitting == value) {
            return;
        }
        sitting = value;
        if (getWorld().isClient) {
            return;
        }
        if (value) {
            getNavigation().stop();
            setPose(EntityPose.SITTING);
            setState(CompanionState.IDLE);
        } else if (getPose() == EntityPose.SITTING) {
            setPose(EntityPose.STANDING);
        }
    }

    public boolean isEating() {
        return eating;
    }

    public void setEating(boolean value) {
        eating = value;
    }

    public boolean isExploringForWork() {
        return exploringForWork;
    }

    public void setExploringForWork(boolean value) {
        exploringForWork = value;
    }

    public void setFleeing(boolean value) {
        fleeing = value;
    }

    public boolean isFleeing() {
        return fleeing;
    }

    public void announceFleeing() {
        if (fleeChatCooldown > 0) {
            return;
        }
        fleeChatCooldown = 1200;
        CompanionDialogue.say(this, "I am too hurt, falling back!");
    }

    public CompanionPersonality getPersonality() {
        return personality;
    }

    public void setPersonality(CompanionPersonality personality) {
        this.personality = personality == null ? CompanionPersonality.CHEERFUL : personality;
    }

    public void remember(String playerMessage, String reply, String topic) {
        memory.add(new CompanionMemory(getWorld().getTime(), playerMessage, reply,
                topic == null ? "" : topic));
        while (memory.size() > CompanionConversation.MAX_MEMORY) {
            memory.remove(0);
        }
    }

    public List<CompanionMemory> getMemory() {
        return memory;
    }

    @Nullable
    public String lastTopic() {
        return memory.isEmpty() ? null : memory.get(memory.size() - 1).topic();
    }

    public long getLastChatTick() {
        return lastChatTick;
    }

    public void markChat() {
        lastChatTick = getWorld().getTime();
    }

    public int getProactiveCooldown() {
        return proactiveCooldown;
    }

    public void setProactiveCooldown(int ticks) {
        proactiveCooldown = Math.max(0, ticks);
    }

    @Nullable
    public HostileEntity nearestHostile(double radius) {
        return getWorld().getEntitiesByClass(HostileEntity.class,
                        getBoundingBox().expand(radius),
                        mob -> mob.isAlive())
                .stream().min(java.util.Comparator.comparingDouble(this::squaredDistanceTo))
                .orElse(null);
    }

    // ------------------------------------------------------------------
    // Name, chat language and asking the owner questions
    // ------------------------------------------------------------------

    /** Player-facing name: the assigned name, or "Companion" before the first tick. */
    public String getCompanionName() {
        Text custom = getCustomName();
        return custom != null && !custom.getString().isBlank()
                ? custom.getString() : "Companion";
    }

    /** Sets a safe, short custom name; a blank value rolls a fresh random one. */
    public void setCompanionName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            setCustomName(null);
            if (!getWorld().isClient) {
                assignRandomName();
            }
            return;
        }
        String clean = raw.strip().replace("§", "")
                .replaceAll("[\\p{Cntrl}]", "");
        if (clean.length() > 24) {
            clean = clean.substring(0, 24);
        }
        if (clean.isBlank()) {
            setCustomName(null);
            if (!getWorld().isClient) {
                assignRandomName();
            }
            return;
        }
        setCustomName(Text.literal(clean));
        setCustomNameVisible(true);
    }

    /**
     * Names an unnamed companion and makes the nameplate visible. Called on the
     * first server tick and whenever the spawn egg or command adopts a companion.
     */
    public void ensureVisibleName() {
        if (getWorld().isClient) {
            return;
        }
        Text custom = getCustomName();
        if (custom == null || custom.getString().isBlank() || CompanionNames.isLegacyName(custom.getString())) {
            assignRandomName();
        } else if (!isCustomNameVisible()) {
            setCustomNameVisible(true);
        }
    }

    private void assignRandomName() {
        Set<String> taken = new HashSet<>();
        for (CompanionEntity other : getWorld().getEntitiesByClass(CompanionEntity.class,
                getBoundingBox().expand(256.0), other -> other != this)) {
            Text custom = other.getCustomName();
            if (custom != null && !custom.getString().isBlank()) {
                taken.add(custom.getString());
            }
        }
        setCompanionName(CompanionNames.pick(random, taken));
    }

    public CompanionLanguage getLanguage() {
        return CompanionLanguage.byIndex(dataTracker.get(LANGUAGE));
    }

    public void setLanguage(CompanionLanguage language) {
        dataTracker.set(LANGUAGE, CompanionLanguage.EN.ordinal());
    }

    @Nullable
    public CompanionRequest getPendingRequest() {
        if (pendingRequest != null && pendingRequest.isExpired(getWorld().getTime())) {
            pendingRequest = null;
        }
        return pendingRequest;
    }

    public boolean hasPendingRequest() {
        return getPendingRequest() != null;
    }

    /** Opens a chat question about shelter blocks; -1 when one is already waiting. */
    public int openShelterRequest(int missing) {
        if (hasPendingRequest()) {
            return -1;
        }
        pendingRequest = new CompanionRequest(nextRequestId++, CompanionRequest.Kind.SHELTER_MATERIALS,
                getWorld().getTime(), missing, null, null);
        return pendingRequest.id();
    }

    /** Opens a chat question about borrowing from a chest. */
    public int openChestRequest(BlockPos chest, Item item, int count) {
        if (hasPendingRequest()) {
            return -1;
        }
        pendingRequest = new CompanionRequest(nextRequestId++, CompanionRequest.Kind.CHEST_BORROW,
                getWorld().getTime(), count, item, chest.toImmutable());
        return pendingRequest.id();
    }

    public int openEquipmentRequest() {
        if (hasPendingRequest() || !equipment.active()) { return -1; }
        pendingRequest = new CompanionRequest(nextRequestId++, CompanionRequest.Kind.EQUIPMENT_MATERIALS,
                getWorld().getTime(), equipment.wantsRod() ? 2 : 3, equipment.requiredItem(), null);
        return pendingRequest.id();
    }

    public void clearEquipmentQuestion() {
        if (pendingRequest != null && pendingRequest.kind() == CompanionRequest.Kind.EQUIPMENT_MATERIALS) {
            pendingRequest = null;
        }
    }

    public int openFoodRequest() {
        if (hasPendingRequest()) {
            return -1;
        }
        long now = getWorld().getTime();
        foodAskedAt = now;
        foodSelfForageApproved = false;
        pendingRequest = new CompanionRequest(nextRequestId++, CompanionRequest.Kind.FOOD_SUPPLY,
                now, 1, null, null);
        return pendingRequest.id();
    }

    public long getFoodAskedAt() {
        return foodAskedAt;
    }

    public boolean isFoodForageReady() {
        if (foodSelfForageApproved || getOwner() == null) {
            return true;
        }
        if (foodAskedAt < 0) {
            return false;
        }
        return getWorld().getTime() - foodAskedAt >= 200L;
    }

    public boolean takeFoodFromOwner(PlayerEntity owner) {
        if (owner == null) {
            return false;
        }
        for (int i = 0; i < owner.getInventory().size(); i++) {
            ItemStack stack = owner.getInventory().getStack(i);
            if (!stack.isEmpty() && stack.get(net.minecraft.component.DataComponentTypes.FOOD) != null) {
                int take = Math.min(4, stack.getCount());
                ItemStack food = stack.split(take);
                addOrDrop(food);
                owner.getInventory().markDirty();
                CompanionDialogue.say(this, "Thank you for the food!");
                return true;
            }
        }
        return false;
    }

    /** Applies a clickable chat answer. Returns false for stale or unknown ids. */
    public boolean answerRequest(int id, int option) {
        CompanionRequest request = getPendingRequest();
        if (request == null || request.id() != id) {
            return false;
        }
        long now = getWorld().getTime();
        switch (request.kind()) {
            case EQUIPMENT_MATERIALS -> {
                if (!equipment.choose(option)) { return false; }
            }
            case FOOD_SUPPLY -> {
                switch (option) {
                    case 0 -> {
                        if (!takeFoodFromOwner(getOwner())) {
                            CompanionDialogue.say(this, "I will wait a moment for you to hand me food, or go hunt soon.");
                        }
                    }
                    case 1 -> {
                        foodSelfForageApproved = true;
                        CompanionDialogue.say(this, "On it! I will go hunt or gather food myself.");
                    }
                    default -> {
                        return false;
                    }
                }
            }
            case SHELTER_MATERIALS -> {
                switch (option) {
                    case 0 -> setShelterSupply(ShelterSupply.GATHER);
                    case 1 -> setShelterSupply(ShelterSupply.CHEST);
                    case 2 -> setShelterSupply(ShelterSupply.WAIT);
                    default -> {
                        return false;
                    }
                }
            }
            case CHEST_BORROW -> {
                switch (option) {
                    case 0 -> {
                        if (request.chest() != null) {
                            approvedChest = request.chest();
                            approvedChestItem = request.item();
                            approvedChestAmount = request.amount();
                            approvedChestUntil = now + 600;
                        }
                    }
                    case 1 -> {
                        if (request.chest() != null) {
                            deniedChests.put(request.chest(), now + 2400);
                        }
                    }
                    default -> {
                        return false;
                    }
                }
            }
        }
        pendingRequest = null;
        return true;
    }

    public ShelterSupply getShelterSupply() {
        return shelterSupply;
    }

    public void setShelterSupply(ShelterSupply supply) {
        shelterSupply = supply;
        shelterSupplyAt = getWorld().getTime();
    }

    public long getShelterSupplyAt() {
        return shelterSupplyAt;
    }

    public boolean isChestApproved(BlockPos pos) {
        return approvedChest != null && approvedChest.equals(pos)
                && getWorld().getTime() <= approvedChestUntil;
    }

    public boolean isChestDenied(BlockPos pos) {
        Long until = deniedChests.get(pos);
        return until != null && until > getWorld().getTime();
    }

    public void clearChestPermission() {
        approvedChest = null;
        approvedChestItem = null;
        approvedChestAmount = 0;
    }

    public int chestAllowance(BlockPos pos, Item item) {
        return isChestApproved(pos) && approvedChestItem == item ? approvedChestAmount : 0;
    }

    public void consumeChestAllowance(int amount) {
        approvedChestAmount = Math.max(0, approvedChestAmount - amount);
        if (approvedChestAmount == 0) { clearChestPermission(); }
    }

    /** Remembers that the companion obtained this material by itself. */
    public void recordGathered(ItemStack stack) {
        if (!stack.isEmpty()) {
            gatheredItems.add(stack.getItem());
        }
    }

    public boolean isSelfGathered(ItemStack stack) {
        return !stack.isEmpty() && gatheredItems.contains(stack.getItem());
    }

    public Set<Item> getGatheredItems() {
        return gatheredItems;
    }

    @Nullable
    public BlockPos getHomePos() {
        return homePos;
    }

    public void setHomePos(@Nullable BlockPos pos) {
        homePos = pos == null ? null : pos.toImmutable();
    }

    @Nullable
    public BlockPos getCraftingTablePos() {
        return craftingTablePos;
    }

    public int getHunger() {
        return dataTracker.get(HUNGER);
    }

    public void setHunger(int hunger) {
        dataTracker.set(HUNGER, MathHelper.clamp(hunger, 0, MAX_HUNGER));
    }

    public SimpleInventory getCompanionInventory() {
        return inventory;
    }

    public void setOwner(@Nullable PlayerEntity player) {
        ownerUuid = player == null ? null : player.getUuid();
        cachedOwner = player;
        ensureVisibleName();
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    @Nullable
    public PlayerEntity getOwner() {
        if (ownerUuid == null) {
            return null;
        }
        if (cachedOwner != null && cachedOwner.getUuid().equals(ownerUuid)
                && cachedOwner.isAlive() && !cachedOwner.isRemoved()) {
            return cachedOwner;
        }
        cachedOwner = null;
        if (getWorld() instanceof ServerWorld serverWorld) {
            cachedOwner = serverWorld.getServer().getPlayerManager().getPlayer(ownerUuid);
        }
        return cachedOwner;
    }

    public boolean isOwner(PlayerEntity player) {
        return ownerUuid != null && ownerUuid.equals(player.getUuid());
    }

    public boolean canFollowOwner() {
        if (getMode() == CompanionMode.AUTO) { return false; }
        if (sitting || task != CompanionTask.NONE || pvpEnabled) {
            return false;
        }
        CompanionMode mode = getMode();
        if (mode.follows()) {
            return true;
        }
        PlayerEntity owner = getOwner();
        if (owner == null) {
            return false;
        }
        // A fisher tags along only when far away so it can freely walk to banks, chests and trees.
        return mode.isFishing() && squaredDistanceTo(owner) > 32.0 * 32.0;
    }

    public boolean ownerIsNearby() {
        if (getMode() == CompanionMode.AUTO) { return true; }
        CompanionMode mode = getMode();
        // Commanded work has no distance limit: the NPC keeps mining, chopping
        // or farming wherever the order sent it, no matter where the owner is.
        if (mode.isWorkMode()) { return true; }
        PlayerEntity owner = getOwner();
        return owner == null || squaredDistanceTo(owner) <= 40.0 * 40.0;
    }

    public int getHazardCooldown() {
        return hazardCooldown;
    }

    private int hazardCooldown;

    // ------------------------------------------------------------------
    // Inventory, food and hunger
    // ------------------------------------------------------------------

    public ItemStack addToInventory(ItemStack stack) {
        return inventory.addStack(stack);
    }

    /** Number of occupied inventory slots, shown by /companion info. */
    public int usedSlots() {
        int used = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (!inventory.getStack(slot).isEmpty()) {
                used++;
            }
        }
        return used;
    }

    /** Whether the inventory has an empty slot or can merge this stack. */
    public boolean canAccept(ItemStack stack) {
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack existing = inventory.getStack(slot);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.areItemsAndComponentsEqual(existing, stack)
                    && existing.getCount() < existing.getMaxCount()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasFood() {
        return findBestFoodSlot() >= 0;
    }

    public int findBestFoodSlot() {
        int bestSlot = -1;
        float bestScore = Float.NEGATIVE_INFINITY;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            var food = stack.get(net.minecraft.component.DataComponentTypes.FOOD);
            if (food != null) {
                float score = food.nutrition() * 10.0F + food.saturation();
                if (isUnsafeFood(stack)) {
                    // Only eat poisonous/harmful foods as a last resort when nothing safe exists.
                    score -= 1000.0F;
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestSlot = slot;
                }
            }
        }
        return bestSlot;
    }

    public static boolean isUnsafeFood(ItemStack stack) {
        return stack.isOf(Items.PUFFERFISH) || stack.isOf(Items.SPIDER_EYE)
                || stack.isOf(Items.POISONOUS_POTATO) || stack.isOf(Items.ROTTEN_FLESH)
                || stack.isOf(Items.CHORUS_FRUIT);
    }

    public int countSafeFoodItems() {
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && stack.get(net.minecraft.component.DataComponentTypes.FOOD) != null
                    && !isUnsafeFood(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** Eats the most filling item and returns true when a bite happened. */
    public boolean eatBestFood() {
        return eatBestFood(false);
    }

    /**
     * Eats the most filling item; a restorative bite also heals two health, which
     * is how a companion recovers after breaking off a losing fight.
     */
    public boolean eatBestFood(boolean restorative) {
        int slot = findBestFoodSlot();
        if (slot < 0) {
            return false;
        }
        ItemStack stack = inventory.getStack(slot);
        var food = stack.get(net.minecraft.component.DataComponentTypes.FOOD);
        if (food == null) {
            return false;
        }
        ItemStack eaten = stack.copyWithCount(1);
        setHunger(getHunger() + food.nutrition());
        if (restorative) {
            heal(2.0F);
        }
        stack.decrement(1);
        if (stack.isEmpty()) {
            inventory.setStack(slot, ItemStack.EMPTY);
        }
        inventory.markDirty();
        getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_GENERIC_EAT,
                SoundCategory.NEUTRAL, 0.7F, 0.9F + random.nextFloat() * 0.2F);
        if (getWorld() instanceof ServerWorld serverWorld) {
            serverWorld.spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, eaten),
                    getX(), getY() + 1.2, getZ(), 6, 0.2, 0.2, 0.2, 0.02);
        }
        return true;
    }

    public boolean hasSeedFor(Block crop) {
        Item seed = seedItemFor(crop);
        return seed != null && countItem(seed) > 0;
    }

    public void consumeSeed(Block crop) {
        Item seed = seedItemFor(crop);
        if (seed == null) {
            return;
        }
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isOf(seed)) {
                stack.decrement(1);
                if (stack.isEmpty()) {
                    inventory.setStack(slot, ItemStack.EMPTY);
                }
                inventory.markDirty();
                return;
            }
        }
    }

    public int countItem(Item item) {
        int count = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isOf(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public boolean hasItem(Item item) {
        return countItem(item) > 0;
    }

    /** Removes exactly {@code amount} of an item, or nothing when the pack is short. */
    public boolean takeItems(Item item, int amount) {
        if (amount <= 0 || countItem(item) < amount) {
            return false;
        }
        removeMatching(stack -> stack.isOf(item), amount);
        return true;
    }

    public void giveItem(ItemStack stack) {
        if (!stack.isEmpty()) {
            addOrDrop(stack);
        }
    }

    /** Puts a stack in the main hand, keeping the previous stack in the pack. */
    public void holdItem(ItemStack stack) {
        ItemStack old = getMainHandStack();
        setStackInHand(Hand.MAIN_HAND, stack);
        if (!old.isEmpty()) {
            addOrDrop(old);
        }
    }

    @Nullable
    private static Item seedItemFor(Block crop) {
        if (crop == Blocks.WHEAT) {
            return Items.WHEAT_SEEDS;
        }
        if (crop == Blocks.CARROTS) {
            return Items.CARROT;
        }
        if (crop == Blocks.POTATOES) {
            return Items.POTATO;
        }
        if (crop == Blocks.BEETROOTS) {
            return Items.BEETROOT_SEEDS;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Self-crafted tools
    // ------------------------------------------------------------------

    /** Tier of the tool held in the main hand, or -1 when it is the wrong kind. */
    public int getToolTier(ToolKind kind) {
        return toolTier(getMainHandStack(), kind);
    }

    /** Vanilla-style check used to skip ores the current pickaxe cannot harvest. */
    public boolean canHarvest(BlockState state) {
        if (state.isIn(BlockTags.PICKAXE_MINEABLE)) {
            return getToolTier(ToolKind.PICKAXE) >= requiredToolTier(state) && getMainHandStack().isSuitableFor(state);
        }
        // Blocks that need no tool (logs, dirt, crops...) can be harvested by hand,
        // exactly like a player starting the world with empty pockets.
        if (!state.isToolRequired()) {
            return true;
        }
        ItemStack held = getMainHandStack();
        return !held.isEmpty() && held.isSuitableFor(state);
    }

    /**
     * Makes sure a tool of the requested kind and minimum tier is in the main hand.
     * Missing tools are crafted from logs, planks, cobblestone, iron or diamonds
     * already inside the companion inventory.
     */
    public boolean ensureTool(ToolKind kind, int minTier) {
        int heldTier = toolTier(getMainHandStack(), kind);
        int betterSlot = bestToolSlot(kind, Math.max(minTier, heldTier + 1));
        if (betterSlot >= 0) {
            equipToolFromSlot(betterSlot);
            return true;
        }
        if (heldTier >= minTier) {
            return true;
        }
        int slot = bestToolSlot(kind, minTier);
        if (slot >= 0) {
            equipToolFromSlot(slot);
            return true;
        }
        for (int tier = Math.max(0, minTier); tier <= 3; tier++) {
            if (craftTool(kind, tier)) {
                return true;
            }
        }
        if (kind == ToolKind.PICKAXE) { equipment.requestPickaxe(minTier); }
        else if (!equipment.attempting()) { storage.requestTool(kind, minTier); }
        return false;
    }

    private int bestToolSlot(ToolKind kind, int minTier) {
        int bestSlot = -1;
        int bestTier = -1;
        for (int slot = 0; slot < inventory.size(); slot++) {
            int tier = toolTier(inventory.getStack(slot), kind);
            if (tier >= minTier && tier > bestTier) {
                bestTier = tier;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private void equipToolFromSlot(int slot) {
        ItemStack tool = inventory.getStack(slot);
        ItemStack old = getMainHandStack();
        setStackInHand(Hand.MAIN_HAND, tool);
        inventory.setStack(slot, old);
        inventory.markDirty();
    }

    private boolean craftTool(ToolKind kind, int tier) {
        if (tier < 0 || tier > 3 || !ensureSticks(2)) {
            return false;
        }
        Predicate<ItemStack> material;
        // A shovel is a one-material tool; axes and pickaxes take three.
        int amount = kind == ToolKind.SHOVEL ? 1 : 3;
        switch (tier) {
            case 0 -> {
                if (!ensurePlanks(amount)) {
                    return false;
                }
                material = CompanionEntity::isPlank;
            }
            case 1 -> material = CompanionEntity::isCobblestone;
            case 2 -> {
                smeltRawIronForTools(amount);
                material = CompanionEntity::isIronMaterial;
            }
            default -> material = stack -> stack.isOf(Items.DIAMOND);
        }
        if (countMatching(material) < amount) {
            return false;
        }
        removeMatching(material, amount);
        removeMatching(stack -> stack.isOf(Items.STICK), 2);
        holdCraftedTool(new ItemStack(toolItem(kind, tier)));
        return true;
    }

    /** Smelts raw iron into iron ingots using a nearby or crafted furnace when upgrading tools. */
    public boolean smeltRawIronForTools(int neededIngots) {
        int current = countMatching(CompanionEntity::isIronMaterial);
        if (current >= neededIngots) {
            return true;
        }
        int missing = neededIngots - current;
        int raw = countItem(Items.RAW_IRON);
        if (raw <= 0) {
            return false;
        }
        boolean hasFurnace = hasItem(Items.FURNACE) || hasItem(Items.BLAST_FURNACE)
                || findNearestBlock(6, 4, state -> state.isOf(Blocks.FURNACE) || state.isOf(Blocks.BLAST_FURNACE)) != null;
        if (!hasFurnace && countMatching(CompanionEntity::isCobblestone) >= 8) {
            removeMatching(CompanionEntity::isCobblestone, 8);
            addOrDrop(new ItemStack(Items.FURNACE));
            hasFurnace = true;
        }
        if (!hasFurnace) {
            return false;
        }
        int toSmelt = Math.min(missing, raw);
        takeItems(Items.RAW_IRON, toSmelt);
        if (countItem(Items.COAL) > 0) {
            takeItems(Items.COAL, 1);
        } else if (countItem(Items.CHARCOAL) > 0) {
            takeItems(Items.CHARCOAL, 1);
        } else if (countMatching(CompanionEntity::isPlank) > 0) {
            removeMatching(CompanionEntity::isPlank, 1);
        }
        addOrDrop(new ItemStack(Items.IRON_INGOT, toSmelt));
        return countMatching(CompanionEntity::isIronMaterial) >= neededIngots;
    }

    private static Item toolItem(ToolKind kind, int tier) {
        return switch (kind) {
            case AXE -> switch (tier) {
                case 0 -> Items.WOODEN_AXE;
                case 1 -> Items.STONE_AXE;
                case 2 -> Items.IRON_AXE;
                default -> Items.DIAMOND_AXE;
            };
            case PICKAXE -> switch (tier) {
                case 0 -> Items.WOODEN_PICKAXE;
                case 1 -> Items.STONE_PICKAXE;
                case 2 -> Items.IRON_PICKAXE;
                default -> Items.DIAMOND_PICKAXE;
            };
            case SHOVEL -> switch (tier) {
                case 0 -> Items.WOODEN_SHOVEL;
                case 1 -> Items.STONE_SHOVEL;
                case 2 -> Items.IRON_SHOVEL;
                default -> Items.DIAMOND_SHOVEL;
            };
        };
    }

    private void holdCraftedTool(ItemStack tool) {
        ItemStack old = getMainHandStack();
        setStackInHand(Hand.MAIN_HAND, tool);
        if (!old.isEmpty()) {
            ItemStack remainder = addToInventory(old);
            if (!remainder.isEmpty()) {
                dropStack(remainder);
            }
        }
        getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_GRINDSTONE_USE,
                SoundCategory.PLAYERS, 0.45F, 0.9F + random.nextFloat() * 0.2F);
        if (getWorld() instanceof ServerWorld serverWorld) {
            serverWorld.spawnParticles(ParticleTypes.CRIT, getX(), getY() + 1.2, getZ(),
                    8, 0.25, 0.25, 0.25, 0.02);
        }
    }

    public boolean ensureSticks(int needed) {
        for (int guard = 0; guard < 8 && countMatching(stack -> stack.isOf(Items.STICK)) < needed;
                guard++) {
            if (!ensurePlanks(2)) {
                return false;
            }
            removeMatching(CompanionEntity::isPlank, 2);
            addOrDrop(new ItemStack(Items.STICK, 4));
        }
        return countMatching(stack -> stack.isOf(Items.STICK)) >= needed;
    }

    public boolean ensurePlanks(int needed) {
        for (int guard = 0; guard < 16 && countMatching(CompanionEntity::isPlank) < needed; guard++) {
            if (!convertLogToPlanks()) {
                break;
            }
        }
        return countMatching(CompanionEntity::isPlank) >= needed;
    }

    private boolean convertLogToPlanks() {
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isIn(ItemTags.LOGS)) {
                continue;
            }
            stack.decrement(1);
            if (stack.isEmpty()) {
                inventory.setStack(slot, ItemStack.EMPTY);
            }
            inventory.markDirty();
            ItemStack planks = new ItemStack(Items.OAK_PLANKS, 4);
            addOrDrop(planks);
            recordGathered(planks);
            return true;
        }
        return false;
    }

    private void addOrDrop(ItemStack stack) {
        ItemStack remainder = addToInventory(stack);
        if (!remainder.isEmpty()) {
            dropStack(remainder);
        }
    }

    public int countMatching(Predicate<ItemStack> predicate) {
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && predicate.test(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public void removeMatching(Predicate<ItemStack> predicate, int amount) {
        int remaining = amount;
        for (int slot = 0; slot < inventory.size() && remaining > 0; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isEmpty() || !predicate.test(stack)) {
                continue;
            }
            int taken = Math.min(remaining, stack.getCount());
            stack.decrement(taken);
            remaining -= taken;
            if (stack.isEmpty()) {
                inventory.setStack(slot, ItemStack.EMPTY);
            }
        }
        inventory.markDirty();
    }

    private static boolean isPlank(ItemStack stack) {
        return stack.isIn(ItemTags.PLANKS);
    }

    private static boolean isCobblestone(ItemStack stack) {
        return stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE)
                || stack.isOf(Items.BLACKSTONE);
    }

    private static boolean isIronMaterial(ItemStack stack) {
        return stack.isOf(Items.IRON_INGOT);
    }

    public static int toolTier(ItemStack stack, ToolKind kind) {
        if (stack.isEmpty()) {
            return -1;
        }
        if (kind == ToolKind.AXE) {
            if (stack.isOf(Items.WOODEN_AXE)) {
                return 0;
            }
            if (stack.isOf(Items.STONE_AXE) || stack.isOf(Items.GOLDEN_AXE)) {
                return 1;
            }
            if (stack.isOf(Items.IRON_AXE)) {
                return 2;
            }
            if (stack.isOf(Items.DIAMOND_AXE)) {
                return 3;
            }
            return stack.isOf(Items.NETHERITE_AXE) ? 4 : -1;
        }
        if (kind == ToolKind.SHOVEL) {
            if (stack.isOf(Items.WOODEN_SHOVEL)) {
                return 0;
            }
            if (stack.isOf(Items.STONE_SHOVEL) || stack.isOf(Items.GOLDEN_SHOVEL)) {
                return 1;
            }
            if (stack.isOf(Items.IRON_SHOVEL)) {
                return 2;
            }
            if (stack.isOf(Items.DIAMOND_SHOVEL)) {
                return 3;
            }
            return stack.isOf(Items.NETHERITE_SHOVEL) ? 4 : -1;
        }
        if (stack.isOf(Items.WOODEN_PICKAXE)) {
            return 0;
        }
        if (stack.isOf(Items.STONE_PICKAXE) || stack.isOf(Items.GOLDEN_PICKAXE)) {
            return 1;
        }
        if (stack.isOf(Items.IRON_PICKAXE)) {
            return 2;
        }
        if (stack.isOf(Items.DIAMOND_PICKAXE)) {
            return 3;
        }
        return stack.isOf(Items.NETHERITE_PICKAXE) ? 4 : -1;
    }

    // ------------------------------------------------------------------
    // Combat sword and workbench
    // ------------------------------------------------------------------

    public boolean holdsSword() {
        return swordTier(getMainHandStack()) >= 0;
    }

    private static int swordTier(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof SwordItem)) {
            return -1;
        }
        if (stack.isOf(Items.WOODEN_SWORD)) {
            return 0;
        }
        if (stack.isOf(Items.STONE_SWORD) || stack.isOf(Items.GOLDEN_SWORD)) {
            return 1;
        }
        if (stack.isOf(Items.IRON_SWORD)) {
            return 2;
        }
        if (stack.isOf(Items.DIAMOND_SWORD)) {
            return 3;
        }
        return stack.isOf(Items.NETHERITE_SWORD) ? 4 : -1;
    }

    private int bestSwordSlot() {
        int bestSlot = -1;
        int bestTier = -1;
        for (int slot = 0; slot < inventory.size(); slot++) {
            int tier = swordTier(inventory.getStack(slot));
            if (tier > bestTier) {
                bestTier = tier;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    /**
     * Equips the strongest melee weapon from the pack (sword preferred, axe fallback)
     * without crafting or sending chat prompts. Used when entering defensive combat.
     */
    public boolean equipBestWeapon() {
        int heldSword = swordTier(getMainHandStack());
        int betterSword = bestSwordSlot();
        if (betterSword >= 0 && swordTier(inventory.getStack(betterSword)) > heldSword) {
            equipToolFromSlot(betterSword);
            return true;
        }
        if (heldSword >= 0) {
            return true;
        }
        int heldAxe = toolTier(getMainHandStack(), ToolKind.AXE);
        int betterAxe = bestToolSlot(ToolKind.AXE, Math.max(0, heldAxe + 1));
        if (betterAxe >= 0) {
            equipToolFromSlot(betterAxe);
            return true;
        }
        return heldAxe >= 0;
    }

    /** Equips a shield from the pack into the offhand when available. */
    public boolean equipShieldIfAvailable() {
        if (getOffHandStack().isOf(Items.SHIELD)) {
            return true;
        }
        if (!getOffHandStack().isEmpty()) {
            return false;
        }
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isOf(Items.SHIELD)) {
                setStackInHand(Hand.OFF_HAND, stack);
                inventory.setStack(slot, ItemStack.EMPTY);
                inventory.markDirty();
                return true;
            }
        }
        return false;
    }

    /**
     * Puts a sword in the main hand: equips the strongest one from the pack, or crafts the best
     * tier the materials allow, placing a crafting table first like a player would.
     */
    public boolean ensureSword() {
        int heldTier = swordTier(getMainHandStack());
        int slot = bestSwordSlot();
        if (slot >= 0 && swordTier(inventory.getStack(slot)) > heldTier) {
            equipToolFromSlot(slot);
            return true;
        }
        if (heldTier >= 0) {
            return true;
        }
        ensureCraftingTable();
        for (int tier = 3; tier >= 0; tier--) {
            if (craftSword(tier)) {
                return true;
            }
        }
        java.util.function.Predicate<ItemStack> sword = stack -> stack.getItem() instanceof SwordItem;
        if (storage.findSupply(new CompanionStorage.Need(sword, 1)) != null) {
            storage.request(sword, 1);
        } else if (countMatching(stack -> stack.isOf(Items.STICK)) < 1) {
            storage.request(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS), 3);
        } else {
            storage.request(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)
                    || isCobblestone(stack) || isIronMaterial(stack) || stack.isOf(Items.DIAMOND), 2);
        }
        notifySwordMaterials();
        return false;
    }

    private boolean craftSword(int tier) {
        if (tier < 0 || tier > 3 || !ensureSticks(1)) {
            return false;
        }
        Predicate<ItemStack> material;
        Item result;
        switch (tier) {
            case 0 -> {
                if (!ensurePlanks(2)) {
                    return false;
                }
                material = CompanionEntity::isPlank;
                result = Items.WOODEN_SWORD;
            }
            case 1 -> {
                material = CompanionEntity::isCobblestone;
                result = Items.STONE_SWORD;
            }
            case 2 -> {
                smeltRawIronForTools(2);
                material = CompanionEntity::isIronMaterial;
                result = Items.IRON_SWORD;
            }
            default -> {
                material = stack -> stack.isOf(Items.DIAMOND);
                result = Items.DIAMOND_SWORD;
            }
        }
        if (countMatching(material) < 2) {
            return false;
        }
        removeMatching(material, 2);
        removeMatching(stack -> stack.isOf(Items.STICK), 1);
        ItemStack sword = new ItemStack(result);
        holdCraftedTool(sword);
        CompanionDialogue.gearCrafted(this, sword);
        return true;
    }

    /**
     * Places (or reuses) a crafting table near the companion. Returns true when a
     * table is standing within reach; the sword recipe itself is instant.
     */
    public boolean ensureCraftingTable() {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        if (craftingTablePos != null
                && world.getBlockState(craftingTablePos).isOf(Blocks.CRAFTING_TABLE)) {
            return true;
        }
        BlockPos near = findNearbyTable(world);
        if (near != null) {
            craftingTablePos = near;
            return true;
        }
        ItemStack table = takeItem(Items.CRAFTING_TABLE, 1);
        if (table.isEmpty()) {
            if (!ensurePlanks(4)) {
                return false;
            }
            removeMatching(CompanionEntity::isPlank, 4);
        }
        if (placeTable(world)) {
            return true;
        }
        if (table.isEmpty()) {
            addOrDrop(new ItemStack(Items.CRAFTING_TABLE));
        } else {
            addOrDrop(table);
        }
        return false;
    }

    @Nullable
    private BlockPos findNearbyTable(ServerWorld world) {
        BlockPos origin = getBlockPos();
        for (BlockPos pos : BlockPos.iterate(origin.add(-5, -3, -5), origin.add(5, 3, 5))) {
            if (world.getBlockState(pos).isOf(Blocks.CRAFTING_TABLE)) {
                return pos.toImmutable();
            }
        }
        return null;
    }

    private boolean placeTable(ServerWorld world) {
        Direction facing = getHorizontalFacing();
        Direction[] directions = {facing, facing.rotateYClockwise(),
                facing.rotateYCounterclockwise(), facing.getOpposite()};
        for (Direction direction : directions) {
            for (int distance = 1; distance <= 2; distance++) {
                BlockPos pos = getBlockPos().offset(direction, distance);
                if (!world.getBlockState(pos).isAir()) {
                    continue;
                }
                BlockPos below = pos.down();
                BlockState support = world.getBlockState(below);
                if (support.isAir() || !support.getFluidState().isEmpty()
                        || !support.isSolidBlock(world, below)) {
                    continue;
                }
                world.setBlockState(pos, Blocks.CRAFTING_TABLE.getDefaultState(),
                        Block.NOTIFY_ALL);
                world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 0.8F,
                        0.9F + random.nextFloat() * 0.2F);
                swingHand(Hand.MAIN_HAND, true);
                craftingTablePos = pos;
                return true;
            }
        }
        return false;
    }

    private void notifySwordMaterials() {
        if (gearChatCooldown > 0) {
            return;
        }
        gearChatCooldown = 2400;
        CompanionDialogue.swordMissingMaterials(this, "gỗ ván", "wooden planks");
    }

    /** Removes and returns up to {@code amount} of one item, or an empty stack. */
    public ItemStack takeItem(Item item, int amount) {
        int taken = 0;
        for (int slot = 0; slot < inventory.size() && taken < amount; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isOf(item)) {
                continue;
            }
            int move = Math.min(amount - taken, stack.getCount());
            stack.decrement(move);
            taken += move;
            if (stack.isEmpty()) {
                inventory.setStack(slot, ItemStack.EMPTY);
            }
        }
        if (taken == 0) {
            return ItemStack.EMPTY;
        }
        inventory.markDirty();
        return new ItemStack(item, taken);
    }

    // ------------------------------------------------------------------
    // Fishing rod crafting
    // ------------------------------------------------------------------

    /** Whether a fishing rod is already held in the main hand. */
    public boolean holdsFishingRod() {
        return getMainHandStack().isOf(Items.FISHING_ROD);
    }

    /** Whether the companion holds a fishing rod in hand or carries one in its pack. */
    public boolean hasFishingRodAnywhere() {
        return holdsFishingRod() || hasItem(Items.FISHING_ROD);
    }

    /** Whether the inventory contains the string and sticks needed for a rod. */
    public boolean hasFishingMaterials() {
        return countMatching(stack -> stack.isOf(Items.STICK)) >= 3
                && countMatching(stack -> stack.isOf(Items.STRING)) >= 2;
    }

    /**
     * Swaps to an existing rod or crafts one from three sticks and two string,
     * mirroring the vanilla recipe. Returns false when the materials are missing.
     */
    public boolean ensureFishingRod() {
        if (holdsFishingRod()) {
            return true;
        }
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getStack(slot).isOf(Items.FISHING_ROD)) {
                equipToolFromSlot(slot);
                return true;
            }
        }
        if (!ensureSticks(3)) {
            equipment.requestRod();
            return false;
        }
        if (!hasFishingMaterials()) {
            equipment.requestRod();
            return false;
        }
        removeMatching(stack -> stack.isOf(Items.STICK), 3);
        removeMatching(stack -> stack.isOf(Items.STRING), 2);
        holdCraftedTool(new ItemStack(Items.FISHING_ROD));
        return true;
    }

    public boolean ensureHoe() {
        if (getMainHandStack().getItem() instanceof net.minecraft.item.HoeItem) { return true; }
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getStack(slot).getItem() instanceof net.minecraft.item.HoeItem) {
                equipToolFromSlot(slot);
                return true;
            }
        }
        if (!ensureCraftingTable() || !ensureSticks(2)) {
            storage.request(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS), 4);
            return false;
        }
        if (countMatching(CompanionEntity::isCobblestone) >= 2) {
            removeMatching(CompanionEntity::isCobblestone, 2);
            removeMatching(stack -> stack.isOf(Items.STICK), 2);
            holdCraftedTool(new ItemStack(Items.STONE_HOE));
            return true;
        }
        if (ensurePlanks(2)) {
            removeMatching(CompanionEntity::isPlank, 2);
            removeMatching(stack -> stack.isOf(Items.STICK), 2);
            holdCraftedTool(new ItemStack(Items.WOODEN_HOE));
            return true;
        }
        storage.request(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS), 3);
        return false;
    }

    /** Stores what fits in the inventory and drops the rest in front of the companion. */
    public void storeItem(ItemStack stack) {
        addOrDrop(stack);
    }

    /**
     * Rolls vanilla-like fishing loot, stores it and wears the rod by one point.
     * Exposed separately from the goal so the catch can be tested deterministically.
     */
    public ItemStack catchFish() {
        ItemStack loot = rollFishingLoot();
        recordGathered(loot);
        addOrDrop(loot);
        ItemStack rod = getMainHandStack();
        if (rod.isOf(Items.FISHING_ROD) && rod.isDamageable()) {
            rod.damage(1, this, EquipmentSlot.MAINHAND);
        }
        return loot;
    }

    private ItemStack rollFishingLoot() {
        int roll = random.nextInt(100);
        if (roll < 40) {
            return new ItemStack(Items.COD);
        }
        if (roll < 65) {
            return new ItemStack(Items.SALMON);
        }
        if (roll < 73) {
            return new ItemStack(Items.TROPICAL_FISH);
        }
        if (roll < 77) {
            return new ItemStack(Items.PUFFERFISH);
        }
        if (roll < 97) {
            return switch (random.nextInt(6)) {
                case 0 -> new ItemStack(Items.LEATHER);
                case 1 -> new ItemStack(Items.BONE);
                case 2 -> new ItemStack(Items.STRING, 1 + random.nextInt(2));
                case 3 -> new ItemStack(Items.STICK, 1 + random.nextInt(4));
                case 4 -> new ItemStack(Items.BOWL);
                default -> new ItemStack(Items.INK_SAC, 1 + random.nextInt(3));
            };
        }
        return random.nextBoolean()
                ? new ItemStack(Items.NAUTILUS_SHELL)
                : new ItemStack(Items.NAME_TAG);
    }

    /** Public wrapper used by the fishing goal to validate shore positions. */
    public boolean canStandAt(ServerWorld world, BlockPos pos) {
        return isClearStandingSpace(world, pos);
    }

    // ------------------------------------------------------------------
    // Armor
    // ------------------------------------------------------------------

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    /**
     * Wears the strongest armor piece for every slot found in the pack. A weaker
     * piece already worn is swapped back into the inventory instead of vanishing.
     */
    public boolean equipBestArmor() {
        if (getWorld().isClient) {
            return false;
        }
        boolean changed = false;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            int bestSlot = -1;
            int bestScore = armorScore(getEquippedStack(slot), slot);
            for (int index = 0; index < inventory.size(); index++) {
                int score = armorScore(inventory.getStack(index), slot);
                if (score > bestScore) {
                    bestScore = score;
                    bestSlot = index;
                }
            }
            if (bestSlot < 0) {
                continue;
            }
            ItemStack worn = getEquippedStack(slot);
            ItemStack armor = inventory.getStack(bestSlot).copyWithCount(1);
            inventory.getStack(bestSlot).decrement(1);
            if (inventory.getStack(bestSlot).isEmpty()) {
                inventory.setStack(bestSlot, ItemStack.EMPTY);
            }
            equipStack(slot, armor);
            if (!worn.isEmpty()) {
                addOrDrop(worn.copy());
            }
            changed = true;
        }
        if (changed) {
            inventory.markDirty();
        }
        return changed;
    }

    /** Protection first, durability as the tie-breaker (iron over golden, netherite over diamond). */
    private static int armorScore(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor)
                || armor.getSlotType() != slot) {
            return 0;
        }
        return armor.getProtection() * 1000 + stack.getMaxDamage();
    }

    // ------------------------------------------------------------------
    // Building blocks, safe descent and staircase mining
    // ------------------------------------------------------------------

    public boolean hasBuildingBlocks() {
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (isBuildingMaterial(inventory.getStack(slot))) {
                return true;
            }
        }
        return false;
    }

    /** True when the pack can produce a building block, even after turning logs into planks. */
    public boolean hasCraftableBuildingBlock() {
        return hasBuildingBlocks()
                || countMatching(stack -> stack.isIn(ItemTags.LOGS)) > 0;
    }

    /** Total building blocks currently in the companion pack. */
    public int countBuildingBlocks() {
        return countMatching(CompanionEntity::isBuildingMaterial);
    }

    /** Turns logs into planks until the pack holds {@code needed} building blocks. */
    public boolean ensureBuildingBlocks(int needed) {
        for (int guard = 0; guard < 32 && countBuildingBlocks() < needed; guard++) {
            if (!convertLogToPlanks()) {
                break;
            }
        }
        boolean ready = countBuildingBlocks() >= needed;
        if (!ready) { storage.request(CompanionEntity::isBuildingMaterial, Math.max(needed, 16)); }
        return ready;
    }

    public ItemStack takeBuildingBlock() {
        return takeBuildingBlock(false);
    }

    /**
     * Takes one building block from the pack. When {@code avoidFalling} is true
     * (used for bridging over air), prefers non-falling solid blocks over sand/gravel.
     */
    public ItemStack takeBuildingBlock(boolean avoidFalling) {
        if (!hasBuildingBlocks()) {
            convertLogToPlanks();
        }
        if (avoidFalling) {
            for (int slot = 0; slot < inventory.size(); slot++) {
                ItemStack stack = inventory.getStack(slot);
                if (!isBuildingMaterial(stack) || isFallingBlock(stack)) {
                    continue;
                }
                ItemStack taken = stack.copyWithCount(1);
                stack.decrement(1);
                if (stack.isEmpty()) {
                    inventory.setStack(slot, ItemStack.EMPTY);
                }
                inventory.markDirty();
                return taken;
            }
            // Try converting logs to planks before falling back to sand/gravel.
            if (convertLogToPlanks()) {
                return takeBuildingBlock(true);
            }
        }
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!isBuildingMaterial(stack)) {
                continue;
            }
            ItemStack taken = stack.copyWithCount(1);
            stack.decrement(1);
            if (stack.isEmpty()) {
                inventory.setStack(slot, ItemStack.EMPTY);
            }
            inventory.markDirty();
            return taken;
        }
        return null;
    }

    public static boolean isFallingBlock(ItemStack stack) {
        return stack.isOf(Items.SAND) || stack.isOf(Items.RED_SAND) || stack.isOf(Items.GRAVEL);
    }

    public static boolean isBuildingMaterial(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.isIn(ItemTags.PLANKS)) {
            return true;
        }
        return stack.isOf(Items.DIRT) || stack.isOf(Items.GRASS_BLOCK)
                || stack.isOf(Items.COARSE_DIRT) || stack.isOf(Items.ROOTED_DIRT)
                || stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE)
                || stack.isOf(Items.STONE) || stack.isOf(Items.DEEPSLATE)
                || stack.isOf(Items.GRANITE) || stack.isOf(Items.DIORITE)
                || stack.isOf(Items.ANDESITE) || stack.isOf(Items.TUFF)
                || stack.isOf(Items.NETHERRACK) || stack.isOf(Items.SAND)
                || stack.isOf(Items.RED_SAND) || stack.isOf(Items.GRAVEL);
    }

    private boolean isClearStandingSpace(ServerWorld world, BlockPos pos) {
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        return feet.isAir() && head.isAir()
                && feet.getFluidState().isEmpty() && head.getFluidState().isEmpty()
                && !isDangerousBlock(pos) && !isDangerousBlock(pos.up());
    }

    /**
     * Steps one block forward and down toward the owner, placing a support block
     * underneath when the drop is open air. The companion walks off the ledge
     * and gravity lowers it onto the placed block; no coordinates are snapped.
     */
    public boolean placeDescentStep(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)
                || isPerformingPhysicalAction()) {
            return false;
        }
        BlockPos landing = getBlockPos().offset(direction).down();
        if (landing.getY() <= serverWorld.getBottomY() + 1) {
            return false;
        }
        if (!isClearStandingSpace(serverWorld, landing) || hasLavaNeighbor(serverWorld, landing)) {
            return false;
        }
        BlockPos support = landing.down();
        BlockState supportState = serverWorld.getBlockState(support);
        if (!supportState.getFluidState().isEmpty() || isDangerousBlock(support)) {
            return false;
        }
        if (supportState.isAir()) {
            ItemStack block = takeBuildingBlock(true);
            if (block == null || !(block.getItem() instanceof BlockItem blockItem)) {
                if (block != null) {
                    addOrDrop(block);
                }
                return false;
            }
            BlockState placed = blockItem.getBlock().getDefaultState();
            if (!placed.isSolidBlock(serverWorld, support)) {
                addOrDrop(block);
                return false;
            }
            placeTraversalBlock(serverWorld, support, placed);
        } else if (!supportState.isSolidBlock(serverWorld, support)) {
            return false;
        }
        beginPhysicalAction(PhysicalAction.DESCEND, null);
        physicalActionTarget = Vec3d.ofBottomCenter(landing);
        faceDirection(direction);
        setVelocity(direction.getOffsetX() * 0.25, 0.0, direction.getOffsetZ() * 0.25);
        return true;
    }

    /** True when the next step in this direction is open air, so walking would fall. */
    public boolean hasGapAhead(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockPos landing = getBlockPos().offset(direction);
        if (landing.getY() <= serverWorld.getBottomY() + 1
                || landing.getY() >= serverWorld.getHeight() - 2) {
            return false;
        }
        BlockState feet = serverWorld.getBlockState(landing);
        BlockState head = serverWorld.getBlockState(landing.up());
        if (!feet.isAir() || !head.isAir()
                || !feet.getFluidState().isEmpty() || !head.getFluidState().isEmpty()) {
            return false;
        }
        BlockState support = serverWorld.getBlockState(landing.down());
        return support.isAir() && support.getFluidState().isEmpty()
                && !hasLavaNeighbor(serverWorld, landing);
    }

    /** True when the block in front blocks both feet and head, like a wall. */
    public boolean isFrontBlocked(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        return !isClearStandingSpace(serverWorld, getBlockPos().offset(direction));
    }

    /**
     * Block that currently blocks the companion at feet or head height in this
     * direction and may be mined away, or {@code null} when the way is free or
     * the obstruction must not be touched (bedrock, fluids, containers, doors).
     */
    @Nullable
    public BlockPos blockingBlockAhead(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return null;
        }
        BlockPos front = getBlockPos().offset(direction);
        BlockState feet = serverWorld.getBlockState(front);
        if (!feet.isAir()) {
            // Never undermine a floating wall: bridging is safer than opening a pit.
            if (serverWorld.getBlockState(front.down()).isAir()) {
                return null;
            }
            return isBreakableForPath(serverWorld, front, feet) ? front : null;
        }
        BlockPos headPos = front.up();
        BlockState head = serverWorld.getBlockState(headPos);
        return !head.isAir() && isBreakableForPath(serverWorld, headPos, head) ? headPos : null;
    }

    /** True when the companion can mine the obstruction ahead with the right tool. */
    public boolean hasBreakableBlockAhead(Direction direction) {
        return blockingBlockAhead(direction) != null;
    }

    /** True when the obstruction ahead can be mined right now or after crafting a tool. */
    public boolean canBreakThrough(Direction direction) {
        BlockPos pos = blockingBlockAhead(direction);
        return pos != null && getWorld() instanceof ServerWorld serverWorld
                && canPrepareToolFor(serverWorld.getBlockState(pos));
    }

    /**
     * Head-height block that can be removed to turn the solid block in front
     * into a one-block step. Used to dig out of a hole when no building blocks
     * are left in the pack.
     */
    @Nullable
    public BlockPos stepBlockAhead(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return null;
        }
        BlockPos front = getBlockPos().offset(direction);
        BlockState step = serverWorld.getBlockState(front);
        if (!step.isSolidBlock(serverWorld, front) || !step.getFluidState().isEmpty()
                || isDangerousBlock(front)) {
            return null;
        }
        BlockPos head = front.up();
        if (!serverWorld.getBlockState(head.up()).isAir()) {
            // No room to stand on the finished step; leave this direction alone.
            return null;
        }
        BlockState headState = serverWorld.getBlockState(head);
        if (headState.isAir()) {
            return null;
        }
        return isBreakableForPath(serverWorld, head, headState) ? head : null;
    }

    /**
     * True when the companion stands at the bottom of a real depression: the
     * floor is solid, feet and head are open, and at least one column around it
     * tops out two or more blocks above the current feet. That covers the
     * classic one-wide shaft dug while mining as well as the corner of a wider
     * 2x2 hole. The self-escape goal pairs this with a failed path to the owner
     * so a mere ledge next to open ground does not count as a pit.
     */
    public boolean isTrappedInPit() {
        if (getWorld().isClient || !(getWorld() instanceof ServerWorld serverWorld)
                || !isOnGround() || isTouchingWater() || isSleeping()) {
            return false;
        }
        BlockPos feet = getBlockPos();
        BlockPos below = feet.down();
        BlockState floor = serverWorld.getBlockState(below);
        if (!floor.isSolidBlock(serverWorld, below) || !floor.getFluidState().isEmpty()) {
            return false;
        }
        if (!serverWorld.getBlockState(feet).isAir()
                || !serverWorld.getBlockState(feet.up()).isAir()
                || isDangerousBlock(feet) || isDangerousBlock(feet.up())) {
            return false;
        }
        // A hole at least two blocks deep has a rim too high to step or jump
        // onto from the bottom; that is what forces an escape.
        if (escapeTargetY() < feet.getY() + 2) {
            return false;
        }
        // A single high wall is not a pit: a player just walks away from it.
        // Only a small, fully enclosed walkable pocket forces an escape, so the
        // wall between the companion and its owner stays a break-through job.
        return walkablePocketSize(serverWorld, feet) <= 9;
    }

    /**
     * Number of connected, player-walkable cells at the current feet level,
     * capped just above the pit threshold so a long corridor costs almost
     * nothing to reject.
     */
    private int walkablePocketSize(ServerWorld world, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        open.add(start);
        while (!open.isEmpty() && seen.size() < 10) {
            BlockPos pos = open.poll();
            if (!seen.add(pos)) {
                continue;
            }
            for (Direction direction : HORIZONTAL_DIRECTIONS) {
                BlockPos next = pos.offset(direction).toImmutable();
                if (seen.contains(next)) {
                    continue;
                }
                BlockPos floor = next.down();
                BlockState floorState = world.getBlockState(floor);
                if (!floorState.isSolidBlock(world, floor)
                        || !floorState.getFluidState().isEmpty()
                        || !world.getBlockState(next).isAir()
                        || !world.getBlockState(next.up()).isAir()
                        || isDangerousBlock(next) || isDangerousBlock(next.up())) {
                    continue;
                }
                open.add(next);
            }
        }
        return seen.size();
    }

    /**
     * Feet height of the lowest rim the companion can stand on after getting
     * out. Scans every side column up to twenty-four blocks high, so deep
     * mining shafts are handled too instead of being capped at a two-block pit.
     */
    public int escapeTargetY() {
        if (!(getWorld() instanceof ServerWorld serverWorld)) {
            return getBlockY();
        }
        int feetY = getBlockY();
        int target = Integer.MAX_VALUE;
        for (Direction direction : HORIZONTAL_DIRECTIONS) {
            BlockPos side = getBlockPos().offset(direction);
            int y = rimLandingY(serverWorld, side, feetY);
            if (y != NO_RIM) {
                target = Math.min(target, y);
            }
        }
        return target == Integer.MAX_VALUE ? feetY : target;
    }

    /**
     * Lowest Y in this column whose own block and the one above are open air
     * with a solid floor right below, starting one block above the feet.
     * Returns {@link #NO_RIM} when the column offers no rim within reach. The
     * sentinel must stay far from any legal Y so caves below zero still work.
     */
    private int rimLandingY(ServerWorld world, BlockPos column, int feetY) {
        for (int y = feetY + 1; y <= feetY + 24; y++) {
            BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
            BlockPos floor = pos.down();
            BlockState floorState = world.getBlockState(floor);
            if (!floorState.isSolidBlock(world, floor) || !floorState.getFluidState().isEmpty()
                    || isDangerousBlock(floor)) {
                continue;
            }
            if (!world.getBlockState(pos).isAir() || !world.getBlockState(pos.up()).isAir()
                    || isDangerousBlock(pos) || isDangerousBlock(pos.up())) {
                continue;
            }
            return y;
        }
        return NO_RIM;
    }

    private boolean isBreakableForPath(ServerWorld world, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getHardness(world, pos) < 0
                || !state.getFluidState().isEmpty() || hasLavaNeighbor(world, pos)) {
            return false;
        }
        // Leave chests, furnaces, signs and other block entities for the owner,
        // and never knock down a door that could simply be walked through.
        return world.getBlockEntity(pos) == null && !(state.getBlock() instanceof DoorBlock);
    }

    /** The initial ore must actually be visible, including an exposed edge face. */
    public boolean canSeeWorkBlock(BlockPos pos) {
        return canSeeWorkBlock(pos, net.minecraft.world.RaycastContext.ShapeType.COLLIDER);
    }

    public boolean canSeeWorkBlock(BlockPos pos, net.minecraft.world.RaycastContext.ShapeType shape) {
        Vec3d eye = getEyePos();
        Vec3d center = Vec3d.ofCenter(pos);
        for (Direction face : Direction.values()) {
            Vec3d point = center.add(face.getOffsetX() * 0.49, face.getOffsetY() * 0.49,
                    face.getOffsetZ() * 0.49);
            net.minecraft.util.hit.BlockHitResult hit = getWorld().raycast(new net.minecraft.world.RaycastContext(
                    eye, point, shape,
                    net.minecraft.world.RaycastContext.FluidHandling.NONE, this));
            if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
                return true;
            }
        }
        return false;
    }

    public boolean canClearWorkBlock(BlockPos pos) {
        return withinWorkArea(pos) && getWorld() instanceof ServerWorld world && !pos.equals(getBlockPos().down())
                && squaredDistanceTo(Vec3d.ofCenter(pos)) <= 4.5 * 4.5
                && isBreakableForPath(world, pos, world.getBlockState(pos))
                && canPrepareToolFor(world.getBlockState(pos));
    }

    public PathMineResult mineWorkBlock(BlockPos pos) {
        if (!(getWorld() instanceof ServerWorld world) || !canClearWorkBlock(pos)) {
            return PathMineResult.BLOCKED;
        }
        getNavigation().stop();
        getLookControl().lookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return mineBlockAt(world, pos);
    }

    /**
     * Mines one tick of the obstruction ahead, using the correct tool for the
     * material: axe for wood, pickaxe for stone and ores, shovel for dirt, sand
     * and gravel, bare hands for plants. The block disappears when the vanilla
     * hardness-based progress reaches one, and its drops go into the pack.
     */
    public PathMineResult minePathBlock(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return PathMineResult.BLOCKED;
        }
        if (!isFrontBlocked(direction)) {
            resetMiningProgress();
            return PathMineResult.CLEARED;
        }
        BlockPos target = blockingBlockAhead(direction);
        if (target == null) {
            resetMiningProgress();
            return PathMineResult.BLOCKED;
        }
        return mineBlockAt(serverWorld, target);
    }

    /**
     * Mines one tick of the block that has to go for a step up: the block in
     * front at head height when the block below it is solid ground. Once it is
     * gone, the companion can walk up onto that solid block. This is how a
     * player digs their way out of a two-block hole without any spare blocks.
     */
    public PathMineResult mineStepBlock(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return PathMineResult.BLOCKED;
        }
        BlockPos target = stepBlockAhead(direction);
        if (target == null) {
            resetMiningProgress();
            return PathMineResult.BLOCKED;
        }
        return mineBlockAt(serverWorld, target);
    }

    private PathMineResult mineBlockAt(ServerWorld serverWorld, BlockPos target) {
        BlockState state = serverWorld.getBlockState(target);
        if (state.isAir()) {
            resetMiningProgress();
            return PathMineResult.CLEARED;
        }
        if (!target.equals(miningTarget) || miningTargetBlock != state.getBlock()) {
            miningTarget = target;
            miningTargetBlock = state.getBlock();
            miningProgress = 0.0F;
        }
        if (!prepareToolFor(state) || (state.isToolRequired() && !canHarvest(state))) {
            resetMiningProgress();
            // Remember briefly so goals cannot hammer the same block tick after
            // tick with a missing/insufficient tool (the "arm keeps swinging"
            // freeze). The short mark expires as soon as a proper tool exists.
            markUnbreakable(target, 60);
            return PathMineResult.BLOCKED;
        }
        float hardness = state.getHardness(serverWorld, target);
        if (hardness < 0.0F) {
            resetMiningProgress();
            return PathMineResult.BLOCKED;
        }
        miningProgress += miningSpeedFor(getMainHandStack(), state)
                / Math.max(0.05F, hardness) / 30.0F;
        workProgressVersion++;
        swingHand(Hand.MAIN_HAND, true);
        if (--miningEffectCooldown <= 0) {
            miningEffectCooldown = 5;
            playMiningEffects(target, state);
        }
        if (miningProgress >= 1.0F) {
            miningProgress = 0.0F;
            miningTarget = null;
            miningTargetBlock = null;
            return harvestBlock(target) ? PathMineResult.CLEARED : PathMineResult.BLOCKED;
        }
        return PathMineResult.MINING;
    }

    /** Forgets any half-finished mining job. */
    public void resetMiningProgress() {
        miningTarget = null;
        miningTargetBlock = null;
        miningProgress = 0.0F;
    }

    /** Equips (or crafts) the tool vanilla expects for this block. */
    public boolean prepareToolFor(BlockState state) {
        ToolKind kind = toolKindFor(state);
        if (kind == ToolKind.SHOVEL) {
            int heldTier = getToolTier(kind);
            int betterSlot = bestToolSlot(kind, Math.max(0, heldTier + 1));
            if (betterSlot >= 0) {
                equipToolFromSlot(betterSlot);
                return true;
            }
            if (heldTier >= 0) {
                return true;
            }
            int slot = bestToolSlot(kind, 0);
            if (slot >= 0) {
                equipToolFromSlot(slot);
                return true;
            }
            if (task == CompanionTask.SEEK) {
                for (int tier = 0; tier <= 3; tier++) {
                    if (craftTool(ToolKind.SHOVEL, tier)) {
                        return true;
                    }
                }
            }
            return !state.isToolRequired() && emptyHand();
        }
        if (kind == null) {
            if (state.isIn(BlockTags.HOE_MINEABLE)) {
                if (getMainHandStack().getItem() instanceof net.minecraft.item.HoeItem) { return true; }
                for (int slot = 0; slot < inventory.size(); slot++) {
                    if (inventory.getStack(slot).getItem() instanceof net.minecraft.item.HoeItem) {
                        equipToolFromSlot(slot); return true;
                    }
                }
            }
            return !state.isToolRequired() && emptyHand();
        }
        if (ensureTool(kind, requiredToolTier(state))) {
            return true;
        }
        // Soft blocks such as dirt or wood can still be broken by hand when no tool
        // can be made yet, exactly like an empty-handed player.
        return kind != ToolKind.PICKAXE && !state.isToolRequired() && emptyHand();
    }

    private boolean emptyHand() {
        ItemStack held = getMainHandStack();
        if (held.isEmpty()) { return true; }
        ItemStack remaining = inventory.addStack(held.copy());
        setStackInHand(Hand.MAIN_HAND, remaining);
        return remaining.isEmpty();
    }

    /** Side-effect-free version of {@link #prepareToolFor} used before committing. */
    private boolean canPrepareToolFor(BlockState state) {
        ToolKind kind = toolKindFor(state);
        if (kind == null) {
            return !state.isToolRequired();
        }
        int tier = requiredToolTier(state);
        if (getToolTier(kind) >= tier || bestToolSlot(kind, tier) >= 0) {
            return true;
        }
        for (int candidate = tier; candidate <= 3; candidate++) {
            if (canCraftTool(kind, candidate)) {
                return true;
            }
        }
        return kind != ToolKind.PICKAXE && !state.isToolRequired();
    }

    private boolean canCraftTool(ToolKind kind, int tier) {
        if (tier < 0 || tier > 3) {
            return false;
        }
        int amount = kind == ToolKind.SHOVEL ? 1 : 3;
        int planks = countMatching(CompanionEntity::isPlank)
                + countMatching(stack -> stack.isIn(ItemTags.LOGS)) * 4;
        int planksForSticks = countMatching(stack -> stack.isOf(Items.STICK)) < 2 ? 2 : 0;
        if (tier == 0) {
            return planks >= amount + planksForSticks;
        }
        if (planks < planksForSticks) {
            return false;
        }
        return switch (tier) {
            case 1 -> countMatching(CompanionEntity::isCobblestone) >= amount;
            case 2 -> countMatching(CompanionEntity::isIronMaterial) >= amount;
            default -> countMatching(stack -> stack.isOf(Items.DIAMOND)) >= amount;
        };
    }

    @Nullable
    private static ToolKind toolKindFor(BlockState state) {
        if (state.isIn(BlockTags.AXE_MINEABLE)) {
            return ToolKind.AXE;
        }
        if (state.isIn(BlockTags.PICKAXE_MINEABLE)) {
            return ToolKind.PICKAXE;
        }
        if (state.isIn(BlockTags.SHOVEL_MINEABLE)) {
            return ToolKind.SHOVEL;
        }
        return null;
    }

    private static int requiredToolTier(BlockState state) {
        if (state.isIn(BlockTags.NEEDS_DIAMOND_TOOL)) {
            return 3;
        }
        if (state.isIn(BlockTags.NEEDS_IRON_TOOL)) {
            return 2;
        }
        if (state.isIn(BlockTags.NEEDS_STONE_TOOL)) {
            return 1;
        }
        return 0;
    }

    private float miningSpeedFor(ItemStack stack, BlockState state) {
        if (stack.isEmpty() || !stack.isSuitableFor(state)) {
            return 1.0F;
        }
        ToolKind kind = toolKindFor(state);
        int tier = kind == null ? -1 : toolTier(stack, kind);
        return switch (tier) {
            case 0 -> 2.0F;
            case 1 -> 4.0F;
            case 2 -> 6.0F;
            case 3 -> 8.0F;
            case 4 -> 9.0F;
            default -> 1.0F;
        };
    }

    /** True when a one-block ledge can be stepped onto without placing anything. */
    public boolean canStepUpAhead(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockPos front = getBlockPos().offset(direction);
        BlockState step = serverWorld.getBlockState(front);
        if (!step.isSolidBlock(serverWorld, front) || !step.getFluidState().isEmpty()
                || isDangerousBlock(front)) {
            return false;
        }
        BlockPos landing = front.up();
        return isClearStandingSpace(serverWorld, landing)
                && !hasLavaNeighbor(serverWorld, landing);
    }

    /** Jumps onto a one-block ledge in front, like a player climbing a step. */
    public boolean stepUpAhead(Direction direction) {
        if (!(getWorld() instanceof ServerWorld serverWorld) || isPerformingPhysicalAction()
                || !canStepUpAhead(direction)) {
            return false;
        }
        beginPhysicalAction(PhysicalAction.STEP_UP, null);
        physicalActionTarget = Vec3d.ofBottomCenter(getBlockPos().offset(direction).up());
        faceDirection(direction);
        setVelocity(direction.getOffsetX() * 0.28, 0.42, direction.getOffsetZ() * 0.28);
        return true;
    }

    /**
     * Places one support block across a gap and walks onto it. This is the same
     * reflex a player has when a jump is too wide: put a block down and walk on.
     */
    public boolean bridgeStep(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)
                || isPerformingPhysicalAction()
                || !hasGapAhead(direction)) {
            return false;
        }
        BlockPos landing = getBlockPos().offset(direction);
        BlockPos support = landing.down();
        ItemStack block = takeBuildingBlock(true);
        if (block == null) {
            return false;
        }
        if (!(block.getItem() instanceof BlockItem blockItem)) {
            addOrDrop(block);
            return false;
        }
        BlockState placed = blockItem.getBlock().getDefaultState();
        if (!placed.isSolidBlock(serverWorld, support)) {
            addOrDrop(block);
            return false;
        }
        placeTraversalBlock(serverWorld, support, placed);
        beginPhysicalAction(PhysicalAction.BRIDGE, null);
        physicalActionTarget = Vec3d.ofBottomCenter(landing);
        faceDirection(direction);
        setVelocity(direction.getOffsetX() * 0.24, 0.05, direction.getOffsetZ() * 0.24);
        return true;
    }

    /**
     * Pillars up one block by jumping and placing a block under its own feet at
     * the top of the jump, exactly how a player towers upward. The block is
     * registered as scaffolding so it can be removed after the job.
     */
    public boolean pillarStep() {
        return beginPillar(false);
    }

    /** Rising out of water when the bank is too high, using the same jump-and-place. */
    public boolean pillarStepInWater() {
        return beginPillar(true);
    }

    private boolean beginPillar(boolean water) {
        if (getWorld().isClient || isPerformingPhysicalAction()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockPos feet = getBlockPos();
        BlockPos landing = feet.up();
        if (landing.getY() >= serverWorld.getHeight() - 1) {
            return false;
        }
        if (water) {
            BlockState feetState = serverWorld.getBlockState(feet);
            if (!feetState.getFluidState().isIn(FluidTags.WATER) || isDangerousBlock(feet)) {
                return false;
            }
            BlockState above = serverWorld.getBlockState(landing);
            if (above.isSolidBlock(serverWorld, landing) || isDangerousBlock(landing)
                    || (!above.isAir() && !above.getFluidState().isIn(FluidTags.WATER))) {
                return false;
            }
        } else {
            if (!serverWorld.getBlockState(feet).isAir()
                    || !isClearStandingSpace(serverWorld, landing)
                    || !serverWorld.getBlockState(feet.down()).isSolidBlock(serverWorld, feet.down())
                    || hasLavaNeighbor(serverWorld, landing)) {
                return false;
            }
        }
        ItemStack block = takeBuildingBlock();
        if (block == null) {
            return false;
        }
        if (!(block.getItem() instanceof BlockItem blockItem)) {
            addOrDrop(block);
            return false;
        }
        BlockState placed = blockItem.getBlock().getDefaultState();
        if (!placed.isSolidBlock(serverWorld, feet)) {
            addOrDrop(block);
            return false;
        }
        beginPhysicalAction(water ? PhysicalAction.PILLAR_WATER : PhysicalAction.PILLAR, placed);
        physicalActionAnchor = feet.toImmutable();
        setVelocity(0.0, water ? 0.18 : 0.42, 0.0);
        return true;
    }

    /** Makes a real jump in a horizontal direction; used to re-route when cornered. */
    public void jumpToward(Vec3d direction) {
        if (getWorld().isClient) {
            return;
        }
        Vec3d flat = new Vec3d(direction.x, 0.0, direction.z);
        if (flat.lengthSquared() < 1.0E-4) {
            return;
        }
        flat = flat.normalize();
        setYaw((float) (MathHelper.atan2(-flat.x, flat.z) * 180.0 / Math.PI));
        setVelocity(flat.x * 0.3, 0.42, flat.z * 0.3);
    }

    public boolean isPerformingPhysicalAction() {
        return physicalAction != PhysicalAction.NONE;
    }

    private void beginPhysicalAction(PhysicalAction action, @Nullable BlockState block) {
        physicalAction = action;
        physicalActionTicks = 0;
        physicalActionPlaced = false;
        physicalActionAnchor = null;
        physicalActionBlock = block;
        physicalActionTarget = null;
        physicalActionStartY = getY();
        getNavigation().stop();
    }

    private void faceDirection(Direction direction) {
        setYaw(yawFor(direction));
        setPitch(15.0F);
    }

    /**
     * Advances the current jump/pillar/bridge. Jump-and-place waits until the
     * feet clear the block top, then puts a real block below and lets gravity
     * settle the companion on top of it.
     */
    private void tickPhysicalAction() {
        if (physicalActionCooldown > 0) {
            physicalActionCooldown--;
        }
        if (physicalAction == PhysicalAction.NONE) {
            return;
        }
        physicalActionTicks++;
        if (physicalActionTicks > 70) {
            finishPhysicalAction(false);
            return;
        }
        switch (physicalAction) {
            case PILLAR, PILLAR_WATER -> {
                if (!(getWorld() instanceof ServerWorld serverWorld)) {
                    finishPhysicalAction(false);
                    return;
                }
                if (!physicalActionPlaced) {
                    if (physicalAction == PhysicalAction.PILLAR_WATER && isTouchingWater()) {
                        setVelocity(getVelocity().add(0.0, 0.045, 0.0));
                    }
                    if (getY() >= physicalActionStartY + 1.0
                            && physicalActionAnchor != null && physicalActionBlock != null) {
                        BlockState current = serverWorld.getBlockState(physicalActionAnchor);
                        if (current.isAir() || current.getFluidState().isIn(FluidTags.WATER)) {
                            serverWorld.setBlockState(physicalActionAnchor,
                                    physicalActionBlock, Block.NOTIFY_ALL);
                            serverWorld.playSound(null, physicalActionAnchor.getX() + 0.5,
                                    physicalActionAnchor.getY() + 0.5,
                                    physicalActionAnchor.getZ() + 0.5,
                                    physicalActionBlock.getSoundGroup().getPlaceSound(),
                                    SoundCategory.BLOCKS, 0.8F,
                                    0.9F + random.nextFloat() * 0.2F);
                            swingHand(Hand.MAIN_HAND, true);
                            scaffoldBlocks.add(physicalActionAnchor.toImmutable());
                            physicalActionPlaced = true;
                            physicalActionAnchor = null;
                            physicalActionBlock = null;
                        } else {
                            finishPhysicalAction(false);
                        }
                    } else if (physicalActionTicks > 12 && isOnGround()) {
                        // The jump was interrupted; do not keep the reserved block.
                        finishPhysicalAction(false);
                    }
                } else if (isOnGround()) {
                    finishPhysicalAction(true);
                }
            }
            case STEP_UP, BRIDGE, DESCEND, HOP -> {
                if (physicalAction == PhysicalAction.HOP && isTouchingWater()) {
                    double targetY = physicalActionTarget != null ? physicalActionTarget.y : getY() + 1.0;
                    if (getY() < targetY + 0.12) {
                        // Swimming out of a pool: keep pushing up until the feet
                        // clear the bank height so water drag cannot pull it back.
                        Vec3d v = getVelocity();
                        setVelocity(v.x, Math.max(v.y + 0.06, 0.24), v.z);
                    }
                } else if (physicalAction == PhysicalAction.STEP_UP && physicalActionTarget != null
                        && physicalActionTicks <= 10 && getY() < physicalActionTarget.y + 0.08) {
                    Vec3d v = getVelocity();
                    setVelocity(v.x, Math.max(v.y, 0.30), v.z);
                }
                // Steer toward the target block every tick. A single impulse
                // dies against a ledge face before the feet clear the top, and
                // a too-strong one overshoots onto the neighbouring block.
                double distance = Double.MAX_VALUE;
                if (physicalActionTarget != null && physicalActionTicks <= 30) {
                    Vec3d delta = physicalActionTarget.subtract(getPos());
                    delta = new Vec3d(delta.x, 0.0, delta.z);
                    distance = delta.length();
                    Vec3d velocity = getVelocity();
                    if (distance > 0.12) {
                        double speed = MathHelper.clamp(distance * 0.4, 0.05, 0.22);
                        setVelocity(delta.x / distance * speed, velocity.y,
                                delta.z / distance * speed);
                    } else {
                        setVelocity(0.0, velocity.y, 0.0);
                    }
                }
                boolean arrived = physicalActionTarget == null || (distance <= 0.35
                        && (physicalAction != PhysicalAction.DESCEND
                        || Math.abs(getY() - physicalActionTarget.y) <= 0.3));
                if (physicalActionTicks > 4 && isOnGround() && arrived) {
                    finishPhysicalAction(true);
                } else if (physicalActionTicks > 50) {
                    finishPhysicalAction(false);
                }
            }
            default -> finishPhysicalAction(true);
        }
    }

    private void finishPhysicalAction(boolean success) {
        if (!success && physicalActionBlock != null) {
            addOrDrop(new ItemStack(physicalActionBlock.getBlock()));
        }
        physicalAction = PhysicalAction.NONE;
        physicalActionTicks = 0;
        physicalActionCooldown = success ? 3 : 10;
        physicalActionAnchor = null;
        physicalActionBlock = null;
        physicalActionTarget = null;
        physicalActionPlaced = false;
    }

    /** Scaffolding blocks placed while towering, highest first for safe removal. */
    public List<BlockPos> scaffoldBlocksDescending() {
        List<BlockPos> blocks = new ArrayList<>(scaffoldBlocks);
        blocks.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
        return blocks;
    }

    public void forgetScaffold(BlockPos pos) {
        scaffoldBlocks.remove(pos);
    }

    public boolean hasScaffold() {
        return !scaffoldBlocks.isEmpty();
    }

    private void placeTraversalBlock(ServerWorld world, BlockPos pos, BlockState state) {
        world.setBlockState(pos, state, Block.NOTIFY_ALL);
        world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                state.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.8F,
                0.9F + random.nextFloat() * 0.2F);
        swingHand(Hand.MAIN_HAND, true);
    }

    /**
     * Feet position on the top of the dry bank in this direction, when one is
     * within jumping or pillaring reach. Water columns are skipped so the
     * result is always a place the companion can stand.
     */
    @Nullable
    public BlockPos bankLanding(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return null;
        }
        int feet = getBlockY();
        // A shallow pool often has one column of water between the swimmer and
        // the shore, so look up to three columns out. The nearest landing wins
        // and the water escape swims to it before hopping.
        for (int distance = 1; distance <= 3; distance++) {
            BlockPos column = getBlockPos().offset(direction, distance);
            for (int y = feet + 4; y >= feet - 2; y--) {
                BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
                BlockState state = serverWorld.getBlockState(pos);
                if (!state.isSolidBlock(serverWorld, pos) || !state.getFluidState().isEmpty()) {
                    continue;
                }
                BlockPos landing = pos.up();
                if (landing.getY() <= feet || landing.getY() > feet + 4) {
                    break;
                }
                if (!serverWorld.getBlockState(landing).isAir()
                        || !serverWorld.getBlockState(landing.up()).isAir()) {
                    break;
                }
                return landing;
            }
        }
        return null;
    }

    /** Physically jumps onto a bank top found by {@link #bankLanding(Direction)}. */
    public boolean hopOntoBank(BlockPos landing) {
        if (getWorld().isClient || isPerformingPhysicalAction()
                || !(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockPos below = landing.down();
        if (!serverWorld.getBlockState(below).isSolidBlock(serverWorld, below)
                || !isClearStandingSpace(serverWorld, landing)) {
            return false;
        }
        Vec3d toward = Vec3d.ofBottomCenter(landing).subtract(getPos());
        toward = new Vec3d(toward.x, 0.0, toward.z);
        if (toward.lengthSquared() < 1.0E-4) {
            return false;
        }
        toward = toward.normalize();
        beginPhysicalAction(PhysicalAction.HOP, null);
        physicalActionTarget = Vec3d.ofBottomCenter(landing);
        setYaw((float) (MathHelper.atan2(-toward.x, toward.z) * 180.0 / Math.PI));
        boolean swimming = isTouchingWater();
        setVelocity(toward.x * (swimming ? 0.32 : 0.26), 0.42, toward.z * (swimming ? 0.32 : 0.26));
        return true;
    }

    /**
     * A player bobbing at the surface can climb a bank whose top is roughly at
     * the water level, or one block above it. Higher banks need placed blocks.
     */
    public boolean canHopOntoBank(BlockPos landing) {
        if (getWorld().isClient || !(getWorld() instanceof ServerWorld serverWorld)
                || !isTouchingWater() || landing == null) {
            return false;
        }
        BlockPos feet = getBlockPos();
        int surfaceTop = feet.getY();
        int y = feet.getY();
        while (y < feet.getY() + 5
                && serverWorld.getFluidState(new BlockPos(feet.getX(), y, feet.getZ()))
                .isIn(FluidTags.WATER)) {
            surfaceTop = y + 1;
            y++;
        }
        return landing.getY() <= Math.max(surfaceTop + 1, feet.getY() + 1);
    }

    /**
     * Digs one 2-high staircase step forward and down, collecting the drops.
     * Mining is timed by the tool like any vanilla break, and the companion
     * walks into the carved step so gravity lowers it by one block.
     */
    public boolean digStaircaseStep(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)
                || isPerformingPhysicalAction() || !isOnGround()) {
            return false;
        }
        BlockPos next = getBlockPos().offset(direction).down();
        if (!withinWorkArea(next)) { return false; }
        BlockPos head = next.up();
        // The companion's own body still occupies the block above its feet, so
        // walking into the carved step needs this third block clear too. Once
        // it has dropped in, exactly two blocks of headroom remain.
        BlockPos clearance = head.up();
        if (next.getY() <= serverWorld.getBottomY() + 2) {
            return false;
        }
        BlockState floor = serverWorld.getBlockState(next.down());
        if (floor.isAir() || !floor.getFluidState().isEmpty()
                || isDangerousBlock(next.down()) || isDangerousBlock(next)
                || isDangerousBlock(head) || isDangerousBlock(clearance)
                || hasLavaNeighbor(serverWorld, next)) {
            return false;
        }
        if (!shouldMineForTunnel(serverWorld, next) || !shouldMineForTunnel(serverWorld, head)
                || !shouldMineForTunnel(serverWorld, clearance)) {
            return false;
        }
        PathMineResult cleared = mineColumn(serverWorld, next, head);
        if (cleared == PathMineResult.CLEARED && !serverWorld.getBlockState(clearance).isAir()) {
            cleared = mineBlockAt(serverWorld, clearance);
        }
        if (cleared != PathMineResult.CLEARED) {
            // A timed break is accepted work, not a blocked route. Callers must
            // keep this direction until the current block has finished.
            return cleared == PathMineResult.MINING;
        }
        beginPhysicalAction(PhysicalAction.DESCEND, null);
        physicalActionTarget = Vec3d.ofBottomCenter(next);
        faceDirection(direction);
        setVelocity(direction.getOffsetX() * 0.22, 0.0, direction.getOffsetZ() * 0.22);
        return true;
    }

    /**
     * Digs one 2-high staircase step forward and UP, collecting the drops,
     * so the companion can climb out of deep mines when returning to the surface.
     */
    public boolean digStaircaseUpStep(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)
                || isPerformingPhysicalAction() || !isOnGround()) {
            return false;
        }
        BlockPos overhead = getBlockPos().up(2);
        BlockPos step = getBlockPos().offset(direction);
        BlockPos next = step.up();
        BlockPos head = next.up();
        if (!withinWorkArea(next) || head.getY() >= serverWorld.getHeight() - 1) {
            return false;
        }
        if (isDangerousBlock(overhead) || isDangerousBlock(step)
                || isDangerousBlock(next) || isDangerousBlock(head)
                || hasLavaNeighbor(serverWorld, next) || hasLavaNeighbor(serverWorld, head)) {
            return false;
        }
        if (!serverWorld.getBlockState(overhead).isAir()) {
            if (!shouldMineForTunnel(serverWorld, overhead)) {
                return false;
            }
            PathMineResult overRes = mineBlockAt(serverWorld, overhead);
            if (overRes != PathMineResult.CLEARED) {
                return overRes == PathMineResult.MINING;
            }
        }
        if (!shouldMineForTunnel(serverWorld, next) || !shouldMineForTunnel(serverWorld, head)) {
            return false;
        }
        PathMineResult cleared = mineColumn(serverWorld, next, head);
        if (cleared != PathMineResult.CLEARED) {
            return cleared == PathMineResult.MINING;
        }
        BlockState stepState = serverWorld.getBlockState(step);
        if (stepState.isAir() || !stepState.isSolidBlock(serverWorld, step)) {
            if (!ensureBuildingBlocks(1)) {
                return false;
            }
            ItemStack block = takeBuildingBlock();
            if (block == null || !(block.getItem() instanceof BlockItem blockItem)) {
                if (block != null) {
                    addOrDrop(block);
                }
                return false;
            }
            BlockState placed = blockItem.getBlock().getDefaultState();
            placeTraversalBlock(serverWorld, step, placed);
        }
        return stepUpAhead(direction);
    }

    /**
     * Digs one 2-high horizontal tunnel step at the current feet level. This is
     * how a player branch-mines at a chosen Y instead of sinking further.
     */
    public boolean digTunnelStep(Direction direction) {
        if (getWorld().isClient || direction.getAxis().isVertical()
                || !(getWorld() instanceof ServerWorld serverWorld)
                || isPerformingPhysicalAction()) {
            return false;
        }
        BlockPos next = getBlockPos().offset(direction);
        if (!withinWorkArea(next)) { return false; }
        BlockPos head = next.up();
        BlockState floor = serverWorld.getBlockState(next.down());
        if (floor.isAir() || !floor.getFluidState().isEmpty()
                || isDangerousBlock(next.down()) || isDangerousBlock(next)
                || isDangerousBlock(head) || hasLavaNeighbor(serverWorld, next)) {
            return false;
        }
        if (!shouldMineForTunnel(serverWorld, next) || !shouldMineForTunnel(serverWorld, head)) {
            return false;
        }
        PathMineResult cleared = mineColumn(serverWorld, next, head);
        if (cleared != PathMineResult.CLEARED) {
            return cleared == PathMineResult.MINING;
        }
        beginPhysicalAction(PhysicalAction.BRIDGE, null);
        physicalActionTarget = Vec3d.ofBottomCenter(next);
        faceDirection(direction);
        setVelocity(direction.getOffsetX() * 0.2, 0.0, direction.getOffsetZ() * 0.2);
        return true;
    }

    /** A tunnel block must be breakable, never fluid or a block entity. */
    private boolean shouldMineForTunnel(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        return state.getHardness(world, pos) >= 0 && state.getFluidState().isEmpty()
                && world.getBlockEntity(pos) == null
                && canPrepareToolFor(state);
    }

    /** Mines feet first, then head, keeping each block's progress independently. */
    private PathMineResult mineColumn(ServerWorld world, BlockPos feet, BlockPos head) {
        if (!world.getBlockState(feet).isAir()) {
            PathMineResult result = mineBlockAt(world, feet);
            if (result != PathMineResult.CLEARED) {
                return result;
            }
        }
        if (!world.getBlockState(head).isAir()) {
            return mineBlockAt(world, head);
        }
        return PathMineResult.CLEARED;
    }

    private boolean breakForDig(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        if (state.getHardness(world, pos) < 0 || !state.getFluidState().isEmpty()
                || hasLavaNeighbor(world, pos)) {
            return false;
        }
        playMiningEffects(pos, state);
        swingHand(Hand.MAIN_HAND, true);
        return harvestBlock(pos);
    }

    public void playMiningEffects(BlockPos pos, BlockState state) {
        if (!(getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        Vec3d center = Vec3d.ofCenter(pos);
        serverWorld.playSound(null, center.x, center.y, center.z,
                state.getSoundGroup().getHitSound(), SoundCategory.BLOCKS, 0.55F,
                0.8F + random.nextFloat() * 0.2F);
        serverWorld.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, state),
                center.x, center.y, center.z, 5, 0.25, 0.25, 0.25, 0.01);
    }

    private static float yawFor(Direction direction) {
        return switch (direction) {
            case SOUTH -> 0.0F;
            case WEST -> 90.0F;
            case NORTH -> 180.0F;
            case EAST -> -90.0F;
            default -> 0.0F;
        };
    }

    // ------------------------------------------------------------------
    // Automatic gear upgrades: sword, tools and armor
    // ------------------------------------------------------------------

    /**
     * Best material tier the pack can currently craft, based on raw materials
     * in the inventory: wood -> 0, cobble -> 1, iron -> 2, diamond -> 3.
     */
    public int craftableGearTier() {
        if (countMatching(stack -> stack.isOf(Items.DIAMOND)) >= 2) { return 3; }
        if (countMatching(stack -> stack.isOf(Items.IRON_INGOT)) + countItem(Items.RAW_IRON) >= 2) { return 2; }
        if (countMatching(stack -> stack.isOf(Items.COBBLESTONE)
                || stack.isOf(Items.COBBLED_DEEPSLATE) || stack.isOf(Items.BLACKSTONE)) >= 2) { return 1; }
        if (countMatching(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)) >= 2) { return 0; }
        return -1;
    }

    /** Strongest sword tier in hand or pack, -1 when none. */
    public int bestSwordTier() {
        int best = swordTier(getMainHandStack());
        for (int slot = 0; slot < inventory.size(); slot++) {
            best = Math.max(best, swordTier(inventory.getStack(slot)));
        }
        return best;
    }

    /**
     * Upgrades the held sword when the pack can craft a strictly better one.
     * Returns the crafted sword, or an empty stack when nothing improved.
     */
    public ItemStack upgradeSword() {
        int have = bestSwordTier();
        int craftable = craftableGearTier();
        if (craftable < 0 || craftable <= have) { return ItemStack.EMPTY; }
        ensureCraftingTable();
        for (int tier = craftable; tier > have; tier--) {
            if (craftSword(tier)) { return getMainHandStack(); }
        }
        return ItemStack.EMPTY;
    }

    /**
     * Upgrades the pickaxe in hand or pack when better materials allow it.
     * Returns the crafted pickaxe, or an empty stack when nothing improved.
     */
    public ItemStack upgradePickaxe() {
        int have = Math.max(getToolTier(ToolKind.PICKAXE), packToolTier(ToolKind.PICKAXE));
        int craftable = craftableGearTier();
        if (craftable < 0 || craftable <= have) { return ItemStack.EMPTY; }
        ensureCraftingTable();
        for (int tier = craftable; tier > have; tier--) {
            if (craftTool(ToolKind.PICKAXE, tier)) {
                return getMainHandStack();
            }
        }
        return ItemStack.EMPTY;
    }

    /** Highest tier of a tool kind anywhere in the pack (hand not included). */
    private int packToolTier(ToolKind kind) {
        int best = -1;
        for (int slot = 0; slot < inventory.size(); slot++) {
            best = Math.max(best, toolTier(inventory.getStack(slot), kind));
        }
        return best;
    }

    /**
     * Crafts the best armor piece for the given slot that the pack materials
     * allow, when it beats what is already worn. Returns the crafted piece.
     */
    public ItemStack upgradeArmorPiece(EquipmentSlot slot) {
        ItemStack worn = getEquippedStack(slot);
        int wornScore = armorScore(worn, slot);
        Item[][] sets = {
                {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS},
                {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS},
                {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS},
                {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}
        };
        int index = switch (slot) {
            case HEAD -> 0; case CHEST -> 1; case LEGS -> 2; default -> 3;
        };
        for (int tier = sets.length - 1; tier >= 0; tier--) {
            ItemStack candidate = new ItemStack(sets[tier][index]);
            if (armorScore(candidate, slot) <= wornScore) { continue; }
            if (crafting().craft(candidate.getItem())) {
                equipBestArmor();
                return getEquippedStack(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    /** Periodic auto-upgrade pass; throttled to once every 30 seconds. */
    public void tickGearUpgrades() {
        if (!(getWorld() instanceof ServerWorld) || getOwner() == null) { return; }
        long now = getWorld().getTime();
        if (now - lastGearUpgrade < 600) { return; }
        lastGearUpgrade = now;
        ItemStack sword = upgradeSword();
        if (!sword.isEmpty()) { CompanionDialogue.gearCrafted(this, sword); }
        ItemStack pickaxe = upgradePickaxe();
        if (!pickaxe.isEmpty() && getWorkMode().isMining()) { CompanionDialogue.gearCrafted(this, pickaxe); }
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = upgradeArmorPiece(slot);
            if (!piece.isEmpty()) { CompanionDialogue.gearCrafted(this, piece); }
        }
        equipBestArmor();
    }

    private long lastGearUpgrade;

    // ------------------------------------------------------------------
    // Working: block harvesting shared by mine/chop/farm/forage goals
    // ------------------------------------------------------------------

    public boolean harvestBlock(BlockPos pos) {
        if (!withinWorkArea(pos)) { return false; }
        if (!(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockState state = serverWorld.getBlockState(pos);
        if (state.isAir() || state.getHardness(serverWorld, pos) < 0) {
            return false;
        }
        if (!prepareToolFor(state) || !canHarvest(state)) {
            // Remember the block so work goals stop retrying it every tick:
            // this is what makes an NPC stand still while swinging forever.
            markUnbreakable(pos);
            return false;
        }
        boolean matureCrop = state.getBlock() instanceof CropBlock crop && crop.isMature(state);
        ItemStack tool = getMainHandStack();
        List<ItemStack> drops = Block.getDroppedStacks(state, serverWorld, pos,
                serverWorld.getBlockEntity(pos), this, tool);
        if (!tool.isEmpty() && tool.isDamageable()) {
            tool.damage(1, this, EquipmentSlot.MAINHAND);
        }
        serverWorld.breakBlock(pos, false, this);
        workProgressVersion++;
        for (ItemStack drop : drops) {
            recordGathered(drop);
            ItemStack remainder = inventory.addStack(drop);
            if (!remainder.isEmpty()) {
                dropStack(remainder);
            }
        }
        if (matureCrop && task != CompanionTask.RANCH && hasSeedFor(state.getBlock())) {
            serverWorld.setBlockState(pos, state.getBlock().getDefaultState(), Block.NOTIFY_ALL);
            consumeSeed(state.getBlock());
        }
        return true;
    }

    public static boolean isMatureCrop(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMature(state);
    }

    /** Plants the first seed found in the inventory on an empty farmland block. */
    public boolean plantCrop(BlockPos farmland) {
        if (!withinWorkArea(farmland)) { return false; }
        if (!(getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        if (!serverWorld.getBlockState(farmland).isOf(Blocks.FARMLAND)
                || !serverWorld.getBlockState(farmland.up()).isAir()) {
            return false;
        }
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            Block crop = cropForSeed(stack);
            if (crop == null) {
                continue;
            }
            stack.decrement(1);
            if (stack.isEmpty()) {
                inventory.setStack(slot, ItemStack.EMPTY);
            }
            inventory.markDirty();
            serverWorld.setBlockState(farmland.up(), crop.getDefaultState(), Block.NOTIFY_ALL);
            return true;
        }
        return false;
    }

    @Nullable
    private static Block cropForSeed(ItemStack stack) {
        if (stack.isOf(Items.WHEAT_SEEDS)) {
            return Blocks.WHEAT;
        }
        if (stack.isOf(Items.CARROT)) {
            return Blocks.CARROTS;
        }
        if (stack.isOf(Items.POTATO)) {
            return Blocks.POTATOES;
        }
        if (stack.isOf(Items.BEETROOT_SEEDS)) {
            return Blocks.BEETROOTS;
        }
        return null;
    }

    /** Whether any inventory slot holds a plantable seed. */
    public boolean hasAnySeed() {
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (cropForSeed(inventory.getStack(slot)) != null) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasLavaNeighbor(World world, BlockPos pos) {
        return world.getBlockState(pos.up()).isOf(Blocks.LAVA)
                || world.getBlockState(pos.down()).isOf(Blocks.LAVA)
                || world.getBlockState(pos.north()).isOf(Blocks.LAVA)
                || world.getBlockState(pos.south()).isOf(Blocks.LAVA)
                || world.getBlockState(pos.east()).isOf(Blocks.LAVA)
                || world.getBlockState(pos.west()).isOf(Blocks.LAVA);
    }

    // ------------------------------------------------------------------
    // Tick logic: hunger, regeneration, safe teleport and hazard checks
    // ------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient) {
            serverTick();
        }
    }

    private void serverTick() {
        ensureVisibleName();
        LivingEntity currentTarget = getTarget();
        if (currentTarget != null && (!currentTarget.isAlive() || currentTarget.isRemoved())) {
            // Also covers allies that were pointed at a threat by another companion.
            setTarget(null);
            refreshState();
        }
        if (--hungerTimer <= 0) {
            hungerTimer = isNavigating() || getTarget() != null ? 240 : 400;
            if (getHunger() > 0) {
                setHunger(getHunger() - 1);
            }
        }
        if (getHunger() <= 0) {
            if (++starvationTimer >= 80) {
                starvationTimer = 0;
                damage(getWorld().getDamageSources().starve(), 1.0F);
            }
        } else {
            starvationTimer = 0;
        }
        if (getHunger() >= 18 && getHealth() < getMaxHealth()) {
            // A resting, well-fed companion recovers notably faster while it has
            // broken off a fight and is catching its breath.
            int interval = fleeing ? 25 : 100;
            if (++regenerationTimer >= interval) {
                regenerationTimer = 0;
                heal(1.0F);
            }
        } else {
            regenerationTimer = 0;
        }
        if (hazardCooldown > 0) {
            hazardCooldown--;
        }
        if (gearChatCooldown > 0) {
            gearChatCooldown--;
        }
        if (proactiveCooldown > 0) {
            proactiveCooldown--;
        }
        if (fleeChatCooldown > 0) {
            fleeChatCooldown--;
        }
        if (shieldBlockCooldown > 0) {
            shieldBlockCooldown--;
        }
        if (--proactiveCheck <= 0) {
            proactiveCheck = 100;
            CompanionConversation.maybeProactive(this);
        }
        if (--gearCheckTimer <= 0) {
            gearCheckTimer = 40;
            equipBestArmor();
            equipShieldIfAvailable();
            crafting.ensureArmor();
            tickGearUpgrades();
            CompanionMode mode = getMode();
            boolean inCombat = getTarget() != null && getTarget().isAlive();
            if (mode == CompanionMode.FIGHT) {
                ensureSword();
            } else if (inCombat) {
                equipBestWeapon();
            } else {
                prepareModeTool(getWorkMode());
            }
        }
        tickPvp();
        keepHeadAboveWater();
        tickPhysicalAction();
        if (getMode() == CompanionMode.AUTO) { autonomy.tick(); }
        if (getMode().follows() && --teleportCooldown <= 0) {
            teleportCooldown = 200;
            PlayerEntity owner = getOwner();
            if (owner != null && squaredDistanceTo(owner) > 40.0 * 40.0
                    && !isPerformingPhysicalAction()) {
                // Walk home on foot instead of snapping there. The follow and
                // traverse goals keep working on any obstacle in the way.
                getNavigation().startMovingTo(owner, 1.2);
            }
        }
        if (getMode().follows() && --stuckCheckTimer <= 0) {
            stuckCheckTimer = 40;
            boolean moved = squaredDistanceTo(lastStuckCheck) > 4.0;
            lastStuckCheck = getPos();
            PlayerEntity owner = getOwner();
            if (!moved && isNavigating() && owner != null && squaredDistanceTo(owner) > 16.0) {
                stuckTimer += 40;
                if (stuckTimer >= 120 && !isPerformingPhysicalAction()) {
                    stuckTimer = 0;
                    getNavigation().recalculatePath();
                    // A player cornered against a step simply jumps onto it.
                    Direction facing = getHorizontalFacing();
                    if (canStepUpAhead(facing)) {
                        stepUpAhead(facing);
                    }
                }
            } else {
                stuckTimer = 0;
            }
        }
        // Work modes have no owner leash: apply the same watchdog while digging,
        // chopping or crafting gear so a blocked path never means standing still.
        if (!getMode().follows() && !isSleeping() && !sitting && !isPerformingPhysicalAction()
                && --workStuckTimer <= 0) {
            workStuckTimer = 60;
            boolean workMoved = squaredDistanceTo(lastWorkCheck) > 1.0;
            lastWorkCheck = getPos();
            if (!workMoved && (isNavigating() || hasTask()) && getWorkMode().isWorkMode()
                    && getHazardCooldown() <= 0 && !isEating()) {
                workStuck += 60;
                if (workStuck >= 120) {
                    workStuck = 0;
                    getNavigation().recalculatePath();
                    Direction facing = getHorizontalFacing();
                    if (canStepUpAhead(facing)) {
                        stepUpAhead(facing);
                    } else if (isBlockAhead(facing)) {
                        // Clear the single block pinning the NPC in place.
                        mineWorkBlock(getBlockPos().offset(facing));
                    }
                }
            } else {
                workStuck = 0;
            }
        }
        setSprinting(!sitting && !isSleeping() && !isTouchingWater()
                && (isNavigating() || pvpEnabled || fleeing));
        refreshState();
    }

    /** Friendly sparring: chases the owner, hits for one point and stops at low health. */
    private void tickPvp() {
        if (!pvpEnabled || getWorld().isClient) {
            return;
        }
        if (getTarget() == this) {
            setTarget(null);
        }
        PlayerEntity owner = getOwner();
        if (owner == null || !owner.isAlive() || owner.isRemoved()
                || owner.getHealth() <= 6.0F || getHealth() <= 6.0F) {
            pvpEnabled = false;
            setTarget(null);
            getNavigation().stop();
            if (owner != null && owner.isAlive()) {
                CompanionDialogue.say(this, "You win! Let us stop the spar.");
            }
            return;
        }
        if (squaredDistanceTo(owner) > 9.0) {
            if (--pvpRepath <= 0) {
                pvpRepath = 10;
                getLookControl().lookAt(owner, 30.0F, 30.0F);
                getNavigation().startMovingTo(owner, 1.25);
            }
            return;
        }
        getNavigation().stop();
        getLookControl().lookAt(owner, 30.0F, 30.0F);
        if (--pvpCooldown <= 0) {
            pvpCooldown = 25;
            tryAttack(owner);
        }
    }

    /**
     * Gentle buoyancy even when no swim goal is active (STAY in a pond, for
     * example) so a companion never quietly drowns on the spot.
     */
    private void keepHeadAboveWater() {
        if (!isTouchingWater() || !isSubmergedInWater()) {
            return;
        }
        if (getAir() < 60) {
            setVelocity(getVelocity().add(0.0, 0.05, 0.0));
        }
        if (getAir() <= 10) {
            PlayerEntity owner = getOwner();
            if (owner != null && !owner.isSubmergedInWater()) {
                // Swim toward the nearest bank instead of instantly relocating.
                Vec3d toward = owner.getPos().subtract(getPos());
                toward = new Vec3d(toward.x, 0.0, toward.z);
                if (toward.lengthSquared() > 1.0E-4) {
                    toward = toward.normalize();
                    setVelocity(getVelocity().add(toward.x * 0.03, 0.06, toward.z * 0.03));
                }
            }
        }
    }

    /** Stops navigation when the next step would walk off a cliff or into lava/fire. */
    @Override
    public void tickMovement() {
        if (!getWorld().isClient && isNavigating() && hazardAhead()) {
            getNavigation().stop();
            hazardCooldown = 30;
            setVelocity(getVelocity().multiply(0.1, 1.0, 0.1));
        } else if (!getWorld().isClient && horizontalCollision && isOnGround()
                && isNavigating() && !isPerformingPhysicalAction()) {
            Direction facing = getHorizontalFacing();
            if (!tryOpenWoodenDoorAhead(facing) && canStepUpAhead(facing)) {
                getJumpControl().setActive();
            }
        }
        if (!getWorld().isClient && getMode() == CompanionMode.AUTO
                && !withinWorkArea(BlockPos.ofFloored(getPos().add(getVelocity())))) {
            getNavigation().stop();
            Vec3d back = Vec3d.ofBottomCenter(autonomy.anchor()).subtract(getPos());
            Vec3d flat = new Vec3d(back.x, 0, back.z).normalize().multiply(0.2);
            setVelocity(flat.x, getVelocity().y, flat.z);
        }
        super.tickMovement();
    }

    private boolean hazardAhead() {
        Vec3d velocity = getVelocity();
        double dx = velocity.x;
        double dz = velocity.z;
        if (dx * dx + dz * dz < 0.001) {
            float radians = getYaw() * MathHelper.RADIANS_PER_DEGREE;
            dx = -MathHelper.sin(radians);
            dz = MathHelper.cos(radians);
        }
        BlockPos front = BlockPos.ofFloored(getX() + dx * 1.5, getY() + 0.1, getZ() + dz * 1.5);
        if (isDangerousBlock(front) || isDangerousBlock(front.down())
                || isDangerousBlock(front.up())) {
            return true;
        }
        if (!isOnGround()) {
            return false;
        }
        for (int drop = 1; drop <= 3; drop++) {
            BlockPos below = front.down(drop);
            if (isDangerousBlock(below)) {
                return true;
            }
            if (!getWorld().getBlockState(below).isAir()) {
                return false;
            }
        }
        return true;
    }

    /** Opens a closed wooden door directly ahead when walking into it. */
    private boolean tryOpenWoodenDoorAhead(Direction facing) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        BlockPos front = getBlockPos().offset(facing);
        BlockState state = world.getBlockState(front);
        if (state.getBlock() instanceof DoorBlock && !state.isOf(Blocks.IRON_DOOR)
                && !state.get(DoorBlock.OPEN)) {
            world.setBlockState(front, state.with(DoorBlock.OPEN, true), Block.NOTIFY_ALL);
            world.playSound(null, front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5,
                    SoundEvents.BLOCK_WOODEN_DOOR_OPEN, SoundCategory.BLOCKS, 0.7F,
                    0.9F + random.nextFloat() * 0.2F);
            swingHand(Hand.MAIN_HAND, true);
            return true;
        }
        return false;
    }

    private boolean isDangerousBlock(BlockPos pos) {
        BlockState state = getWorld().getBlockState(pos);
        return state.isOf(Blocks.LAVA) || state.isOf(Blocks.FIRE)
                || state.isOf(Blocks.SOUL_FIRE) || state.isOf(Blocks.MAGMA_BLOCK)
                || state.isOf(Blocks.CAMPFIRE) || state.isOf(Blocks.SOUL_CAMPFIRE)
                || state.isOf(Blocks.CACTUS) || state.isOf(Blocks.SWEET_BERRY_BUSH)
                || state.isOf(Blocks.WITHER_ROSE) || state.isOf(Blocks.POWDER_SNOW);
    }

    public void teleportNearOwner() {
        PlayerEntity owner = getOwner();
        if (owner == null || !(getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        BlockPos base = owner.getBlockPos();
        boolean ownerInWater = owner.isTouchingWater() || owner.isSubmergedInWater()
                || serverWorld.getBlockState(base).isOf(Blocks.WATER);
        if (ownerInWater) {
            // The owner is swimming: surface next to them instead of on the shore.
            for (int attempt = 0; attempt < 32; attempt++) {
                BlockPos candidate = randomCandidate(base);
                if (isSafeWaterSpot(serverWorld, candidate)) {
                    teleportToSafeSpot(serverWorld, candidate);
                    return;
                }
            }
        }
        for (int attempt = 0; attempt < 24; attempt++) {
            BlockPos candidate = randomCandidate(base);
            if (isSafeStandingSpot(serverWorld, candidate)) {
                teleportToSafeSpot(serverWorld, candidate);
                return;
            }
        }
        if (ownerInWater) {
            for (int attempt = 0; attempt < 24; attempt++) {
                BlockPos candidate = randomCandidate(base);
                if (isSafeWaterSpot(serverWorld, candidate)) {
                    teleportToSafeSpot(serverWorld, candidate);
                    return;
                }
            }
        }
    }

    private BlockPos randomCandidate(BlockPos base) {
        int dx = random.nextInt(7) - 3;
        int dz = random.nextInt(7) - 3;
        int dy = random.nextInt(3) - 1;
        return base.add(dx, dy, dz);
    }

    private void teleportToSafeSpot(ServerWorld world, BlockPos pos) {
        world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        teleport(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                Set.<PositionFlag>of(), getYaw(), getPitch());
        getNavigation().stop();
    }

    private boolean isSafeStandingSpot(ServerWorld world, BlockPos pos) {
        BlockState floor = world.getBlockState(pos.down());
        if (floor.isAir() || !floor.isSolidBlock(world, pos.down())
                || !floor.getFluidState().isEmpty() || isDangerousBlock(pos.down())) {
            return false;
        }
        return world.getBlockState(pos).isAir() && world.getBlockState(pos.up()).isAir()
                && !isDangerousBlock(pos) && !isDangerousBlock(pos.up());
    }

    private boolean isSafeWaterSpot(ServerWorld world, BlockPos pos) {
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        if (feet.getFluidState().isIn(FluidTags.LAVA)
                || head.getFluidState().isIn(FluidTags.LAVA)) {
            return false;
        }
        boolean feetOk = feet.getFluidState().isIn(FluidTags.WATER);
        boolean headOk = head.isAir() || head.getFluidState().isIn(FluidTags.WATER);
        return feetOk && headOk && world.getBlockState(pos.down()).getFluidState()
                .isIn(FluidTags.WATER);
    }

    // ------------------------------------------------------------------
    // Interaction, drops and persistence
    // ------------------------------------------------------------------

    /** Places one building block in front of the companion, like a player would. */
    public boolean placeBlockAhead() {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ItemStack stack = takeBuildingBlock();
        if (stack == null || !(stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        }
        Direction facing = getHorizontalFacing();
        for (int distance = 1; distance <= 2; distance++) {
            for (int up = 0; up <= 1; up++) {
                BlockPos pos = getBlockPos().offset(facing, distance).up(up);
                if (!world.getBlockState(pos).isAir()
                        || !world.getBlockState(pos).getFluidState().isEmpty()) {
                    continue;
                }
                BlockPos below = pos.down();
                BlockState support = world.getBlockState(below);
                if (support.isAir() || !support.isSolidBlock(world, below)
                        || !support.getFluidState().isEmpty()) {
                    continue;
                }
                BlockState placed = blockItem.getBlock().getDefaultState();
                if (!placed.isSolidBlock(world, pos)) {
                    continue;
                }
                world.setBlockState(pos, placed, Block.NOTIFY_ALL);
                world.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        placed.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.8F,
                        0.9F + random.nextFloat() * 0.2F);
                swingHand(Hand.MAIN_HAND, true);
                return true;
            }
        }
        addOrDrop(stack);
        return false;
    }

    /** Opens or closes the nearest wooden door within a few blocks. */
    public boolean toggleNearestDoor() {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        BlockPos origin = getBlockPos();
        BlockPos best = null;
        double bestDistance = 25.0;
        for (BlockPos pos : BlockPos.iterate(origin.add(-4, -2, -4), origin.add(4, 2, 4))) {
            BlockState state = world.getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock)) {
                continue;
            }
            double distance = squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        if (best == null) {
            return false;
        }
        BlockState state = world.getBlockState(best);
        boolean open = !state.get(DoorBlock.OPEN);
        world.setBlockState(best, state.with(DoorBlock.OPEN, open), Block.NOTIFY_ALL);
        world.playSound(null, best.getX() + 0.5, best.getY() + 0.5, best.getZ() + 0.5,
                open ? SoundEvents.BLOCK_WOODEN_DOOR_OPEN : SoundEvents.BLOCK_WOODEN_DOOR_CLOSE,
                SoundCategory.BLOCKS, 0.8F, 0.9F + random.nextFloat() * 0.2F);
        swingHand(Hand.MAIN_HAND, true);
        return true;
    }

    /** Nearest chest, barrel or furnace matching the supplied blocks. */
    @Nullable
    public BlockPos findNearestBlock(int radius, int vertical, Predicate<BlockState> predicate) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockPos origin = getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) radius * radius;
        for (BlockPos pos : BlockPos.iterate(origin.add(-radius, -vertical, -radius),
                origin.add(radius, vertical, radius))) {
            if (!withinWorkArea(pos) || isUnbreakable(pos) || !predicate.test(world.getBlockState(pos))) {
                continue;
            }
            double distance = squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    @Nullable
    public Inventory getInventoryAt(BlockPos pos) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof net.minecraft.block.ChestBlock chest) {
            return net.minecraft.block.ChestBlock.getInventory(chest, state, world, pos, false);
        }
        return blockEntity instanceof Inventory container ? container : null;
    }

    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND) {
            return ActionResult.PASS;
        }
        if (getWorld().isClient) {
            return ActionResult.SUCCESS;
        }
        if (ownerUuid == null) {
            setOwner(player);
        }
        if (!isOwner(player)) {
            player.sendMessage(Text.translatable("message.companion.not_owner"), true);
            return ActionResult.FAIL;
        }
        // Sneak + right-click hands the held stack straight to the companion.
        if (player.isSneaking()) {
            ItemStack held = player.getMainHandStack();
            if (held.isEmpty()) {
                player.sendMessage(Text.translatable("message.companion.empty_hand"), true);
                return ActionResult.FAIL;
            }
            int before = held.getCount();
            ItemStack remainder = addToInventory(held.copy());
            int given = before - remainder.getCount();
            if (given <= 0) {
                player.sendMessage(Text.translatable("message.companion.inventory_full"), true);
                return ActionResult.FAIL;
            }
            player.setStackInHand(Hand.MAIN_HAND, remainder);
            player.sendMessage(Text.translatable("message.companion.received",
                    CompanionDialogue.itemName(held.getItem())), true);
            return ActionResult.SUCCESS;
        }
        if (player instanceof ServerPlayerEntity serverPlayer) {
            Services.PLATFORM.sendToPlayer(serverPlayer, new OpenCompanionScreenPayload(getId()));
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public boolean damage(net.minecraft.entity.damage.DamageSource source, float amount) {
        if (source.getAttacker() == this) {
            return false;
        }
        if (!getWorld().isClient && isSleeping()) {
            wakeUp();
        }
        // Smart offhand shield blocking against incoming attacks and projectiles.
        if (!getWorld().isClient && amount > 0.0F && shieldBlockCooldown <= 0
                && getOffHandStack().isOf(Items.SHIELD) && source.getAttacker() != null
                && !source.isIn(net.minecraft.registry.tag.DamageTypeTags.BYPASSES_SHIELD)) {
            Vec3d srcPos = source.getPosition();
            boolean frontal = true;
            if (srcPos != null) {
                Vec3d look = getRotationVec(1.0F);
                Vec3d toSource = srcPos.subtract(getPos());
                Vec3d flatLook = new Vec3d(look.x, 0.0, look.z).normalize();
                Vec3d flatSource = new Vec3d(toSource.x, 0.0, toSource.z).normalize();
                frontal = flatLook.dotProduct(flatSource) > 0.1;
            }
            if (frontal) {
                shieldBlockCooldown = 15;
                amount *= 0.35F;
                ItemStack shield = getOffHandStack();
                if (shield.isDamageable()) {
                    shield.damage(1, this, EquipmentSlot.OFFHAND);
                }
                getWorld().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 0.8F,
                        0.9F + random.nextFloat() * 0.2F);
            }
        }
        if (pvpEnabled) {
            float maxAllowed = Math.max(0.0F, getHealth() - 6.0F);
            if (getHealth() - amount <= 6.0F) {
                pvpEnabled = false;
                setTarget(null);
                getNavigation().stop();
                PlayerEntity owner = getOwner();
                if (owner != null && owner.isAlive()) {
                    CompanionDialogue.say(this, "You win! Let us stop the spar.");
                }
            }
            if (maxAllowed <= 0.0F) {
                return false;
            }
            amount = Math.min(amount, maxAllowed);
        }
        return super.damage(source, amount);
    }

    @Override
    public boolean tryAttack(Entity target) {
        if (target == this) {
            setTarget(null);
            return false;
        }
        if (target == getOwner() && target instanceof PlayerEntity owner) {
            if (!pvpEnabled || owner.getHealth() <= 7.0F || getHealth() <= 6.0F) {
                pvpEnabled = false;
                return false;
            }
            boolean sparHit = owner.damage(getDamageSources().mobAttack(this), 1.0F);
            if (sparHit) {
                getWorld().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ENTITY_PLAYER_ATTACK_WEAK, SoundCategory.PLAYERS, 0.6F,
                        0.9F + random.nextFloat() * 0.2F);
                swingHand(Hand.MAIN_HAND);
            }
            return sparHit;
        }
        boolean hit = super.tryAttack(target);
        if (hit) {
            getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.PLAYERS, 0.6F, 0.9F + random.nextFloat() * 0.2F);
            swingHand(Hand.MAIN_HAND);
        }
        return hit;
    }

    @Override
    public void remove(RemovalReason reason) {
        clearActiveBobber();
        super.remove(reason);
    }

    @Override
    protected void dropInventory() {
        clearActiveBobber();
        super.dropInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty()) {
                dropStack(stack);
                inventory.setStack(slot, ItemStack.EMPTY);
            }
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("CompanionMode", getMode().ordinal());
        nbt.putInt("Hunger", getHunger());
        nbt.putInt("CompanionLanguage", getLanguage().ordinal());
        nbt.put("Inventory", inventory.toNbtList(getRegistryManager()));
        NbtList gathered = new NbtList();
        for (Item item : gatheredItems) {
            gathered.add(NbtString.of(Registries.ITEM.getId(item).toString()));
        }
        nbt.put("Gathered", gathered);
        if (homePos != null) {
            nbt.putInt("HomeX", homePos.getX());
            nbt.putInt("HomeY", homePos.getY());
            nbt.putInt("HomeZ", homePos.getZ());
        }
        if (craftingTablePos != null) {
            nbt.putInt("TableX", craftingTablePos.getX());
            nbt.putInt("TableY", craftingTablePos.getY());
            nbt.putInt("TableZ", craftingTablePos.getZ());
        }
        if (ownerUuid != null) {
            nbt.putUuid("Owner", ownerUuid);
        }
        nbt.putString("Personality", personality.id());
        NbtList memoryList = new NbtList();
        for (CompanionMemory entry : memory) {
            NbtCompound compound = new NbtCompound();
            compound.putLong("T", entry.time());
            compound.putString("P", entry.player());
            compound.putString("R", entry.reply());
            compound.putString("Topic", entry.topic());
            memoryList.add(compound);
        }
        nbt.put("Memory", memoryList);
        nbt.put("ResourceChests", storage.writeNbt());
        nbt.putInt("NextRequestId", nextRequestId);
        autonomy.write(nbt);
        equipment.write(nbt);
        if (farmCenter != null) { nbt.putLong("FarmCenter", farmCenter.asLong()); }
        if (farmFurnace != null) { nbt.putLong("FarmFurnace", farmFurnace.asLong()); }
        nbt.putInt("FarmSmeltCredit", farmSmeltCredit);
        if (ranchPenPos != null) { nbt.putLong("RanchPen", ranchPenPos.asLong()); }
        if (shelterBuildOrigin != null) { nbt.putLong("ShelterBuildOrigin", shelterBuildOrigin.asLong()); }
        if (shelterDoorSide != null) { nbt.putInt("ShelterDoorSide", shelterDoorSide.getId()); }
        if (!villageHouses.isEmpty()) {
            long[] houses = new long[villageHouses.size()];
            for (int i = 0; i < villageHouses.size(); i++) {
                houses[i] = villageHouses.get(i).asLong();
            }
            nbt.putLongArray("VillageHouses", houses);
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("Inventory")) {
            inventory.readNbtList(nbt.getList("Inventory", NbtElement.COMPOUND_TYPE),
                    getRegistryManager());
        }
        storage.readNbt(nbt.getList("ResourceChests", NbtElement.COMPOUND_TYPE));
        nextRequestId = Math.max(1, nbt.getInt("NextRequestId"));
        autonomy.read(nbt);
        equipment.read(nbt);
        if (nbt.contains("FarmCenter")) { farmCenter = BlockPos.fromLong(nbt.getLong("FarmCenter")); }
        if (nbt.contains("FarmFurnace")) { farmFurnace = BlockPos.fromLong(nbt.getLong("FarmFurnace")); }
        farmSmeltCredit = Math.max(0, nbt.getInt("FarmSmeltCredit"));
        if (nbt.contains("RanchPen")) { ranchPenPos = BlockPos.fromLong(nbt.getLong("RanchPen")); }
        if (nbt.contains("ShelterBuildOrigin")) {
            shelterBuildOrigin = BlockPos.fromLong(nbt.getLong("ShelterBuildOrigin"));
        } else {
            shelterBuildOrigin = null;
        }
        if (nbt.contains("ShelterDoorSide")) {
            Direction side = Direction.byId(nbt.getInt("ShelterDoorSide"));
            shelterDoorSide = side.getAxis().isHorizontal() ? side : Direction.SOUTH;
        } else {
            shelterDoorSide = null;
        }
        villageHouses.clear();
        if (nbt.contains("VillageHouses")) {
            for (long packed : nbt.getLongArray("VillageHouses")) {
                villageHouses.add(BlockPos.fromLong(packed));
            }
        }
        if (nbt.contains("Hunger")) {
            setHunger(nbt.getInt("Hunger"));
        }
        if (nbt.contains("CompanionLanguage")) {
            setLanguage(CompanionLanguage.byIndex(nbt.getInt("CompanionLanguage")));
        }
        if (nbt.contains("Owner")) {
            ownerUuid = nbt.getUuid("Owner");
        }
        // Restore mode directly after inventory/autonomy/equipment are loaded so
        // loading from disk never resets autonomy anchor or requests tools against an empty pack.
        CompanionMode loadedMode = CompanionMode.byIndex(nbt.getInt("CompanionMode"));
        dataTracker.set(MODE, loadedMode.ordinal());
        if (!loadedMode.fights()) {
            setTarget(null);
        }
        if (nbt.contains("Gathered")) {
            gatheredItems.clear();
            NbtList gathered = nbt.getList("Gathered", NbtElement.STRING_TYPE);
            for (int index = 0; index < gathered.size(); index++) {
                Identifier id = Identifier.tryParse(gathered.getString(index));
                if (id != null) {
                    Registries.ITEM.getOrEmpty(id).ifPresent(gatheredItems::add);
                }
            }
        }
        if (nbt.contains("HomeX")) {
            homePos = new BlockPos(nbt.getInt("HomeX"), nbt.getInt("HomeY"),
                    nbt.getInt("HomeZ"));
        }
        if (nbt.contains("TableX")) {
            craftingTablePos = new BlockPos(nbt.getInt("TableX"), nbt.getInt("TableY"),
                    nbt.getInt("TableZ"));
        }
        if (nbt.contains("Personality")) {
            personality = CompanionPersonality.byId(nbt.getString("Personality"));
        }
        if (nbt.contains("Memory")) {
            memory.clear();
            NbtList memoryList = nbt.getList("Memory", NbtElement.COMPOUND_TYPE);
            for (int index = 0; index < memoryList.size(); index++) {
                NbtCompound compound = memoryList.getCompound(index);
                memory.add(new CompanionMemory(compound.getLong("T"),
                        compound.getString("P"), compound.getString("R"),
                        compound.getString("Topic")));
            }
            while (memory.size() > CompanionConversation.MAX_MEMORY) {
                memory.remove(0);
            }
        }
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_PLAYER_DEATH;
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    /** Exposed for goal classes that need a minimal "can I act" check. */
    public boolean isBusyWorking() {
        return getMode().isWorkMode();
    }

    /** Removes the companion and scatters its inventory like a player death. */
    public void dismiss() {
        dropInventory();
        discard();
    }
}
