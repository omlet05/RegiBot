package com.juancavr6.regibot.controller;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java policy for automatic egg incubation after hatching.
 *
 * Rules:
 * - Smallest unincubated eggs go into the Normal / Infinite incubator.
 * - Largest unincubated eggs (>= minDistanceKm, typically 5 km) go into owned Premium incubators.
 * - NEVER tap any shop / buy / coin / pack / box item (FORBIDDEN_SHOP).
 */
public final class EggIncubationPolicy {

    public static final int DEFAULT_PREMIUM_MIN_DISTANCE_KM = 5;

    private static final Pattern EGG_PROGRESS_PATTERN = Pattern.compile(
            "([0-9]+(?:[.,][0-9]+)?)\\s*/\\s*(2|5|7|10|12)(?:[.,]0+)?\\s*km",
            Pattern.CASE_INSENSITIVE);

    private static final Set<Integer> VALID_DISTANCES_KM =
            new HashSet<>(Arrays.asList(2, 5, 7, 10, 12));

    private static final String[] FORBIDDEN_SHOP_KEYWORDS = new String[]{
            "boutique", "shop", "acheter", "buy",
            "piece", "coin", "pack", "boite", "box", "pokecoins"
    };

    private static final String[] NORMAL_INFINITE_KEYWORDS = new String[]{
            "illimite", "infini", "infinite"
    };

    private static final String[] PREMIUM_KEYWORDS = new String[]{
            "super", "incubateur", "incubator", "encore", "left", "restant"
    };

    public enum IncubatorKind {
        NORMAL_INFINITE,
        PREMIUM,
        FORBIDDEN_SHOP,
        UNKNOWN
    }

    public static final class EggSlot {
        public final int index;
        public final int distanceKm;
        public final boolean incubated;

        public EggSlot(int index, int distanceKm, boolean incubated) {
            this.index = index;
            this.distanceKm = distanceKm;
            this.incubated = incubated;
        }

        @Override
        public String toString() {
            return "EggSlot{index=" + index + ", distanceKm=" + distanceKm + ", incubated=" + incubated + "}";
        }
    }

    private EggIncubationPolicy() {}

    /**
     * Normalizes OCR text for egg/incubator screens, expanding French ligatures (œ -> oe)
     * before delegating to {@link TeamRocketPolicy#normalizeOcrText(String)}.
     */
    public static String normalizeText(String raw) {
        if (raw == null) return "";
        String expanded = raw.replace("œ", "oe").replace("Œ", "OE");
        return TeamRocketPolicy.normalizeOcrText(expanded);
    }

    /**
     * Returns true if the OCR text contains any forbidden shop / purchase keyword.
     */
    public static boolean containsForbiddenShopKeyword(String ocrText) {
        String norm = normalizeText(ocrText);
        if (norm.isEmpty()) return false;
        for (String kw : FORBIDDEN_SHOP_KEYWORDS) {
            if (norm.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Verifies the Eggs tab label on the top bar (FR "ŒUFS" / "OEUFS" or EN "EGGS").
     */
    public static boolean isEggsTabLabel(String ocrText) {
        String norm = normalizeText(ocrText);
        return norm.contains("oeufs") || norm.contains("eggs");
    }

    /**
     * Verifies the green Incubate button label while rejecting any shop/purchase text.
     */
    public static boolean isIncubateButtonLabel(String ocrText) {
        if (ocrText == null || containsForbiddenShopKeyword(ocrText)) return false;
        String norm = normalizeText(ocrText);
        return norm.contains("incuber") || norm.contains("incubate");
    }

    /**
     * Parses an egg distance label like "0 / 2 km", "0/5 km", "0 / 7 km", "1.2 / 10 km", "0 / 12 km".
     * Returns one of {2, 5, 7, 10, 12}, or -1 if unreadable.
     */
    public static int parseEggDistanceKm(String ocrText) {
        if (ocrText == null || ocrText.trim().isEmpty()) return -1;
        Matcher m = EGG_PROGRESS_PATTERN.matcher(ocrText.toLowerCase(Locale.ROOT));
        if (!m.find()) return -1;
        try {
            int dist = Integer.parseInt(m.group(2));
            return VALID_DISTANCES_KM.contains(dist) ? dist : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Returns true when the egg distance is readable AND the progress before '/' is 0 (0, 0.0, 0,0).
     */
    public static boolean isUnincubatedLabel(String ocrText) {
        if (ocrText == null || ocrText.trim().isEmpty()) return false;
        Matcher m = EGG_PROGRESS_PATTERN.matcher(ocrText.toLowerCase(Locale.ROOT));
        if (!m.find()) return false;
        try {
            int dist = Integer.parseInt(m.group(2));
            if (!VALID_DISTANCES_KM.contains(dist)) return false;
            double progress = Double.parseDouble(m.group(1).replace(',', '.'));
            return progress == 0.0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Classifies an incubator carousel label.
     * FORBIDDEN_SHOP is always checked FIRST so shop/buy entries can never be tapped.
     */
    public static IncubatorKind classifyIncubatorLabel(String ocrText) {
        if (ocrText == null || ocrText.trim().isEmpty()) {
            return IncubatorKind.UNKNOWN;
        }
        if (containsForbiddenShopKeyword(ocrText)) {
            return IncubatorKind.FORBIDDEN_SHOP;
        }
        String norm = normalizeText(ocrText);
        if (ocrText.contains("∞") || norm.equals("oo")) {
            return IncubatorKind.NORMAL_INFINITE;
        }
        for (String kw : NORMAL_INFINITE_KEYWORDS) {
            if (norm.contains(kw)) {
                return IncubatorKind.NORMAL_INFINITE;
            }
        }
        for (String kw : PREMIUM_KEYWORDS) {
            if (norm.contains(kw)) {
                return IncubatorKind.PREMIUM;
            }
        }
        return IncubatorKind.UNKNOWN;
    }

    /**
     * Picks the index of the unincubated egg with the SMALLEST valid distanceKm
     * (for the Normal / Infinite incubator), or -1 if none.
     */
    public static int pickSmallestEggIndex(List<EggSlot> eggs) {
        if (eggs == null || eggs.isEmpty()) return -1;
        int bestIdx = -1;
        int bestDist = Integer.MAX_VALUE;
        for (EggSlot egg : eggs) {
            if (egg == null || egg.incubated || egg.distanceKm <= 0) continue;
            if (egg.distanceKm < bestDist) {
                bestDist = egg.distanceKm;
                bestIdx = egg.index;
            }
        }
        return bestIdx;
    }

    /**
     * Picks the index of the unincubated egg with the LARGEST valid distanceKm >= minDistanceKm
     * (for owned Premium incubators), or -1 if none.
     */
    public static int pickLargestEggIndex(List<EggSlot> eggs, int minDistanceKm) {
        if (eggs == null || eggs.isEmpty()) return -1;
        int bestIdx = -1;
        int bestDist = -1;
        for (EggSlot egg : eggs) {
            if (egg == null || egg.incubated || egg.distanceKm <= 0) continue;
            if (egg.distanceKm >= minDistanceKm && egg.distanceKm > bestDist) {
                bestDist = egg.distanceKm;
                bestIdx = egg.index;
            }
        }
        return bestIdx;
    }
}
