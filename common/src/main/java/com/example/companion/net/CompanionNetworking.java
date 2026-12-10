package com.example.companion.net;

import com.example.companion.entity.CompanionConversation;
import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionGroupOrders;
import com.example.companion.entity.CompanionLanguage;
import com.example.companion.entity.CompanionMode;
import com.example.companion.platform.Services;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;

import java.util.List;

/** Validates every client order on the server before touching the companion. */
public final class CompanionNetworking {
    private static final double MAX_ORDER_DISTANCE = CompanionGroupOrders.MAX_DISTANCE;

    public static void handleSetMode(ServerPlayerEntity player, SetCompanionModePayload payload) {
        CompanionEntity companion = findCompanion(player, payload.entityId());
        if (companion == null) {
            player.sendMessage(Text.translatable("message.companion.too_far"), true);
            return;
        }
        CompanionMode mode = CompanionMode.byIndex(payload.mode());
        companion.setMode(mode);
        player.sendMessage(Text.translatable("message.companion.mode_set",
                Text.translatable(mode.translationKey())), true);
        if (mode.isFishing()) {
            player.sendMessage(Text.translatable("message.companion.fishing_guide"),
                    false);
        } else if (mode.isSheltering()) {
            player.sendMessage(Text.translatable("message.companion.shelter_guide"),
                    false);
        }
    }

    public static void handleSettings(ServerPlayerEntity player, CompanionSettingsPayload payload) {
        CompanionEntity companion = findCompanion(player, payload.entityId());
        if (companion == null) {
            player.sendMessage(Text.translatable("message.companion.too_far"), true);
            return;
        }
        companion.setCompanionName(payload.name());
        companion.setLanguage(CompanionLanguage.byIndex(payload.language()));
        CompanionDialogue.settingsChanged(companion);
    }

    public static void handleAction(ServerPlayerEntity player, CompanionActionPayload payload) {
        CompanionEntity companion = findCompanion(player, payload.entityId());
        if (companion == null) {
            player.sendMessage(Text.translatable("message.companion.too_far"), true);
            return;
        }
        switch (payload.action()) {
            case CompanionActionPayload.RECALL -> {
                companion.setMode(CompanionMode.FOLLOW);
                companion.teleportNearOwner();
                player.sendMessage(Text.translatable("message.companion.recalled"), true);
            }
            case CompanionActionPayload.GIVE_HELD -> giveHeldItem(player, companion);
            case CompanionActionPayload.OPEN_STORAGE -> openStorage(player, companion);
            case CompanionActionPayload.LINE_UP -> {
                CompanionGroupOrders.lineUp(player.getServerWorld(),
                        List.of(companion), player);
                player.sendMessage(Text.translatable("message.companion.row.line",
                        companion.getCompanionName()), true);
            }
            case CompanionActionPayload.STAY -> {
                companion.setMode(CompanionMode.STAY);
                player.sendMessage(Text.translatable("message.companion.row.stay",
                        companion.getCompanionName()), true);
            }
            case CompanionActionPayload.FOLLOW -> {
                companion.setMode(CompanionMode.FOLLOW);
                player.sendMessage(Text.translatable("message.companion.row.follow",
                        companion.getCompanionName()), true);
            }
            case CompanionActionPayload.STORE_RESOURCES -> companion.storage().orderDeposit(player);
            case CompanionActionPayload.TP_TO_COMPANION -> teleportToCompanion(player, companion);
            default -> {
            }
        }
        sendList(player);
    }

    public static void handleManagerRequest(ServerPlayerEntity player, CompanionManagerRequestPayload payload) {
        sendList(player);
    }

    public static void handleBulk(ServerPlayerEntity player, CompanionBulkPayload payload) {
        int count = CompanionGroupOrders.applyBulk(player.getServerWorld(), player,
                payload.action());
        if (count <= 0) {
            player.sendMessage(Text.translatable("message.companion.bulk.none"), true);
        } else {
            player.sendMessage(Text.translatable("message.companion.bulk_applied",
                    Text.translatable(bulkLabelKey(payload.action())), count), true);
        }
        sendList(player);
    }

    public static void handleMessage(ServerPlayerEntity player, CompanionMessagePayload payload) {
        CompanionEntity companion = findCompanion(player, payload.entityId());
        if (companion == null) {
            player.sendMessage(Text.translatable("message.companion.too_far"), true);
            return;
        }
        CompanionConversation.handle(companion, player, payload.message());
        sendList(player);
    }

    /** Builds the manager snapshot from live entities so names and jobs stay current. */
    public static void sendList(ServerPlayerEntity player) {
        List<CompanionListPayload.Entry> entries = CompanionGroupOrders
                .owned(player.getServerWorld(), player).stream()
                .map(companion -> new CompanionListPayload.Entry(
                        companion.getId(),
                        companion.getCompanionName(),
                        companion.getState().ordinal(),
                        companion.getMode().ordinal(),
                        companion.getTask().ordinal(),
                        companion.getHealth(),
                        companion.getMaxHealth(),
                        companion.getHunger(),
                        companion.getLanguage().ordinal(),
                        (int) Math.round(Math.sqrt(companion.squaredDistanceTo(player)))))
                .toList();
        Services.PLATFORM.sendToPlayer(player, new CompanionListPayload(entries));
    }

    private static String bulkLabelKey(int action) {
        return switch (action) {
            case CompanionBulkPayload.STAY -> "message.companion.bulk_action.stay";
            case CompanionBulkPayload.FIGHT -> "message.companion.bulk_action.fight";
            case CompanionBulkPayload.PASSIVE -> "message.companion.bulk_action.passive";
            case CompanionBulkPayload.LINE -> "message.companion.bulk_action.line";
            case CompanionBulkPayload.SPREAD -> "message.companion.bulk_action.spread";
            case CompanionBulkPayload.RECALL -> "message.companion.bulk_action.recall";
            case CompanionBulkPayload.STORE_RESOURCES -> "screen.companion.deposit";
            default -> "message.companion.bulk_action.follow";
        };
    }

    /** Opens the companion's 27 slots as a normal container so items can be moved both ways. */
    private static void openStorage(ServerPlayerEntity player, CompanionEntity companion) {
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, playerInventory, viewer) -> GenericContainerScreenHandler.createGeneric9x3(
                        syncId, playerInventory, companion.getCompanionInventory()),
                Text.translatable("container.companion.storage")));
    }

    /**
     * Teleports the player next to their companion, on the safe standing spot
     * beside it. Works even when the companion is far away because the owner
     * bond was already validated in {@link #findCompanion}.
     */
    private static void teleportToCompanion(ServerPlayerEntity player, CompanionEntity companion) {
        net.minecraft.server.world.ServerWorld world = player.getServerWorld();
        net.minecraft.server.world.ServerWorld targetWorld =
                (net.minecraft.server.world.ServerWorld) companion.getWorld();
        net.minecraft.util.math.BlockPos base = companion.getBlockPos();
        net.minecraft.util.math.BlockPos spot = null;
        for (net.minecraft.util.math.Direction direction : CompanionEntity.HORIZONTAL_DIRECTIONS) {
            net.minecraft.util.math.BlockPos candidate = base.offset(direction);
            net.minecraft.block.BlockState floor = targetWorld.getBlockState(candidate.down());
            if (floor.isSolidBlock(targetWorld, candidate.down())
                    && floor.getFluidState().isEmpty()
                    && targetWorld.getBlockState(candidate).isAir()
                    && targetWorld.getBlockState(candidate.up()).isAir()) {
                spot = candidate;
                break;
            }
        }
        if (spot == null) {
            spot = base;
        }
        if (targetWorld != world) {
            player.teleport(targetWorld, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5,
                    java.util.Set.<net.minecraft.network.packet.s2c.play.PositionFlag>of(),
                    player.getYaw(), player.getPitch());
        } else {
            player.networkHandler.requestTeleport(spot.getX() + 0.5, spot.getY(),
                    spot.getZ() + 0.5, player.getYaw(), player.getPitch(),
                    java.util.Set.<net.minecraft.network.packet.s2c.play.PositionFlag>of());
        }
        player.sendMessage(Text.translatable("message.companion.tp_to",
                companion.getCompanionName()), true);
    }

    private static void giveHeldItem(ServerPlayerEntity player, CompanionEntity companion) {
        ItemStack held = player.getMainHandStack();
        if (held.isEmpty()) {
            player.sendMessage(Text.translatable("message.companion.empty_hand"), true);
            return;
        }
        int before = held.getCount();
        ItemStack remainder = companion.addToInventory(held.copy());
        int given = before - remainder.getCount();
        if (given <= 0) {
            player.sendMessage(Text.translatable("message.companion.inventory_full"), true);
            return;
        }
        player.setStackInHand(Hand.MAIN_HAND, remainder);
        player.sendMessage(Text.translatable("message.companion.received",
                CompanionDialogue.itemName(held.getItem())), true);
    }

    /** Only the owner may command a companion that is still reasonably close. */
    public static CompanionEntity findCompanion(ServerPlayerEntity player, int entityId) {
        if (player.getServerWorld().getEntityById(entityId) instanceof CompanionEntity companion
                && companion.isOwner(player)
                && companion.squaredDistanceTo(player) <= MAX_ORDER_DISTANCE * MAX_ORDER_DISTANCE) {
            return companion;
        }
        return null;
    }

    private CompanionNetworking() {
    }
}
