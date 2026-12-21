package com.juancavr6.regibot.controller;

import java.util.Locale;

/**
 * Encounter Poké Ball and Berry selection policy (FR & EN).
 * Never matches Master Ball; strictly separates plain vs Golden Razz and plain vs Silver Pinap.
 */
public final class EncounterPolicy {

    public enum BallType {
        DEFAULT,
        POKE_BALL,
        GREAT_BALL,
        ULTRA_BALL
    }

    public enum BerryType {
        NONE,
        RAZZ,
        PINAP,
        NANAB,
        GOLDEN_RAZZ,
        SILVER_PINAP
    }

    private EncounterPolicy() {}

    /**
     * Checks whether a normalized OCR label inside Pokémon GO's Ball drawer matches the chosen BallType.
     * Explicitly rejects "master" so a Master Ball is never selected automatically.
     */
    public static boolean matchesBallLabel(String rawLabel, BallType ballType) {
        if (ballType == null || ballType == BallType.DEFAULT) return false;
        String norm = TeamRocketPolicy.normalizeOcrText(rawLabel);
        if (norm.isEmpty() || norm.contains("master")) return false;
        switch (ballType) {
            case POKE_BALL:
                return norm.contains("poke ball") || norm.contains("pokeball");
            case GREAT_BALL:
                return norm.contains("super ball") || norm.contains("superball")
                        || norm.contains("great ball") || norm.contains("greatball");
            case ULTRA_BALL:
                return norm.contains("hyper ball") || norm.contains("hyperball")
                        || norm.contains("ultra ball") || norm.contains("ultraball");
            default:
                return false;
        }
    }

    /**
     * Checks whether a normalized OCR label inside Pokémon GO's Berry drawer matches the chosen BerryType.
     * Distinguishes plain Razz/Pinap from Golden Razz / Silver Pinap in both French and English.
     */
    public static boolean matchesBerryLabel(String rawLabel, BerryType berryType) {
        if (berryType == null || berryType == BerryType.NONE) return false;
        String norm = TeamRocketPolicy.normalizeOcrText(rawLabel);
        if (norm.isEmpty()) return false;
        boolean isGolden = norm.contains("dore") || norm.contains("gold");
        boolean isSilver = norm.contains("argent") || norm.contains("silver");
        switch (berryType) {
            case RAZZ:
                return !isGolden && (norm.contains("framby") || norm.contains("razz"));
            case GOLDEN_RAZZ:
                return isGolden && (norm.contains("framby") || norm.contains("razz"));
            case PINAP:
                return !isSilver && (norm.contains("nanana") || norm.contains("pinap"));
            case SILVER_PINAP:
                return isSilver && (norm.contains("nanana") || norm.contains("pinap"));
            case NANAB:
                return !norm.contains("nanana") && norm.contains("nanab");
            default:
                return false;
        }
    }

    public static BallType parseBallType(String raw) {
        if (raw == null) return BallType.DEFAULT;
        try {
            return BallType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BallType.DEFAULT;
        }
    }

    public static BerryType parseBerryType(String raw) {
        if (raw == null) return BerryType.NONE;
        try {
            return BerryType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BerryType.NONE;
        }
    }
}
