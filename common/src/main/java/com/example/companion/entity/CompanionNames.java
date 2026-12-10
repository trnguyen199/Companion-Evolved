package com.example.companion.entity;

import net.minecraft.util.math.random.Random;

import java.util.List;
import java.util.Set;

/**
 * English names handed to freshly spawned companions so every one is
 * easy to tell apart and call by name instead of all showing "Companion".
 */
public final class CompanionNames {
    private static final List<String> POOL = List.of(
            "Alex", "Alice", "Amelia", "Arthur", "Ava", "Blake", "Brooke", "Caleb",
            "Charlie", "Chloe", "Daniel", "Daisy", "Emma", "Ethan", "Felix", "Grace",
            "Harper", "Henry", "Isla", "Jack", "James", "Leo", "Lily", "Lucas",
            "Mason", "Maya", "Noah", "Oliver", "Oscar", "Ruby", "Sophie", "Willow");

    private static final Set<String> LEGACY = Set.of("An", "Bảo", "Bình", "Chi", "Dũng", "Giang", "Hà", "Hải",
            "Hân", "Hiếu", "Hùng", "Khánh", "Lan", "Linh", "Long", "Mai", "Minh", "My", "Nam", "Ngân",
            "Nga", "Phong", "Quân", "Sơn", "Tâm", "Thảo", "Thư", "Trang", "Trung", "Tú", "Vy", "Yến");

    public static boolean isLegacyName(String name) {
        if (LEGACY.contains(name)) { return true; }
        int split = name.lastIndexOf(' ');
        return split > 0 && LEGACY.contains(name.substring(0, split)) && name.substring(split + 1).matches("[0-9]{3}");
    }

    /** Picks a random name that no nearby companion has claimed yet. */
    public static String pick(Random random, Set<String> taken) {
        List<String> free = POOL.stream().filter(name -> !taken.contains(name)).toList();
        if (!free.isEmpty()) {
            return free.get(random.nextInt(free.size()));
        }
        for (int attempt = 0; attempt < 40; attempt++) {
            String candidate = POOL.get(random.nextInt(POOL.size()))
                    + " " + (100 + random.nextInt(900));
            if (!taken.contains(candidate)) {
                return candidate;
            }
        }
        return POOL.get(random.nextInt(POOL.size()));
    }

    public static List<String> pool() {
        return POOL;
    }

    private CompanionNames() {
    }
}
