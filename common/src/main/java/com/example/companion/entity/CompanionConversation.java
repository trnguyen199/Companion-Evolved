package com.example.companion.entity;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import org.jetbrains.annotations.Nullable;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight natural-language conversation for the companion. It understands
 * Vietnamese and English orders, answers questions, remembers the last few
 * exchanges and occasionally starts a short conversation on its own.
 */
public final class CompanionConversation {
    public static final int MAX_MEMORY = 6;
    private static final int PROACTIVE_MIN = 2400;
    private static final int PROACTIVE_SPREAD = 1800;
    private static final int LOOK_DISTANCE = 16;

    private CompanionConversation() {
    }

    public enum Action {
        GREET, STATUS, TIME, PERSONALITY, PVP_ON, PVP_OFF, SEEK, TASK, MODE,
        SIT, STAND, PLACE_BLOCK, TOGGLE_DOOR, CHEST, STORE_RESOURCES, FURNACE, STOP, THANKS,
        PICKUP, CONTEXT, FALLBACK
    }

    public record Parsed(Action action, String topic, Block block, boolean flowers,
                         boolean logs, CompanionMode mode, CompanionTask task) {
        static Parsed of(Action action, String topic) {
            return new Parsed(action, topic, null, false, false, null, null);
        }
    }

    // ------------------------------------------------------------------
    // Public entry point
    // ------------------------------------------------------------------

    public static void handle(CompanionEntity companion, PlayerEntity owner, String raw) {
        if (owner == null || raw == null || raw.isBlank()) {
            return;
        }
        String text = raw.strip();
        if (text.length() > 160) {
            text = text.substring(0, 160);
        }
        if (tryAnswerPendingQuestion(companion, text)) {
            companion.markChat();
            return;
        }
        boolean vi = companion.getLanguage().isVietnamese(owner);
        Parsed parsed = parse(companion, owner, text);
        String reply = apply(companion, owner, parsed, vi);
        if (reply != null && !reply.isBlank()) {
            owner.sendMessage(CompanionDialogue.line(companion, reply), false);
        }
        companion.remember(text, reply == null ? "" : reply, parsed.topic());
        companion.markChat();
    }

    /** Handles natural-language chat answers ("trong rương", "tự đi kiếm", "ok", "không") to pending NPC questions. */
    private static boolean tryAnswerPendingQuestion(CompanionEntity companion, String raw) {
        String text = normalize(raw);
        if (text.isEmpty()) {
            return false;
        }
        boolean mentionsChest = hasWord(text, "ruong") || hasWord(text, "chest")
                || text.contains("trong ruong") || text.contains("in chest");
        boolean mentionsGather = text.contains("tu di kiem") || text.contains("tu kiem")
                || text.contains("kiem di") || text.contains("di kiem")
                || hasWord(text, "gather") || text.contains("khong co");
        boolean mentionsBring = text.contains("dua cho") || text.contains("toi co")
                || text.contains("cam lay") || text.contains("i have") || text.contains("bring");
        boolean saysYes = hasWord(text, "ok") || hasWord(text, "yes") || hasWord(text, "allow")
                || hasWord(text, "duoc") || text.equals("co") || text.contains("lay di");
        boolean saysNo = hasWord(text, "no") || text.equals("khong") || text.contains("dung lay");

        CompanionRequest pending = companion.getPendingRequest();
        if (pending != null) {
            switch (pending.kind()) {
                case EQUIPMENT_MATERIALS -> {
                    if (mentionsChest) {
                        return companion.answerRequest(pending.id(), 1);
                    }
                    if (mentionsGather || saysNo) {
                        return companion.answerRequest(pending.id(), 2);
                    }
                    if (mentionsBring || saysYes) {
                        return companion.answerRequest(pending.id(), 0);
                    }
                }
                case SHELTER_MATERIALS -> {
                    if (mentionsChest) {
                        return companion.answerRequest(pending.id(), 1);
                    }
                    if (mentionsGather || saysNo) {
                        return companion.answerRequest(pending.id(), 0);
                    }
                }
                case CHEST_BORROW -> {
                    if (saysYes || mentionsChest) {
                        return companion.answerRequest(pending.id(), 0);
                    }
                    if (saysNo) {
                        return companion.answerRequest(pending.id(), 1);
                    }
                }
                case FOOD_SUPPLY -> {
                    if (saysYes || mentionsBring) {
                        return companion.answerRequest(pending.id(), 0);
                    }
                    if (mentionsGather || saysNo) {
                        return companion.answerRequest(pending.id(), 1);
                    }
                }
            }
        }
        if (companion.equipment().active()) {
            if (mentionsChest) {
                companion.clearEquipmentQuestion();
                return companion.equipment().choose(1);
            }
            if (mentionsGather) {
                companion.clearEquipmentQuestion();
                return companion.equipment().choose(2);
            }
            if (mentionsBring) {
                companion.clearEquipmentQuestion();
                return companion.equipment().choose(0);
            }
        }
        return false;
    }

    /** Parsed separately from the side effects so gametests can assert intents. */
    public static Parsed parse(CompanionEntity companion, PlayerEntity owner, String raw) {
        String text = normalize(raw);
        if (text.isEmpty()) {
            return Parsed.of(Action.FALLBACK, "empty");
        }
        if (text.startsWith("seek block ")) {
            String path = text.substring("seek block ".length()).strip().replace(' ', '_');
            if (path.equals("flowers") || path.equals("poppy")) {
                return new Parsed(Action.SEEK, "seek:flowers", null, true, false, null, null);
            }
            if (path.equals("logs")) {
                return new Parsed(Action.SEEK, "seek:logs", null, false, true, null, null);
            }
            Block block = CompanionSeekBlocks.resolveBlock(path);
            if (block != null) {
                return new Parsed(Action.SEEK, "seek:" + path, block, false, false, null, null);
            }
        }

        boolean saysPvp = hasWord(text, "pvp") || hasWord(text, "spar")
                || (hasWord(text, "dau") && hasWord(text, "toi"))
                || text.contains("danh nhau");
        if (saysPvp && (hasWord(text, "stop") || hasWord(text, "dung")
                || hasWord(text, "thoi") || hasWord(text, "off") || hasWord(text, "tat"))) {
            return Parsed.of(Action.PVP_OFF, "pvp");
        }
        if (saysPvp) {
            return Parsed.of(Action.PVP_ON, "pvp");
        }

        Parsed seek = parseSeek(companion, owner, text);
        if (seek != null) {
            return seek;
        }

        if (text.contains("chan nuoi") || text.contains("nuoi gia suc")
                || text.contains("nuoi dong vat") || text.contains("nuoi bo")
                || text.contains("nuoi ga") || text.contains("nuoi heo")
                || text.contains("lam chuong") || text.contains("xay chuong")
                || text.contains("raise animals") || text.contains("breed animals")
                || text.contains("animal husbandry") || hasWord(text, "ranch")) {
            return new Parsed(Action.TASK, "ranch", null, false, false, null,
                    CompanionTask.RANCH);
        }
        if (text.contains("tuan tra") || hasWord(text, "patrol")) {
            return new Parsed(Action.TASK, "patrol", null, false, false, null,
                    CompanionTask.PATROL);
        }
        if (text.contains("bao ve") || hasWord(text, "guard")
                || text.contains("canh gac")) {
            return new Parsed(Action.TASK, "guard", null, false, false, null,
                    CompanionTask.GUARD);
        }
        if (text.contains("kham pha") || hasWord(text, "explore")
                || text.contains("di dao")) {
            return new Parsed(Action.TASK, "explore", null, false, false, null,
                    CompanionTask.EXPLORE);
        }
        if (hasWord(text, "ngu") || hasWord(text, "sleep") || hasWord(text, "bed")
                || text.contains("giuong")) {
            return new Parsed(Action.TASK, "sleep", null, false, false, null,
                    CompanionTask.SLEEP);
        }
        if (text.contains("ve nha") || text.contains("go home")
                || text.contains("return home") || text.contains("quay ve nha")) {
            return new Parsed(Action.TASK, "home", null, false, false, null,
                    CompanionTask.RETURN_HOME);
        }
        if (text.contains("store resources") || text.contains("deposit") || text.contains("cat tai nguyen")
                || text.contains("cat do") || text.contains("gui do")) {
            return Parsed.of(Action.STORE_RESOURCES, "resource_chest");
        }
        if (hasWord(text, "ruong") || hasWord(text, "chest")) {
            return Parsed.of(Action.CHEST, "chest");
        }
        if (text.contains("lo nung") || hasWord(text, "furnace")
                || text.contains("nau quang")) {
            return Parsed.of(Action.FURNACE, "furnace");
        }
        if (text.contains("dat block") || text.contains("place block")
                || text.contains("dat khoi") || text.contains("xay block")) {
            return Parsed.of(Action.PLACE_BLOCK, "place");
        }
        if (text.contains("mo cua") || text.contains("dong cua") || hasWord(text, "door")) {
            return Parsed.of(Action.TOGGLE_DOOR, "door");
        }
        if (hasWord(text, "ngoi") || hasWord(text, "sit")) {
            return Parsed.of(Action.SIT, "sit");
        }
        if (text.contains("dung day") || text.contains("dung len")
                || text.contains("stand up")) {
            return Parsed.of(Action.STAND, "stand");
        }
        if (text.contains("trang thai") || hasWord(text, "status")
                || text.contains("khoe khong")) {
            return Parsed.of(Action.STATUS, "status");
        }
        if (text.contains("may gio") || text.contains("ngay hay dem")
                || hasWord(text, "night") || text.contains("day or night")) {
            return Parsed.of(Action.TIME, "time");
        }
        if (text.contains("tinh cach") || hasWord(text, "personality")) {
            return Parsed.of(Action.PERSONALITY, "personality");
        }
        if (hasWord(text, "nhat") || text.contains("pick up")) {
            return Parsed.of(Action.PICKUP, "pickup");
        }
        if (text.contains("cam on") || hasWord(text, "thanks")
                || hasWord(text, "thank")) {
            return Parsed.of(Action.THANKS, "thanks");
        }
        if (hasWord(text, "dung") || hasWord(text, "stop") || hasWord(text, "thoi")
                || text.contains("dung lai")) {
            return Parsed.of(Action.STOP, "stop");
        }
        if (text.contains("tai sao") || hasWord(text, "why")) {
            return Parsed.of(Action.CONTEXT, "context");
        }
        if ((text.contains("nua") || text.contains("tiep tuc")
                || hasWord(text, "again")) && companion.hasLastSeek()) {
            return new Parsed(Action.SEEK, "seek:last", companion.getLastSeekBlock(),
                    companion.isLastSeekFlowers(), companion.isLastSeekLogs(), null, null);
        }

        CompanionMode mode = parseMode(text);
        if (mode != null) {
            return new Parsed(Action.MODE, "mode:" + mode.id(), null, false, false, mode, null);
        }

        if (hasWord(text, "chao") || hasWord(text, "hello") || hasWord(text, "hi")
                || text.contains("xin chao") || text.contains("ten gi")
                || text.contains("your name") || hasWord(text, "ten")) {
            return Parsed.of(Action.GREET, "greet");
        }
        return Parsed.of(Action.FALLBACK, "fallback");
    }

    @Nullable
    private static Parsed parseSeek(CompanionEntity companion, PlayerEntity owner,
                                    String text) {
        // "dao da" and "dao kim cuong" are the classic orders handled below.
        if ((text.contains("dao da") || text.contains("dao kim cuong"))
                && !text.contains("obsidian") && !text.contains("block")) {
            return null;
        }
        boolean seek = hasWord(text, "tim") || hasWord(text, "kiem")
                || hasWord(text, "find") || hasWord(text, "seek")
                || hasWord(text, "mine") || hasWord(text, "dao")
                || hasWord(text, "dig") || text.contains("obsidian");
        String bare = bareQuery(text);
        boolean bareFlower = bare.equals("hoa") || bare.equals("flower")
                || bare.equals("flowers");
        boolean bareLogs = bare.equals("go") || bare.equals("log")
                || bare.equals("logs") || bare.equals("wood");
        Block bareBlock = bareBlockTarget(text);
        if (!seek && !bareFlower && !bareLogs && bareBlock == null) {
            return null;
        }
        // "obsidian", "kim cuong", "oak log"... work without a verb.
        Block known = blockFor(text);
        if (known == null) {
            known = bareBlock;
        }
        if (known != null) {
            return new Parsed(Action.SEEK, "seek:" + idOf(known), known, false, false,
                    null, null);
        }
        if (bareFlower || hasWord(text, "hoa") || hasWord(text, "flower")
                || hasWord(text, "flowers")) {
            return new Parsed(Action.SEEK, "seek:flowers", null, true, false, null, null);
        }
        if (bareLogs || hasWord(text, "go") || hasWord(text, "log")
                || hasWord(text, "logs") || hasWord(text, "wood")) {
            return new Parsed(Action.SEEK, "seek:logs", null, false, true, null, null);
        }
        if (text.contains("block") || hasWord(text, "khoi")) {
            Block lookedAt = lookedAtBlock(owner);
            return new Parsed(Action.SEEK, lookedAt == null ? "seek:unknown"
                    : "seek:" + idOf(lookedAt), lookedAt, false, false, null, null);
        }
        if (hasWord(text, "do") || hasWord(text, "item")) {
            Block lookedAt = lookedAtBlock(owner);
            return new Parsed(Action.SEEK, "seek:unknown", lookedAt, false, false,
                    null, null);
        }
        return null;
    }

    /** Applies the intent and returns the localised reply, if any. */
    private static String apply(CompanionEntity companion, PlayerEntity owner, Parsed parsed,
                                boolean vi) {
        return switch (parsed.action()) {
            case GREET -> companion.getPersonality().greeting(companion.getCompanionName(), vi);
            case STATUS -> statusLine(companion, vi);
            case TIME -> (companion.getWorld().isNight()
                    ? (vi ? "Bây giờ là ban đêm. Tôi sẽ cảnh giác hơn."
                    : "It is night right now. I will stay alert.")
                    : (vi ? "Bây giờ là ban ngày. Trời sáng rồi."
                    : "It is daytime now. The sun is up."));
            case PERSONALITY -> (vi
                    ? "Tôi là " + companion.getCompanionName() + ", tính cách "
                    + personalityName(companion, true) + ". Tôi thích giúp bạn và học hỏi."
                    : "I am " + companion.getCompanionName() + ", "
                    + personalityName(companion, false) + ". I like helping and learning.");
            case PVP_ON -> enablePvp(companion, owner, vi);
            case PVP_OFF -> {
                companion.setPvpEnabled(false);
                yield vi ? "Được, mình dừng đấu. Tôi vẫn ở đây bảo vệ bạn."
                        : "Alright, sparring over. I am still here to protect you.";
            }
            case SEEK -> applySeek(companion, parsed, vi);
            case TASK -> applyTask(companion, parsed, vi);
            case MODE -> {
                companion.clearTask();
                companion.setSitting(false);
                companion.setMode(parsed.mode());
                yield vi ? "Đã chuyển sang " + modeName(parsed.mode(), true) + "."
                        : "Switched to " + modeName(parsed.mode(), false) + ".";
            }
            case SIT -> {
                companion.setSitting(true);
                yield vi ? "Tôi ngồi nghỉ một chút đây." : "I will sit and rest a moment.";
            }
            case STAND -> {
                companion.setSitting(false);
                yield vi ? "Tôi đứng dậy rồi." : "I am standing again.";
            }
            case PLACE_BLOCK -> companion.placeBlockAhead()
                    ? (vi ? "Đã đặt một block trước mặt." : "Placed a block in front of me.")
                    : (vi ? "Tôi không có block phù hợp hoặc không đủ chỗ."
                    : "I have no suitable block or no free space.");
            case TOGGLE_DOOR -> companion.toggleNearestDoor()
                    ? (vi ? "Đã mở/đóng cánh cửa gần nhất." : "Toggled the nearest door.")
                    : (vi ? "Tôi không thấy cánh cửa nào gần đây."
                    : "I cannot see a door nearby.");
            case STORE_RESOURCES -> {
                companion.storage().orderDeposit(owner);
                yield "";
            }
            case CHEST -> {
                companion.setTask(CompanionTask.CHEST);
                yield vi ? "Tôi đi tới cái rương gần nhất và kiểm tra đồ bên trong."
                        : "I will walk to the nearest chest and check its contents.";
            }
            case FURNACE -> {
                companion.setTask(CompanionTask.FURNACE);
                yield vi ? "Tôi tới lò nung và nấu quặng sắt nếu có than."
                        : "Heading to a furnace to smelt iron ore if there is fuel.";
            }
            case STOP -> {
                companion.setPvpEnabled(false);
                companion.setSitting(false);
                companion.clearTask();
                companion.setMode(CompanionMode.STAY);
                yield vi ? "Tôi dừng lại và đứng yên ở đây." : "Stopping here for now.";
            }
            case THANKS -> companion.getPersonality().thanksLine(vi);
            case PICKUP -> {
                companion.setMode(CompanionMode.FOLLOW);
                yield vi ? "Tôi luôn nhặt đồ rơi gần mình, kể cả đồ bạn ném ra."
                        : "I always pick up nearby drops, including the ones you throw.";
            }
            case CONTEXT -> {
                String topic = companion.lastTopic();
                if (topic == null) {
                    yield vi ? "Chúng ta chưa nói gì nhiều trước đó."
                            : "We have not talked much yet.";
                }
                yield vi ? "Lần trước bạn nhắc tới: " + topic + "."
                        : "Last time you mentioned: " + topic + ".";
            }
            case FALLBACK -> fallback(companion, vi);
        };
    }

    private static String enablePvp(CompanionEntity companion, PlayerEntity owner, boolean vi) {
        if (owner.getHealth() <= 7.0F) {
            companion.setPvpEnabled(false);
            return vi ? "Bạn đang yếu, mình không đấu lúc này. Hãy hồi máu trước nhé."
                    : "You are low on health, so no sparring now. Heal up first.";
        }
        companion.setPvpEnabled(true);
        companion.setSitting(false);
        companion.clearTask();
        return vi ? "Được! Mình đấu nhẹ thôi, tôi sẽ dừng khi bạn còn ít máu."
                : "Alright! A friendly spar. I will stop when your health gets low.";
    }

    private static String applySeek(CompanionEntity companion, Parsed parsed, boolean vi) {
        if (parsed.block() == null && !parsed.flowers() && !parsed.logs()) {
            return vi ? "Bạn nhìn vào block muốn tìm rồi nói lại, hoặc ghi tên như 'đào obsidian' nhé."
                    : "Look at the block you want, then ask again, or name it like 'mine obsidian'.";
        }
        companion.setSeek(parsed.block(), parsed.flowers(), parsed.logs());
        String target = parsed.flowers()
                ? (vi ? "hoa" : "flowers")
                : parsed.logs() ? (vi ? "gỗ" : "logs")
                : blockName(parsed.block(), vi);
        return vi ? "Tôi đi tìm " + target + " gần đây." : "I am looking for " + target + " nearby.";
    }

    private static String applyTask(CompanionEntity companion, Parsed parsed, boolean vi) {
        companion.setSitting(false);
        companion.setTask(parsed.task());
        String name = parsed.task().label(vi);
        if (parsed.task() == CompanionTask.RETURN_HOME && companion.getHomePos() == null) {
            companion.clearTask();
            return vi ? "Tôi chưa có nhà. Hãy bảo tôi xây chỗ trú trước nhé."
                    : "I do not have a home yet. Ask me to build a shelter first.";
        }
        if (parsed.task() == CompanionTask.SLEEP) {
            return vi ? "Tôi đi tìm giường hoặc chỗ trú để ngủ." : "I will find a bed or shelter to sleep in.";
        }
        return vi ? "Nhiệm vụ mới: " + name + "." : "New task: " + name + ".";
    }

    private static String statusLine(CompanionEntity companion, boolean vi) {
        String state = companion.getState().label(vi);
        String mode = modeName(companion.getMode(), vi);
        String task = companion.getTask().label(vi);
        ItemStack hand = companion.getMainHandStack();
        String held = hand.isEmpty() ? (vi ? "tay không" : "empty hands")
                : CompanionDialogue.itemName(hand.getItem()).getString();
        return vi
                ? "Trạng thái: " + state + " • lệnh " + mode + " • nhiệm vụ " + task
                + " • đói " + companion.getHunger() + "/20 • máu "
                + Math.round(companion.getHealth()) + "/" + Math.round(companion.getMaxHealth())
                + " • túi " + companion.usedSlots() + "/27 • đang cầm " + held + "."
                : "State: " + state + " • order " + mode + " • task " + task
                + " • hunger " + companion.getHunger() + "/20 • health "
                + Math.round(companion.getHealth()) + "/" + Math.round(companion.getMaxHealth())
                + " • bag " + companion.usedSlots() + "/27 • holding " + held + ".";
    }

    private static String fallback(CompanionEntity companion, boolean vi) {
        String topic = companion.lastTopic();
        if (topic != null) {
            return vi ? "Tôi chưa hiểu hẳn. Lần trước bạn nhắc tới " + topic
                    + ". Thử 'pvp với tôi', 'tìm hoa' hoặc 'đào obsidian' nhé."
                    : "I did not quite catch that. Earlier you mentioned " + topic
                    + ". Try 'pvp with me', 'find flowers' or 'mine obsidian'.";
        }
        return vi ? "Tôi chưa hiểu ý đó. Thử 'pvp với tôi', 'tìm hoa', 'đào obsidian' nhé."
                : "I did not understand. Try 'pvp with me', 'find flowers' or 'mine obsidian'.";
    }

    // ------------------------------------------------------------------
    // Proactive, rate-limited small talk
    // ------------------------------------------------------------------

    public static void maybeProactive(CompanionEntity companion) {
        if (companion.getProactiveCooldown() > 0 || companion.isSleeping()
                || companion.hasPendingRequest()) {
            return;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || companion.squaredDistanceTo(owner) > 16.0 * 16.0
                || companion.getWorld().getTime() - companion.getLastChatTick() < 200) {
            return;
        }
        boolean vi = companion.getLanguage().isVietnamese(owner);
        String line;
        if (companion.getHealth() <= 8.0F) {
            line = vi ? "Tôi hơi yếu rồi. Cho tôi ăn hoặc nghỉ một chút nhé?"
                    : "I am feeling weak. Could I eat or rest a little?";
        } else if (companion.getHunger() <= 6) {
            line = vi ? "Bụng tôi đang réo. Có gì ăn được không?"
                    : "My stomach is growling. Do we have any food?";
        } else if (companion.getWorld().isNight()) {
            line = companion.getPersonality().nightLine(vi);
        } else {
            line = companion.getPersonality().idleLine(companion.getCompanionName(), vi,
                    companion.getRandom());
        }
        owner.sendMessage(CompanionDialogue.line(companion, line), false);
        companion.markChat();
        companion.setProactiveCooldown(PROACTIVE_MIN
                + companion.getRandom().nextInt(PROACTIVE_SPREAD));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    @Nullable
    private static CompanionMode parseMode(String text) {
        if (hasWord(text, "auto") || text.contains("tu dong")) { return CompanionMode.AUTO; }
        if (text.contains("cho o") || hasWord(text, "shelter")) {
            return CompanionMode.SHELTER;
        }
        if (hasWord(text, "cau ca") || hasWord(text, "fish")) {
            return CompanionMode.FISH;
        }
        if (hasWord(text, "trong trot") || hasWord(text, "farm")) {
            return CompanionMode.FARM;
        }
        if (hasWord(text, "chat cay") || hasWord(text, "chop") || text.contains("woodcut")) {
            return CompanionMode.WOODCUT;
        }
        if (text.contains("dao kim cuong") || text.contains("mine diamond")) {
            return CompanionMode.MINE_DIAMOND;
        }
        if (text.contains("dao sat") || text.contains("mine iron")) {
            return CompanionMode.MINE_IRON;
        }
        if (text.contains("dao da") || text.contains("mine stone") || hasWord(text, "mine")) {
            return CompanionMode.MINE_STONE;
        }
        if (hasWord(text, "chien dau") || hasWord(text, "fight") || hasWord(text, "attack")) {
            return CompanionMode.FIGHT;
        }
        if (hasWord(text, "hien") || hasWord(text, "passive")) {
            return CompanionMode.PASSIVE;
        }
        if (hasWord(text, "dung yen") || hasWord(text, "stay")) {
            return CompanionMode.STAY;
        }
        if (hasWord(text, "di theo") || hasWord(text, "follow")) {
            return CompanionMode.FOLLOW;
        }
        return null;
    }

    /** The message with politeness and order verbs removed, e.g. "giúp tôi đào obsidian" -> "obsidian". */
    private static String bareQuery(String text) {
        String cleaned = text;
        for (String filler : BARE_FILLERS) {
            cleaned = cleaned.replaceAll("\\b" + filler + "\\b", " ");
        }
        return cleaned.replaceAll("\\s+", " ").strip();
    }

    /**
     * Resolves a bare block request such as "obsidian", "kim cuong", "oak log"
     * without needing a "mine/find" verb. Short aliases are only accepted when
     * they are the whole message, so a sentence like "toi da an" stays chat.
     */
    @Nullable
    private static Block bareBlockTarget(String text) {
        String cleaned = bareQuery(text);
        if (cleaned.isEmpty()) {
            return null;
        }
        boolean hadFillers = !cleaned.equals(text.replaceAll("\\s+", " ").strip());
        Block alias = switch (cleaned) {
            case "obsidian", "da den" -> Blocks.OBSIDIAN;
            case "kim cuong", "quang kim cuong", "diamond", "diamond ore" -> Blocks.DIAMOND_ORE;
            case "sat", "quang sat", "iron", "iron ore" -> Blocks.IRON_ORE;
            case "than", "quang than", "coal", "coal ore" -> Blocks.COAL_ORE;
            case "vang", "quang vang", "gold", "gold ore" -> Blocks.GOLD_ORE;
            case "dat", "dirt" -> Blocks.DIRT;
            case "cat", "sand" -> Blocks.SAND;
            case "soi", "gravel" -> Blocks.GRAVEL;
            case "da", "stone" -> Blocks.STONE;
            default -> null;
        };
        if (alias != null && (!hadFillers || cleaned.length() >= 4)) {
            return alias;
        }
        if (cleaned.length() < 4 || cleaned.split(" ").length > 3) {
            return null;
        }
        Identifier id = Identifier.tryParse("minecraft:" + cleaned.replace(' ', '_'));
        if (id == null) {
            return null;
        }
        Block block = Registries.BLOCK.get(id);
        return block == Blocks.AIR ? null : block;
    }

    private static final String[] BARE_FILLERS = {
            "giup", "dum", "toi", "minh", "ban", "please", "nhe", "cai", "block",
            "khoi", "cho", "lay", "hay", "mot", "chut", "nay", "do", "item", "di",
            "vui", "long", "help", "voi", "tim", "kiem", "find", "seek", "mine",
            "dig", "dao"
    };

    @Nullable
    private static Block blockFor(String text) {
        if (hasWord(text, "obsidian") || text.contains("da den")) {
            return Blocks.OBSIDIAN;
        }
        if (text.contains("kim cuong") || hasWord(text, "diamond")) {
            return Blocks.DIAMOND_ORE;
        }
        if (hasWord(text, "sat") || hasWord(text, "iron")) {
            return Blocks.IRON_ORE;
        }
        if (hasWord(text, "than") || hasWord(text, "coal")) {
            return Blocks.COAL_ORE;
        }
        if (hasWord(text, "vang") || hasWord(text, "gold")) {
            return Blocks.GOLD_ORE;
        }
        if (hasWord(text, "dat") || hasWord(text, "dirt")) {
            return Blocks.DIRT;
        }
        if (hasWord(text, "cat") || hasWord(text, "sand")) {
            return Blocks.SAND;
        }
        if (hasWord(text, "soi") || hasWord(text, "gravel")) {
            return Blocks.GRAVEL;
        }
        if (hasWord(text, "da") || hasWord(text, "stone")) {
            return Blocks.STONE;
        }
        return null;
    }

    @Nullable
    private static Block lookedAtBlock(PlayerEntity owner) {
        HitResult hit = owner.raycast(LOOK_DISTANCE, 1.0F, false);
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            Block block = owner.getWorld().getBlockState(blockHit.getBlockPos()).getBlock();
            return block == Blocks.AIR ? null : block;
        }
        return null;
    }

    private static String blockName(Block block, boolean vi) {
        if (block == null) {
            return vi ? "block đó" : "that block";
        }
        String path = idOf(block).replace('_', ' ');
        return vi ? path : path;
    }

    private static String idOf(Block block) {
        return net.minecraft.registry.Registries.BLOCK.getId(block).getPath();
    }

    private static String modeName(CompanionMode mode, boolean vi) {
        return switch (mode) {
            case FOLLOW -> vi ? "đi theo" : "follow";
            case STAY -> vi ? "đứng yên" : "stay";
            case PASSIVE -> vi ? "không chiến đấu" : "passive";
            case FIGHT -> vi ? "chiến đấu" : "fight";
            case WOODCUT -> vi ? "chặt cây" : "chop trees";
            case MINE_STONE -> vi ? "đào đá" : "mine stone";
            case MINE_IRON -> vi ? "đào sắt" : "mine iron";
            case MINE_DIAMOND -> vi ? "đào kim cương" : "mine diamond";
            case FARM -> vi ? "trồng trọt" : "farm";
            case FISH -> vi ? "câu cá" : "fish";
            case SHELTER -> vi ? "xây chỗ trú" : "build shelter";
            case AUTO -> vi ? "tự động trong 100 block" : "auto within 100 blocks";
        };
    }

    private static String personalityName(CompanionEntity companion, boolean vi) {
        return switch (companion.getPersonality()) {
            case CHEERFUL -> vi ? "vui vẻ" : "cheerful";
            case CALM -> vi ? "điềm tĩnh" : "calm";
            case BOLD -> vi ? "mạnh mẽ" : "bold";
            case CURIOUS -> vi ? "tò mò" : "curious";
        };
    }

    static boolean hasWord(String haystack, String word) {
        String padded = " " + haystack + " ";
        return padded.contains(" " + word + " ");
    }

    /** Lowercase, accent-free text so both "Đào" and "dao" are understood. */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String stripped = Normalizer.normalize(lower, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return stripped.replace('đ', 'd').replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").strip();
    }

    /** Exposed for tests: the state label used by chat replies. */
    public static List<String> exampleCommands() {
        return List.of("pvp with me", "find flowers", "mine obsidian", "patrol",
                "guard this area", "sleep", "go home");
    }
}
