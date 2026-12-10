package com.example.companion.entity;

import net.minecraft.util.math.random.Random;

/** A small set of personalities that colour greetings, idle small talk and proactive lines. */
public enum CompanionPersonality {
    CHEERFUL("cheerful"),
    CALM("calm"),
    BOLD("bold"),
    CURIOUS("curious");

    private final String id;

    CompanionPersonality(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "companion.personality." + id;
    }

    public String greeting(String name, boolean vietnamese) {
        return switch (this) {
            case CHEERFUL -> vietnamese
                    ? "Chào bạn! " + name + " đây, hôm nay mình đi đâu nhỉ?"
                    : "Hi there! " + name + " reporting for adventure. Where to?";
            case CALM -> vietnamese
                    ? "Chào bạn. " + name + " vẫn ở đây khi bạn cần."
                    : "Hello. " + name + " is here whenever you need me.";
            case BOLD -> vietnamese
                    ? "Chào! " + name + " sẵn sàng chiến đấu và làm việc."
                    : "Hey! " + name + " is ready to fight and work.";
            default -> vietnamese
                    ? "Chào bạn! " + name + " đang tò mò muốn khám phá vùng này."
                    : "Hello! " + name + " is curious about this area.";
        };
    }

    public String idleLine(String name, boolean vietnamese, Random random) {
        int pick = random.nextInt(4);
        if (vietnamese) {
            return switch (pick) {
                case 0 -> "Trời đẹp thế này, mình cùng đi dạo nhé?";
                case 1 -> "Tôi đang canh chừng quanh đây, bạn cứ làm việc đi.";
                case 2 -> "Nếu cần tôi làm gì, gõ lệnh trong tab Khác nhé.";
                default -> "Tôi vẫn nhớ những gì bạn dặn lúc trước.";
            };
        }
        return switch (pick) {
            case 0 -> "Lovely weather. Shall we take a walk?";
            case 1 -> "I am keeping an eye on the area, carry on.";
            case 2 -> "Need anything? Try the More tab in my orders.";
            default -> "I still remember what you told me earlier.";
        };
    }

    public String nightLine(boolean vietnamese) {
        return switch (this) {
            case CHEERFUL -> vietnamese
                    ? "Trời tối rồi, mình tìm chỗ ngủ hoặc đốt đuốc nhé?"
                    : "It is night. Shall we find a bed or light a torch?";
            case CALM -> vietnamese
                    ? "Trời đã tối, tôi sẽ cảnh giác hơn."
                    : "It is dark now. I will stay alert.";
            case BOLD -> vietnamese
                    ? "Đêm xuống rồi. Quái vật ra là tôi xử lý."
                    : "Nightfall. Let the monsters come.";
            default -> vietnamese
                    ? "Đêm rồi, tôi tò mò không biết quanh đây có gì."
                    : "Night already. I wonder what is hiding nearby.";
        };
    }

    public String thanksLine(boolean vietnamese) {
        return switch (this) {
            case CHEERFUL -> vietnamese ? "Không có gì! Giúp bạn là niềm vui của tôi."
                    : "You are welcome! Helping you makes my day.";
            case CALM -> vietnamese ? "Không có gì đâu." : "No trouble at all.";
            case BOLD -> vietnamese ? "Chuyện nhỏ! Cứ giao việc khó cho tôi."
                    : "All in a day's work. Give me the hard jobs.";
            default -> vietnamese ? "Ồ, tôi học được nhiều từ bạn đấy."
                    : "Oh, I learn a lot from you too.";
        };
    }

    public static CompanionPersonality byId(String id) {
        for (CompanionPersonality personality : values()) {
            if (personality.id.equalsIgnoreCase(id)) {
                return personality;
            }
        }
        return CHEERFUL;
    }

    public static CompanionPersonality random(Random random) {
        CompanionPersonality[] values = values();
        return values[random.nextInt(values.length)];
    }
}
