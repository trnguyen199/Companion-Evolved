package com.example.companion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompanionMod {
    public static final String MOD_ID = "companion";
    public static final Logger LOGGER = LoggerFactory.getLogger("Companion");

    public static void init() {
        LOGGER.info("Companion loaded - right-click your companion to open its orders.");
    }

    private CompanionMod() {
    }
}
