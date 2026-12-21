package com.juancavr6.regibot;

import com.juancavr6.regibot.controller.EncounterPolicy;
import com.juancavr6.regibot.controller.EncounterPolicy.BallType;
import com.juancavr6.regibot.controller.EncounterPolicy.BerryType;
import com.juancavr6.regibot.controller.GiftPolicy;
import com.juancavr6.regibot.controller.TeamRocketPolicy;
import com.juancavr6.regibot.controller.TeamRocketPolicy.RocketOpponentType;
import com.juancavr6.regibot.controller.TeamRocketPolicy.ShieldPolicy;

import org.junit.Test;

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
}
