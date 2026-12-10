package com.example.companion.feature;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * A searchable catalogue of the extra things the companion can do. Every row
 * carries the chat phrase that triggers the behaviour, so the GUI can send it
 * straight to the server without hard-coded buttons for each feature.
 */
public record CompanionFeature(String id, String icon, String labelKey, String hintKey,
                               String command, String keywords) {

    private static final List<CompanionFeature> ALL = List.of(
            new CompanionFeature("pvp", "iron_sword", "screen.companion.feature.pvp",
                    "screen.companion.feature.pvp.hint", "pvp with me",
                    "pvp dau voi toi spar danh nhau"),
            new CompanionFeature("stop_pvp", "barrier", "screen.companion.feature.stop_pvp",
                    "screen.companion.feature.stop_pvp.hint", "stop pvp",
                    "dung pvp thoi danh stop spar"),
            new CompanionFeature("find_flower", "poppy", "screen.companion.feature.find_flower",
                    "screen.companion.feature.find_flower.hint", "find flowers",
                    "tim hoa kiem hoa flower hai hoa"),
            new CompanionFeature("find_block", "grass_block", "screen.companion.feature.find_block",
                    "screen.companion.feature.find_block.hint", "find block",
                    "tim block kiem block khoi block nay"),
            new CompanionFeature("mine_obsidian", "obsidian",
                    "screen.companion.feature.mine_obsidian",
                    "screen.companion.feature.mine_obsidian.hint", "obsidian",
                    "dao obsidian kiem obsidian obsidian da den"),
            new CompanionFeature("patrol", "compass", "screen.companion.feature.patrol",
                    "screen.companion.feature.patrol.hint", "patrol",
                    "tuan tra di tuan patrol"),
            new CompanionFeature("guard", "shield", "screen.companion.feature.guard",
                    "screen.companion.feature.guard.hint", "guard this area",
                    "bao ve canh gac guard protect"),
            new CompanionFeature("explore", "map", "screen.companion.feature.explore",
                    "screen.companion.feature.explore.hint", "explore",
                    "kham pha di dao explore"),
            new CompanionFeature("sleep", "red_bed", "screen.companion.feature.sleep",
                    "screen.companion.feature.sleep.hint", "sleep",
                    "ngu di ngu sleep bed giuong"),
            new CompanionFeature("go_home", "oak_door", "screen.companion.feature.go_home",
                    "screen.companion.feature.go_home.hint", "go home",
                    "ve nha go home return home"),
            new CompanionFeature("sit", "oak_stairs", "screen.companion.feature.sit",
                    "screen.companion.feature.sit.hint", "sit down", "ngoi sit nghi"),
            new CompanionFeature("stand_up", "armor_stand", "screen.companion.feature.stand_up",
                    "screen.companion.feature.stand_up.hint", "stand up",
                    "dung day stand up dung len"),
            new CompanionFeature("deposit", "chest", "screen.companion.deposit",
                    "screen.companion.deposit.tooltip", "store resources",
                    "cat tai nguyen vao ruong gui do deposit store resources"),
            new CompanionFeature("chest", "chest", "screen.companion.feature.chest",
                    "screen.companion.feature.chest.hint", "use chest",
                    "ruong chest mo ruong quan ly vat pham"),
            new CompanionFeature("furnace", "furnace", "screen.companion.feature.furnace",
                    "screen.companion.feature.furnace.hint", "use furnace",
                    "lo nung furnace nau quang smelt"),
            new CompanionFeature("place_block", "cobblestone",
                    "screen.companion.feature.place_block",
                    "screen.companion.feature.place_block.hint", "place block",
                    "dat block dat khoi place block xay block"),
            new CompanionFeature("toggle_door", "oak_door", "screen.companion.feature.toggle_door",
                    "screen.companion.feature.toggle_door.hint", "toggle door",
                    "cua mo cua dong cua door"),
            new CompanionFeature("farm", "wheat", "screen.companion.feature.farm",
                    "screen.companion.feature.farm.hint", "farm crops",
                    "trong trot farm harvest thu hoach"),
            new CompanionFeature("ranch", "oak_fence", "screen.companion.feature.ranch",
                    "screen.companion.feature.ranch.hint", "raise animals",
                    "chan nuoi nuoi gia suc nuoi dong vat lam chuong raise animals breed pen"),
            new CompanionFeature("attack", "iron_axe", "screen.companion.feature.attack",
                    "screen.companion.feature.attack.hint", "attack mobs",
                    "tan cong mob attack chien dau quai"),
            new CompanionFeature("pickup", "hopper", "screen.companion.feature.pickup",
                    "screen.companion.feature.pickup.hint", "pick up items",
                    "nhat do pickup items"),
            new CompanionFeature("status", "book", "screen.companion.feature.status",
                    "screen.companion.feature.status.hint", "status",
                    "trang thai status khoe khong"),
            new CompanionFeature("time", "clock", "screen.companion.feature.time",
                    "screen.companion.feature.time.hint", "day or night",
                    "may gio ngay dem time night day"),
            new CompanionFeature("personality", "name_tag", "screen.companion.feature.personality",
                    "screen.companion.feature.personality.hint", "personality",
                    "tinh cach personality")
    );

    public static List<CompanionFeature> all() {
        return ALL;
    }

    /** Rows whose id, command, label or keywords contain the query. */
    public static List<CompanionFeature> search(String query) {
        return search(query, feature -> "");
    }

    /**
     * Live search used by the GUI. Every word typed must prefix-match a word in
     * the row id, command, keywords or the supplied localised label/hint, so the
     * list narrows down with each keystroke instead of needing a full phrase.
     */
    public static List<CompanionFeature> search(String query,
                                                Function<CompanionFeature, String> extraText) {
        String normalized = normalize(query).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").strip();
        if (normalized.isEmpty()) {
            return ALL;
        }
        String[] tokens = normalized.split(" ");
        List<CompanionFeature> matches = new ArrayList<>();
        for (CompanionFeature feature : ALL) {
            String haystack = normalize(feature.id + " " + feature.command + " "
                            + feature.keywords + " " + feature.labelKey + " "
                            + extraText.apply(feature))
                    .replaceAll("[^a-z0-9 ]", " ")
                    .replaceAll("\\s+", " ").strip();
            String[] words = haystack.split(" ");
            boolean allMatch = true;
            for (String token : tokens) {
                boolean hit = false;
                for (String word : words) {
                    if (word.startsWith(token)) {
                        hit = true;
                        break;
                    }
                }
                if (!hit) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                matches.add(feature);
            }
        }
        return matches;
    }

    /** Lowercase, accent-free text so "hoa" also matches "hoà" and "Đào" matches "dao". */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String stripped = Normalizer.normalize(lower, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return stripped.replace('đ', 'd').replaceAll("\\s+", " ").strip();
    }
}
