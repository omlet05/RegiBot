package com.juancavr6.regibot;

import com.juancavr6.regibot.controller.EggIncubationPolicy;
import com.juancavr6.regibot.controller.EggIncubationPolicy.EggSlot;
import com.juancavr6.regibot.controller.EggIncubationPolicy.IncubatorKind;
import com.juancavr6.regibot.controller.EncounterPolicy;
import com.juancavr6.regibot.controller.EncounterPolicy.BallType;
import com.juancavr6.regibot.controller.EncounterPolicy.BerryType;
import com.juancavr6.regibot.controller.GiftPolicy;
import com.juancavr6.regibot.controller.TeamRocketPolicy;
import com.juancavr6.regibot.controller.TeamRocketPolicy.RocketOpponentType;
import com.juancavr6.regibot.controller.TeamRocketPolicy.ShieldPolicy;
import com.juancavr6.regibot.executor.ThrowPathBuilder;
import com.juancavr6.regibot.ml.RocketAnalyzer;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;

public class PolicyUnitTest {

    @Test
    public void rocketTaunts_matchFrenchAndEnglishWithApostrophes() {
        assertEquals(RocketOpponentType.BUG,
                TeamRocketPolicy.matchTaunt("Montre-lui ce que les Pokémon Insecte ont dans le ventre !"));
        assertEquals(RocketOpponentType.ROCK,
                TeamRocketPolicy.matchTaunt("Let's rock and roll!"));
        assertEquals(RocketOpponentType.ROCK,
                TeamRocketPolicy.matchTaunt("On va décrocher un coup gagnant !"));
        assertEquals(RocketOpponentType.DRAGON,
                TeamRocketPolicy.matchTaunt("ROAR! ...How'd that sound?"));
        assertEquals(RocketOpponentType.DRAGON,
                TeamRocketPolicy.matchTaunt("RAAAHHH ! ... C'était bien ?"));
        assertEquals(RocketOpponentType.TYPELESS_SNORLAX,
                TeamRocketPolicy.matchTaunt("La gagne, c'est pour les gagnants !"));
        assertEquals(RocketOpponentType.TYPELESS_SNORLAX,
                TeamRocketPolicy.matchTaunt("C'est gagné d'avance !"));
        assertEquals(RocketOpponentType.LEADER_ARLO,
                TeamRocketPolicy.matchTaunt("Tu ne fais que retarder l'inéluctable !"));
        assertEquals(RocketOpponentType.LEADER_CLIFF,
                TeamRocketPolicy.matchTaunt("Battling's my game!"));
        assertEquals(RocketOpponentType.GHOST,
                TeamRocketPolicy.matchTaunt("Ke...ke...ke...ke...ke...ke!"));
        assertEquals(RocketOpponentType.GRASS,
                TeamRocketPolicy.matchTaunt("Ne t'approche pas de nous !"));
        assertEquals(RocketOpponentType.STEEL,
                TeamRocketPolicy.matchTaunt("Aucune chance face à ma volonté de fer !"));
        assertEquals(RocketOpponentType.UNKNOWN,
                TeamRocketPolicy.matchTaunt("Sbire : Hé, p'tite tête ! Qu'est-ce tu fais là ?"));
    }

    @Test
    public void rocketPartyMatching_usesWholeWordsAndLocalizedTypes() {
        // Bug is countered by FIRE, FLYING, ROCK
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Rocket Feu", RocketOpponentType.BUG));
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Fire / Rock", RocketOpponentType.BUG));
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Vol", RocketOpponentType.BUG));
        assertFalse(TeamRocketPolicy.partyNameMatchesCounters("Équipe précédente", RocketOpponentType.BUG));
        // Whole-word guard: "vol" must NOT match "revolution", "sol" must NOT match "absol"
        assertFalse(TeamRocketPolicy.partyNameMatchesCounters("Révolution", RocketOpponentType.BUG));
        assertFalse(TeamRocketPolicy.partyNameMatchesCounters("Absol Team", RocketOpponentType.ELECTRIC));
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Équipe Sol", RocketOpponentType.ELECTRIC));
        // Water countered by ELECTRIC / GRASS
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Électrique", RocketOpponentType.WATER));
        assertTrue(TeamRocketPolicy.partyNameMatchesCounters("Plante", RocketOpponentType.WATER));
    }

    @Test
    public void rocketSearchQuery_andShieldPolicy() {
        assertEquals("feu,vol", TeamRocketPolicy.buildCounterSearchQuery(RocketOpponentType.BUG, Locale.FRENCH));
        assertEquals("fire,flying", TeamRocketPolicy.buildCounterSearchQuery(RocketOpponentType.BUG, Locale.ENGLISH));

        assertTrue(TeamRocketPolicy.shouldUseShield(ShieldPolicy.ALWAYS, RocketOpponentType.BUG, 2));
        assertFalse(TeamRocketPolicy.shouldUseShield(ShieldPolicy.ALWAYS, RocketOpponentType.BUG, 0));
        assertFalse(TeamRocketPolicy.shouldUseShield(ShieldPolicy.NEVER, RocketOpponentType.LEADER_ARLO, 2));
        assertFalse(TeamRocketPolicy.shouldUseShield(ShieldPolicy.LEADERS_ONLY, RocketOpponentType.BUG, 2));
        assertTrue(TeamRocketPolicy.shouldUseShield(ShieldPolicy.LEADERS_ONLY, RocketOpponentType.LEADER_ARLO, 1));
        assertTrue(TeamRocketPolicy.shouldUseShield(ShieldPolicy.LEADERS_ONLY, RocketOpponentType.TYPELESS_SNORLAX, 1));
    }

    @Test
    public void giftPolicy_protectsAllFriendshipLevelUps() {
        assertTrue(GiftPolicy.wouldLevelUp(0, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertFalse(GiftPolicy.wouldLevelUp(3000, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertTrue(GiftPolicy.wouldLevelUp(7000, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertTrue(GiftPolicy.wouldLevelUp(47000, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertTrue(GiftPolicy.wouldLevelUp(97000, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertTrue(GiftPolicy.wouldLevelUp(147000, GiftPolicy.XP_PER_GIFT_INTERACTION));
        assertFalse(GiftPolicy.wouldLevelUp(150000, GiftPolicy.XP_PER_GIFT_INTERACTION));
    }

    @Test
    public void encounterPolicy_matchesBallsAndBerriesSafely() {
        // Never matches Master Ball
        assertFalse(EncounterPolicy.matchesBallLabel("Master Ball", BallType.POKE_BALL));
        assertFalse(EncounterPolicy.matchesBallLabel("Master Ball", BallType.GREAT_BALL));
        assertFalse(EncounterPolicy.matchesBallLabel("Master Ball", BallType.ULTRA_BALL));

        assertTrue(EncounterPolicy.matchesBallLabel("Poké Ball", BallType.POKE_BALL));
        assertTrue(EncounterPolicy.matchesBallLabel("Super Ball", BallType.GREAT_BALL));
        assertTrue(EncounterPolicy.matchesBallLabel("Great Ball", BallType.GREAT_BALL));
        assertTrue(EncounterPolicy.matchesBallLabel("Hyper Ball", BallType.ULTRA_BALL));
        assertTrue(EncounterPolicy.matchesBallLabel("Ultra Ball", BallType.ULTRA_BALL));

        // Plain vs Golden Razz and plain vs Silver Pinap
        assertTrue(EncounterPolicy.matchesBerryLabel("Baie Framby", BerryType.RAZZ));
        assertFalse(EncounterPolicy.matchesBerryLabel("Baie Framby dorée", BerryType.RAZZ));
        assertTrue(EncounterPolicy.matchesBerryLabel("Baie Framby dorée", BerryType.GOLDEN_RAZZ));
        assertTrue(EncounterPolicy.matchesBerryLabel("Golden Razz Berry", BerryType.GOLDEN_RAZZ));

        assertTrue(EncounterPolicy.matchesBerryLabel("Baie Nanana", BerryType.PINAP));
        assertFalse(EncounterPolicy.matchesBerryLabel("Baie Nanana argentée", BerryType.PINAP));
        assertTrue(EncounterPolicy.matchesBerryLabel("Baie Nanana argentée", BerryType.SILVER_PINAP));
        assertTrue(EncounterPolicy.matchesBerryLabel("Silver Pinap Berry", BerryType.SILVER_PINAP));

        assertTrue(EncounterPolicy.matchesBerryLabel("Baie Nanab", BerryType.NANAB));
        assertFalse(EncounterPolicy.matchesBerryLabel("Baie Nanana", BerryType.NANAB));
    }

    @Test
    public void rocketPokestopHsvHelpers_matchDarkCubeAndRedAccentConservatively() {
        // Dark/black PokéStop cube or disc pixels (including slight Twilight tint)
        assertTrue(RocketAnalyzer.isRocketDarkPixel(0f, 0.2f, 0.12f));
        assertTrue(RocketAnalyzer.isRocketDarkPixel(20f, 0.50f, 0.25f));
        assertFalse(RocketAnalyzer.isRocketDarkPixel(200f, 0.70f, 0.80f)); // bright blue stop
        assertFalse(RocketAnalyzer.isRocketDarkPixel(15f, 0.80f, 0.25f));  // saturated dark red/brown

        // Bright red/orange Team GO Rocket "R" accent (wraps across 0/360 and tolerates Twilight)
        assertTrue(RocketAnalyzer.isRocketRedAccentPixel(4f, 0.85f, 0.85f));
        assertTrue(RocketAnalyzer.isRocketRedAccentPixel(24f, 0.70f, 0.75f));
        assertTrue(RocketAnalyzer.isRocketRedAccentPixel(350f, 0.80f, 0.70f));
        assertFalse(RocketAnalyzer.isRocketRedAccentPixel(200f, 0.80f, 0.85f)); // blue PokéStop
        assertFalse(RocketAnalyzer.isRocketRedAccentPixel(12f, 0.30f, 0.75f));  // pale Twilight white

        // Color-count validation rejects normal stops (no red accent / no dark cube) and accepts Rocket stops
        assertTrue(RocketAnalyzer.isRocketStopColorMatch(10, 4, 100));
        assertFalse(RocketAnalyzer.isRocketStopColorMatch(2, 4, 100));   // too few dark pixels
        assertFalse(RocketAnalyzer.isRocketStopColorMatch(15, 2, 100));  // too few red R pixels
        assertFalse(RocketAnalyzer.isRocketStopColorMatch(5, 5, 100));   // below minimum darkHits=6
        assertFalse(RocketAnalyzer.isRocketStopColorMatch(10, 4, 0));    // empty sample guard
    }

    @Test
    public void throwPathBuilder_preservesStraightAndClearsFastCatchDrawerForCurveball() {
        int w = 1080;
        int h = 2404;
        float startX = w / 2f;
        float startY = h * 0.91f;
        float finalX = w * 0.50f;
        float finalY = startY - (h * 0.54f);
        float drawerHoldX = w * ThrowPathBuilder.FAST_CATCH_DRAWER_HOLD_X_RATIO;

        // Straight throw keeps duration unchanged (clamped >= 100ms)
        ThrowPathBuilder.ThrowSpec straight = ThrowPathBuilder.buildSpec(
                startX, startY, finalX, finalY, w, h, 180L, false);
        assertFalse(straight.curveball);
        assertEquals(180L, straight.durationMs);
        assertEquals(100L, ThrowPathBuilder.computeDurationMs(50L, false));
        assertEquals(30L + 180L + 550L, ThrowPathBuilder.computeFastCatchHoldDurationMs(30L, straight.durationMs));

        // Curveball scales duration cleanly and keeps wind-up well clear of Fast Catch drawer hold
        ThrowPathBuilder.ThrowSpec curved = ThrowPathBuilder.buildSpec(
                startX, startY, finalX, finalY, w, h, 180L, true);
        assertTrue(curved.curveball);
        assertEquals(360L, curved.durationMs);
        assertEquals(320L, ThrowPathBuilder.computeDurationMs(100L, true));
        assertEquals(30L + 360L + 550L, ThrowPathBuilder.computeFastCatchHoldDurationMs(30L, curved.durationMs));

        float maxWindupX = curved.maxWindupX();
        assertTrue("Wind-up must stay <= 0.68w (was " + maxWindupX + ")",
                maxWindupX <= w * ThrowPathBuilder.WINDUP_MAX_X_RATIO + 0.01f);
        assertTrue("Wind-up must stay strictly left of drawerHoldX (" + drawerHoldX + ")",
                maxWindupX < drawerHoldX - w * 0.08f);
        // Wind-up goes left first (clockwise), then releases UP-and-LEFT (calibrated live via
        // 8fps screenrecord: previous rightward release kicked ball to x=0.68w past Arbok's right cheek).
        assertTrue(curved.w1c1x < startX);
        assertTrue(curved.finalX < finalX);
        assertTrue(curved.finalX >= w * ThrowPathBuilder.WINDUP_MIN_X_RATIO - 0.01f);
        assertTrue(curved.rc1x <= w * ThrowPathBuilder.WINDUP_MAX_X_RATIO + 0.01f);
        assertEquals(finalY, curved.finalY, 0.01f);

        // Even with a right-shifted saved Pokéball coord, wind-up remains clamped clear of drawerHoldX
        ThrowPathBuilder.ThrowSpec shifted = ThrowPathBuilder.buildSpec(
                w * 0.66f, startY, finalX, finalY, w, h, 180L, true);
        assertTrue(shifted.maxWindupX() <= w * ThrowPathBuilder.WINDUP_MAX_X_RATIO + 0.01f);
        assertTrue(shifted.maxWindupX() < drawerHoldX - w * 0.08f);
    }

    @Test
    public void eggIncubationPolicy_parsesDistancesAndIncubationState() {
        assertEquals(2, EggIncubationPolicy.parseEggDistanceKm("0 / 2 km"));
        assertEquals(5, EggIncubationPolicy.parseEggDistanceKm("0/5 km"));
        assertEquals(7, EggIncubationPolicy.parseEggDistanceKm("0,0 / 7 km"));
        assertEquals(10, EggIncubationPolicy.parseEggDistanceKm("0.0 / 10 km"));
        assertEquals(12, EggIncubationPolicy.parseEggDistanceKm("0 / 12 km"));
        assertEquals(5, EggIncubationPolicy.parseEggDistanceKm("1,8 / 5 km"));
        assertEquals(10, EggIncubationPolicy.parseEggDistanceKm("4.2/10km"));
        assertEquals(-1, EggIncubationPolicy.parseEggDistanceKm(""));
        assertEquals(-1, EggIncubationPolicy.parseEggDistanceKm("0 / 3 km"));
        assertEquals(-1, EggIncubationPolicy.parseEggDistanceKm("ŒUFS"));

        assertTrue(EggIncubationPolicy.isUnincubatedLabel("0 / 2 km"));
        assertTrue(EggIncubationPolicy.isUnincubatedLabel("0/5 km"));
        assertTrue(EggIncubationPolicy.isUnincubatedLabel("0,0 / 10 km"));
        assertTrue(EggIncubationPolicy.isUnincubatedLabel("0.0 / 12 km"));
        assertFalse(EggIncubationPolicy.isUnincubatedLabel("0,5 / 2 km"));
        assertFalse(EggIncubationPolicy.isUnincubatedLabel("1.2 / 5 km"));
        assertFalse(EggIncubationPolicy.isUnincubatedLabel("unreadable"));

        assertTrue(EggIncubationPolicy.isEggsTabLabel("ŒUFS"));
        assertTrue(EggIncubationPolicy.isEggsTabLabel("OEUFS"));
        assertTrue(EggIncubationPolicy.isEggsTabLabel("EGGS"));
        assertFalse(EggIncubationPolicy.isEggsTabLabel("POKÉMON"));

        assertTrue(EggIncubationPolicy.isIncubateButtonLabel("INCUBER"));
        assertTrue(EggIncubationPolicy.isIncubateButtonLabel("INCUBATE"));
        assertFalse(EggIncubationPolicy.isIncubateButtonLabel("Acheter incubateur"));
    }

    @Test
    public void eggIncubationPolicy_classifiesIncubatorsAndBlocksShopStrictly() {
        // FORBIDDEN_SHOP must always win over incubator keywords
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Boutique"));
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Shop"));
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Acheter un Super Incubateur"));
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Buy Incubator 150 coins"));
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Boîte pack 200 pièces"));
        assertEquals(IncubatorKind.FORBIDDEN_SHOP, EggIncubationPolicy.classifyIncubatorLabel("Box 150 PokéCoins"));

        // Normal / Infinite incubator
        assertEquals(IncubatorKind.NORMAL_INFINITE, EggIncubationPolicy.classifyIncubatorLabel("Incubateur illimité"));
        assertEquals(IncubatorKind.NORMAL_INFINITE, EggIncubationPolicy.classifyIncubatorLabel("Infinite Incubator"));
        assertEquals(IncubatorKind.NORMAL_INFINITE, EggIncubationPolicy.classifyIncubatorLabel("Infini"));
        assertEquals(IncubatorKind.NORMAL_INFINITE, EggIncubationPolicy.classifyIncubatorLabel("∞"));

        // Owned Premium incubator
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("Super Incubateur"));
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("Incubateur"));
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("Incubator x2"));
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("ENCORE 1"));
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("ENCORE 2"));
        assertEquals(IncubatorKind.PREMIUM, EggIncubationPolicy.classifyIncubatorLabel("1 LEFT"));
        assertEquals(IncubatorKind.NORMAL_INFINITE, EggIncubationPolicy.classifyIncubatorLabel("oo"));

        assertEquals(IncubatorKind.UNKNOWN, EggIncubationPolicy.classifyIncubatorLabel(""));
        assertEquals(IncubatorKind.UNKNOWN, EggIncubationPolicy.classifyIncubatorLabel("Annuler"));
    }

    @Test
    public void eggIncubationPolicy_picksSmallestForNormalAndLargestForPremium() {
        List<EggSlot> eggs = Arrays.asList(
                new EggSlot(0, 12, true),   // already incubated -> ignored
                new EggSlot(1, 5, false),
                new EggSlot(2, 2, false),
                new EggSlot(3, 10, false),
                new EggSlot(4, 7, false)
        );
        assertEquals(2, EggIncubationPolicy.pickSmallestEggIndex(eggs));
        assertEquals(3, EggIncubationPolicy.pickLargestEggIndex(eggs, 5));

        List<EggSlot> onlySmall = Arrays.asList(
                new EggSlot(0, 2, false),
                new EggSlot(1, 2, false)
        );
        assertEquals(0, EggIncubationPolicy.pickSmallestEggIndex(onlySmall));
        assertEquals(-1, EggIncubationPolicy.pickLargestEggIndex(onlySmall, 5));

        assertEquals(-1, EggIncubationPolicy.pickSmallestEggIndex(Collections.emptyList()));
        assertEquals(-1, EggIncubationPolicy.pickLargestEggIndex(Collections.emptyList(), 5));
    }
}
