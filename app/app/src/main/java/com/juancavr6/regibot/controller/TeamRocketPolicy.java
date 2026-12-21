package com.juancavr6.regibot.controller;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Team GO Rocket taunt matching (EN & FR, 2025-2026), counter-type selection,
 * and Protect Shield policy.
 */
public class TeamRocketPolicy {

    public enum RocketOpponentType {
        NORMAL, FIRE, WATER, GRASS, ELECTRIC, ICE, FIGHTING, POISON,
        GROUND, FLYING, PSYCHIC, BUG, ROCK, GHOST, DRAGON, DARK, STEEL, FAIRY,
        TYPELESS_SNORLAX, DECOY, LEADER_ARLO, LEADER_CLIFF, LEADER_SIERRA, BOSS_GIOVANNI, UNKNOWN
    }

    public enum ShieldPolicy {
        ALWAYS,
        LEADERS_ONLY,
        NEVER
    }

    public static final class TauntRule {
        public final RocketOpponentType opponentType;
        public final String[] normalizedKeywords;
        public final String[] counterTypes;

        public TauntRule(RocketOpponentType opponentType, String[] normalizedKeywords, String[] counterTypes) {
            this.opponentType = opponentType;
            this.normalizedKeywords = normalizedKeywords;
            this.counterTypes = counterTypes;
        }
    }

    private static final List<TauntRule> TAUNT_RULES = Arrays.asList(
            new TauntRule(RocketOpponentType.NORMAL,
                    new String[]{"normal does not mean weak", "normal ne veut pas dire faible"},
                    new String[]{"FIGHTING"}),
            new TauntRule(RocketOpponentType.FIRE,
                    new String[]{"fire breath", "soufflent le feu", "souffle de feu"},
                    new String[]{"WATER", "GROUND", "ROCK"}),
            new TauntRule(RocketOpponentType.WATER,
                    new String[]{"waters are treacherous", "eaux sont dangereuses", "eaux sont traitresses", "ces eaux sont"},
                    new String[]{"ELECTRIC", "GRASS"}),
            new TauntRule(RocketOpponentType.GRASS,
                    new String[]{"tangle with us", "approche pas de nous", "frotte pas a nous"},
                    new String[]{"FIRE", "ICE", "FLYING", "POISON", "BUG"}),
            new TauntRule(RocketOpponentType.ELECTRIC,
                    new String[]{"ready to be shocked", "pret pour un choc", "electrise"},
                    new String[]{"GROUND"}),
            new TauntRule(RocketOpponentType.ICE,
                    new String[]{"frozen in your tracks", "geler sur place", "figes sur place", "vas geler"},
                    new String[]{"FIRE", "FIGHTING", "ROCK", "STEEL"}),
            new TauntRule(RocketOpponentType.FIGHTING,
                    new String[]{"buff physique", "mes biscoteaux", "physique de dur", "mes muscles"},
                    new String[]{"FLYING", "PSYCHIC", "FAIRY"}),
            new TauntRule(RocketOpponentType.POISON,
                    new String[]{"coiled and ready to strike", "pret a bondir", "enroule et pret", "enroules et prets"},
                    new String[]{"GROUND", "PSYCHIC"}),
            new TauntRule(RocketOpponentType.GROUND,
                    new String[]{"defeated into the ground", "mordre la poussiere", "reduire en poussiere"},
                    new String[]{"WATER", "GRASS", "ICE"}),
            new TauntRule(RocketOpponentType.FLYING,
                    new String[]{"flying type pokemon", "pokemon de type vol", "type vol"},
                    new String[]{"ELECTRIC", "ICE", "ROCK"}),
            new TauntRule(RocketOpponentType.PSYCHIC,
                    new String[]{"scared of psychics", "peur des kinesistes", "pouvoirs occultes", "pouvoirs psychiques"},
                    new String[]{"DARK", "GHOST", "BUG"}),
            new TauntRule(RocketOpponentType.BUG,
                    new String[]{"super bug pokemon", "pokemon insecte", "super insecte"},
                    new String[]{"FIRE", "FLYING", "ROCK"}),
            new TauntRule(RocketOpponentType.ROCK,
                    new String[]{"lets rock and roll", "rock and roll", "rocknroll", "decrocher", "faire du rock"},
                    new String[]{"FIGHTING", "GROUND", "WATER", "GRASS", "STEEL"}),
            new TauntRule(RocketOpponentType.GHOST,
                    new String[]{"kekeke", "ke ke ke"},
                    new String[]{"GHOST", "DARK"}),
            new TauntRule(RocketOpponentType.DRAGON,
                    new String[]{"howd that sound", "raaaahhh", "cetait bien", "rugissement"},
                    new String[]{"ICE", "DRAGON", "FAIRY"}),
            new TauntRule(RocketOpponentType.DARK,
                    new String[]{"light there is also shadow", "y a de la lumiere", "ombre aussi"},
                    new String[]{"FIGHTING", "FAIRY", "BUG"}),
            new TauntRule(RocketOpponentType.STEEL,
                    new String[]{"iron will", "volonte de fer", "taille dans le fer"},
                    new String[]{"FIRE", "FIGHTING", "GROUND"}),
            new TauntRule(RocketOpponentType.FAIRY,
                    new String[]{"my cute pokemon", "adorables pokemon", "mignons pokemon"},
                    new String[]{"STEEL", "POISON"}),
            new TauntRule(RocketOpponentType.TYPELESS_SNORLAX,
                    new String[]{"winning is for winners", "ready to be defeated", "already won",
                            "la gagne cest pour les gagnants", "pret pour la defaite", "gagne davance", "jai deja gagne"},
                    new String[]{"FIGHTING"}),
            new TauntRule(RocketOpponentType.DECOY,
                    new String[]{"fooled ya twerp", "bien tente gamin", "bien essaye gamin", "je tai bien eu"},
                    new String[]{"FIGHTING", "PSYCHIC"}),
            new TauntRule(RocketOpponentType.LEADER_ARLO,
                    new String[]{"arlo", "learn your place", "friend of candela", "retarder lineluctable"},
                    new String[]{"GROUND", "FIRE", "DARK"}),
            new TauntRule(RocketOpponentType.LEADER_CLIFF,
                    new String[]{"cliff", "battlings my game", "face a ma puissance"},
                    new String[]{"WATER", "FIGHTING", "GRASS"}),
            new TauntRule(RocketOpponentType.LEADER_SIERRA,
                    new String[]{"sierra", "match my skill", "walk away from dear"},
                    new String[]{"FAIRY", "ELECTRIC", "FIRE"}),
            new TauntRule(RocketOpponentType.BOSS_GIOVANNI,
                    new String[]{"giovanni", "tolerate your interference", "criminal enterprise", "veritable pouvoir"},
                    new String[]{"FIGHTING", "GROUND", "FAIRY"})
    );

    public static String normalizeOcrText(String raw) {
        if (raw == null) return "";
        String nfd = Normalizer.normalize(raw, Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("['’]", "")
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static RocketOpponentType matchTaunt(String rawOcrText) {
        String norm = normalizeOcrText(rawOcrText);
        if (norm.isEmpty()) return RocketOpponentType.UNKNOWN;
        String compact = norm.replace(" ", "");
        if (compact.contains("kekeke")) return RocketOpponentType.GHOST;

        for (TauntRule rule : TAUNT_RULES) {
            for (String keyword : rule.normalizedKeywords) {
                if (norm.contains(keyword)) {
                    return rule.opponentType;
                }
            }
        }
        return RocketOpponentType.UNKNOWN;
    }

    public static String[] recommendedCounters(RocketOpponentType type) {
        for (TauntRule rule : TAUNT_RULES) {
            if (rule.opponentType == type) return rule.counterTypes;
        }
        return new String[]{"FIGHTING"};
    }

    /**
     * Maps a counter type name (e.g. "FIGHTING", "FIRE") to its localized Pokémon GO search keyword
     * (French when device locale is fr, otherwise English).
     */
    public static String counterSearchTerm(String counterType, Locale locale) {
        boolean isFr = locale != null && "fr".equalsIgnoreCase(locale.getLanguage());
        if (counterType == null) return isFr ? "combat" : "fighting";
        switch (counterType.toUpperCase(Locale.ROOT)) {
            case "FIGHTING": return isFr ? "combat" : "fighting";
            case "FIRE":     return isFr ? "feu" : "fire";
            case "WATER":    return isFr ? "eau" : "water";
            case "GRASS":    return isFr ? "plante" : "grass";
            case "ELECTRIC": return isFr ? "electrik" : "electric";
            case "ICE":      return isFr ? "glace" : "ice";
            case "POISON":   return "poison";
            case "GROUND":   return isFr ? "sol" : "ground";
            case "FLYING":   return isFr ? "vol" : "flying";
            case "PSYCHIC":  return isFr ? "psy" : "psychic";
            case "BUG":      return isFr ? "insecte" : "bug";
            case "ROCK":     return isFr ? "roche" : "rock";
            case "GHOST":    return isFr ? "spectre" : "ghost";
            case "DRAGON":   return "dragon";
            case "DARK":     return isFr ? "tenebres" : "dark";
            case "STEEL":    return isFr ? "acier" : "steel";
            case "FAIRY":    return isFr ? "fee" : "fairy";
            default:         return isFr ? "combat" : "fighting";
        }
    }

    /**
     * Builds a Pokémon GO search query matching the top counter type(s), sorted by highest CP.
     * Example (FR, Bug Grunt): "feu,vol,roche"
     */
    public static String buildCounterSearchQuery(RocketOpponentType opponentType, Locale locale) {
        String[] counters = recommendedCounters(opponentType);
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(counters.length, 2);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(",");
            sb.append(counterSearchTerm(counters[i], locale));
        }
        return sb.toString();
    }

    /**
     * Checks whether a saved Battle Party title (OCR'd from rocketPartyScreen) matches one of
     * the recommended counter types (FR or EN) for the detected Rocket opponent.
     * Example: title "Feu / Fire" or "Rocket Eau" matches counter "FIRE" or "WATER".
     */
    public static boolean partyNameMatchesCounters(String rawPartyTitle, RocketOpponentType opponentType) {
        if (opponentType == null || opponentType == RocketOpponentType.UNKNOWN) return false;
        String norm = normalizeOcrText(rawPartyTitle);
        if (norm.isEmpty()) return false;
        String[] tokens = norm.split(" ");
        String[] counters = recommendedCounters(opponentType);
        for (String counter : counters) {
            String fr = counterSearchTerm(counter, Locale.FRENCH);
            String en = counterSearchTerm(counter, Locale.ENGLISH);
            for (String tok : tokens) {
                if (tok.equals(fr) || tok.equals(en)) {
                    return true;
                }
                // Handle FR "electrique" spelling variant alongside PoGO's "electrik"
                if ("ELECTRIC".equals(counter) && ("electrique".equals(tok) || "elec".equals(tok))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isLeaderOrBoss(RocketOpponentType type) {
        return type == RocketOpponentType.LEADER_ARLO
                || type == RocketOpponentType.LEADER_CLIFF
                || type == RocketOpponentType.LEADER_SIERRA
                || type == RocketOpponentType.BOSS_GIOVANNI;
    }

    public static boolean shouldUseShield(ShieldPolicy policy, RocketOpponentType opponent, int shieldsRemaining) {
        if (shieldsRemaining <= 0 || policy == ShieldPolicy.NEVER) return false;
        if (policy == ShieldPolicy.ALWAYS) return true;
        return isLeaderOrBoss(opponent) || opponent == RocketOpponentType.TYPELESS_SNORLAX;
    }
}
