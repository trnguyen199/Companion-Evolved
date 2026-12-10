package com.example.companion.command;

import com.example.companion.ModEntities;
import com.example.companion.entity.CompanionConversation;
import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionLanguage;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionPersonality;
import com.example.companion.entity.CompanionRequest;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;

/** /companion spawn|mode|recall|dismiss|info plus one-word shortcuts for every order. */
public final class CompanionCommand {
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("companion")
                .then(CommandManager.literal("spawn")
                        .executes(context -> spawn(context.getSource())))
                .then(CommandManager.literal("mode")
                        .then(CommandManager.argument("mode", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (CompanionMode mode : CompanionMode.values()) {
                                        builder.suggest(mode.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> setMode(context.getSource(),
                                        StringArgumentType.getString(context, "mode"), false))))
                .then(CommandManager.literal("recall")
                        .executes(context -> recall(context.getSource())))
                .then(CommandManager.literal("dismiss")
                        .executes(context -> dismiss(context.getSource())))
                .then(CommandManager.literal("info")
                        .executes(context -> info(context.getSource())))
                .then(CommandManager.literal("list")
                        .executes(context -> list(context.getSource())))
                .then(CommandManager.literal("rename")
                        .executes(context -> rename(context.getSource(), ""))
                        .then(CommandManager.argument("name", StringArgumentType.greedyString())
                                .executes(context -> rename(context.getSource(),
                                        StringArgumentType.getString(context, "name")))))
                .then(CommandManager.literal("language")
                        .then(CommandManager.argument("code", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (CompanionLanguage language : CompanionLanguage.values()) {
                                        builder.suggest(language.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> setLanguage(context.getSource(),
                                        StringArgumentType.getString(context, "code")))))
                .then(CommandManager.literal("answer")
                        .then(CommandManager.argument("id", IntegerArgumentType.integer())
                                .then(CommandManager.argument("option", IntegerArgumentType.integer(0))
                                        .executes(context -> answer(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "id"),
                                                IntegerArgumentType.getInteger(context, "option"))))))
                .then(CommandManager.literal("answer_for")
                        .then(CommandManager.argument("npc", StringArgumentType.word())
                                .then(CommandManager.argument("id", IntegerArgumentType.integer())
                                        .then(CommandManager.argument("option", IntegerArgumentType.integer(0))
                                                .executes(context -> answerFor(context.getSource(),
                                                        StringArgumentType.getString(context, "npc"),
                                                        IntegerArgumentType.getInteger(context, "id"),
                                                        IntegerArgumentType.getInteger(context, "option")))))))
                .then(CommandManager.literal("ask")
                        .then(CommandManager.argument("text", StringArgumentType.greedyString())
                                .executes(context -> talk(context.getSource(),
                                        StringArgumentType.getString(context, "text")))))
                .then(CommandManager.literal("say")
                        .then(CommandManager.argument("text", StringArgumentType.greedyString())
                                .executes(context -> talk(context.getSource(),
                                        StringArgumentType.getString(context, "text")))))
                .then(CommandManager.literal("seek")
                        .then(CommandManager.argument("target", StringArgumentType.greedyString())
                                .suggests((context, builder) -> {
                                    for (String target : new String[]{"flowers", "logs",
                                            "obsidian", "diamond", "iron", "coal", "stone",
                                            "dirt", "sand"}) {
                                        builder.suggest(target);
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> talk(context.getSource(),
                                        "mine " + StringArgumentType.getString(context,
                                                "target")))))
                .then(CommandManager.literal("personality")
                        .then(CommandManager.argument("type", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (CompanionPersonality personality
                                            : CompanionPersonality.values()) {
                                        builder.suggest(personality.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> setPersonality(context.getSource(),
                                        StringArgumentType.getString(context, "type")))))
                .then(chat("pvp", "pvp with me"))
                .then(chat("patrol", "patrol"))
                .then(chat("guard", "guard this area"))
                .then(chat("explore", "explore"))
                .then(chat("sleep", "sleep"))
                .then(chat("home", "go home"))
                .then(chat("ranch", "raise animals"))
                .then(chat("sit", "sit down"))
                .then(chat("stand", "stand up"))
                .then(chat("stop", "stop"))
                .then(chat("chest", "use chest"))
                .then(chat("store", "store resources"))
                .then(chat("furnace", "use furnace"))
                .then(shortcut("follow", CompanionMode.FOLLOW))
                .then(shortcut("stay", CompanionMode.STAY))
                .then(shortcut("passive", CompanionMode.PASSIVE))
                .then(shortcut("fight", CompanionMode.FIGHT))
                .then(shortcut("chop", CompanionMode.WOODCUT))
                .then(shortcut("mine", CompanionMode.MINE_STONE))
                .then(shortcut("iron", CompanionMode.MINE_IRON))
                .then(shortcut("diamond", CompanionMode.MINE_DIAMOND))
                .then(shortcut("farm", CompanionMode.FARM))
                .then(shortcut("auto", CompanionMode.AUTO))
                .then(shortcut("fish", CompanionMode.FISH))
                .then(shortcut("shelter", CompanionMode.SHELTER))
                .then(CommandManager.literal("mode_all")
                        .then(CommandManager.argument("mode", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (CompanionMode mode : CompanionMode.values()) {
                                        builder.suggest(mode.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> setMode(context.getSource(),
                                        StringArgumentType.getString(context, "mode"), true))))
                .then(CommandManager.literal("recall_all")
                        .executes(context -> recallAll(context.getSource()))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> shortcut(
            String name, CompanionMode mode) {
        return CommandManager.literal(name)
                .executes(context -> applyMode(context.getSource(), mode, false));
    }

    private static int spawn(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ServerWorld world = player.getServerWorld();
        CompanionEntity companion = ModEntities.COMPANION.create(world);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.spawn_failed"));
            return 0;
        }
        companion.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(),
                player.getYaw(), 0.0F);
        companion.setOwner(player);
        companion.setPersistent();
        world.spawnEntity(companion);
        source.sendFeedback(() -> Text.translatable("command.companion.spawned",
                companion.getCompanionName()), false);
        return 1;
    }

    private static int setMode(ServerCommandSource source, String rawMode, boolean all)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CompanionMode mode = parseMode(rawMode, source);
        if (mode == null) {
            return 0;
        }
        return applyMode(source, mode, all);
    }

    @Nullable
    private static CompanionMode parseMode(String rawMode, ServerCommandSource source) {
        String normalized = rawMode.toLowerCase(Locale.ROOT).replace('-', '_');
        for (CompanionMode mode : CompanionMode.values()) {
            if (mode.id().equals(normalized)) {
                return mode;
            }
        }
        source.sendError(Text.translatable("command.companion.unknown_mode", rawMode));
        return null;
    }

    private static int applyMode(ServerCommandSource source, CompanionMode mode, boolean all)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity target = nearest(player);
        Collection<CompanionEntity> companions = all
                ? ownedCompanions(player, 512.0)
                : single(target);
        if (companions.isEmpty()) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        for (CompanionEntity companion : companions) {
            companion.setMode(mode);
        }
        int count = companions.size();
        source.sendFeedback(() -> count == 1
                ? Text.translatable("command.companion.mode_set",
                        Text.translatable(mode.translationKey()))
                : Text.translatable("command.companion.mode_set_many", count,
                        Text.translatable(mode.translationKey())), false);
        return count;
    }

    private static int recall(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        Collection<CompanionEntity> companions = ownedCompanions(player, 512.0);
        if (companions.isEmpty()) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        for (CompanionEntity companion : companions) {
            companion.teleportNearOwner();
        }
        source.sendFeedback(() -> Text.translatable("command.companion.recalled"), false);
        return companions.size();
    }

    private static int recallAll(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return recall(source);
    }

    private static int dismiss(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        companion.dismiss();
        source.sendFeedback(() -> Text.translatable("command.companion.dismissed"), false);
        return 1;
    }

    private static int info(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        source.sendFeedback(() -> Text.translatable("command.companion.info.header"), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.name",
                companion.getCompanionName()), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.language",
                companion.getLanguage().label()), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.mode",
                Text.translatable(companion.getMode().translationKey())), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.state",
                Text.translatable(companion.getState().translationKey())), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.personality",
                Text.translatable(companion.getPersonality().translationKey())), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.hunger",
                companion.getHunger(), CompanionEntity.MAX_HUNGER), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.health",
                (int) companion.getHealth(), (int) companion.getMaxHealth()), false);
        source.sendFeedback(() -> Text.translatable("command.companion.info.inventory",
                companion.usedSlots(), CompanionEntity.INVENTORY_SIZE), false);
        return 1;
    }

    private static int list(ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        Collection<CompanionEntity> companions = ownedCompanions(player, 512.0);
        if (companions.isEmpty()) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        int index = 1;
        for (CompanionEntity companion : companions) {
            int position = index++;
            source.sendFeedback(() -> Text.translatable("command.companion.list.entry", position,
                    companion.getCompanionName(),
                    (int) companion.getX(), (int) companion.getY(), (int) companion.getZ(),
                    Text.translatable(companion.getMode().translationKey()),
                    companion.getHunger()), false);
        }
        return companions.size();
    }

    private static int rename(ServerCommandSource source, String raw)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        companion.setCompanionName(raw);
        source.sendFeedback(() -> Text.translatable("command.companion.renamed",
                companion.getCompanionName()), false);
        return 1;
    }

    private static int setLanguage(ServerCommandSource source, String raw)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CompanionLanguage language = null;
        for (CompanionLanguage candidate : CompanionLanguage.values()) {
            if (candidate.id().equals(raw.toLowerCase(Locale.ROOT))) {
                language = candidate;
                break;
            }
        }
        if (language == null) {
            source.sendError(Text.translatable("command.companion.unknown_language", raw));
            return 0;
        }
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        companion.setLanguage(language);
        CompanionDialogue.settingsChanged(companion);
        CompanionLanguage chosen = language;
        source.sendFeedback(() -> Text.translatable("command.companion.language_set",
                chosen.label()), false);
        return 1;
    }

    private static int answer(ServerCommandSource source, int id, int option)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        return answer(source, companion, id, option);
    }

    private static int answerFor(ServerCommandSource source, String uuid, int id, int option)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        try {
            var entity = player.getServerWorld().getEntity(java.util.UUID.fromString(uuid));
            if (entity instanceof CompanionEntity companion && companion.isOwner(player)
                    && companion.squaredDistanceTo(player) <= 512.0 * 512.0) {
                return answer(source, companion, id, option);
            }
        } catch (IllegalArgumentException ignored) { }
        source.sendError(Text.translatable("command.companion.answer_expired"));
        return 0;
    }

    private static int answer(ServerCommandSource source, CompanionEntity companion, int id, int option) {
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        CompanionRequest request = companion.getPendingRequest();
        if (request == null || request.id() != id) {
            source.sendError(Text.translatable("command.companion.answer_expired"));
            return 0;
        }
        CompanionRequest.Kind kind = request.kind();
        if (!companion.answerRequest(id, option)) {
            source.sendError(Text.translatable("command.companion.answer_expired"));
            return 0;
        }
        if (kind == CompanionRequest.Kind.CHEST_BORROW) {
            if (option == 1) {
                CompanionDialogue.chestDenied(companion);
            } else {
                CompanionDialogue.chestAllowed(companion);
            }
        }
        source.sendFeedback(() -> Text.translatable("command.companion.answered"), false);
        return 1;
    }

    private static int talk(ServerCommandSource source, String text)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        CompanionConversation.handle(companion, player, text);
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> chat(
            String command, String phrase) {
        return CommandManager.literal(command)
                .executes(context -> talk(context.getSource(), phrase));
    }

    private static int setPersonality(ServerCommandSource source, String raw)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        CompanionEntity companion = nearest(player);
        if (companion == null) {
            source.sendError(Text.translatable("command.companion.none"));
            return 0;
        }
        CompanionPersonality personality = CompanionPersonality.byId(raw);
        companion.setPersonality(personality);
        source.sendFeedback(() -> Text.translatable("command.companion.personality_set",
                Text.translatable(personality.translationKey())), false);
        return 1;
    }

    @Nullable
    private static CompanionEntity nearest(ServerPlayerEntity player) {
        CompanionEntity nearest = null;
        double best = 512.0 * 512.0;
        for (CompanionEntity companion : ownedCompanions(player, 512.0)) {
            double distance = companion.squaredDistanceTo(player);
            if (distance < best) {
                best = distance;
                nearest = companion;
            }
        }
        return nearest;
    }

    private static Collection<CompanionEntity> ownedCompanions(ServerPlayerEntity player, double radius) {
        return player.getServerWorld().getEntitiesByClass(CompanionEntity.class,
                player.getBoundingBox().expand(radius), companion -> companion.isOwner(player));
    }

    private static Collection<CompanionEntity> single(@Nullable CompanionEntity companion) {
        return companion == null ? java.util.List.of() : java.util.List.of(companion);
    }

    private CompanionCommand() {
    }
}
