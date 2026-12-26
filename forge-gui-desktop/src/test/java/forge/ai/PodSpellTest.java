package forge.ai;

import forge.ai.ability.ManaAi;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Spells that a person at a table of four would cast, or keep. */
public class PodSpellTest extends PodTest {

    // ---- choose three, you may repeat: held for a whole game twice

    @Test(timeOut = LONG)
    public void aConfluenceKillsWhoeverIsLowEnough() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Mountain");
        inHand("Fiery Confluence");
        b.setLife(6, null);
        playTheTurn();
        AssertJUnit.assertTrue("three times two damage to each opponent", b.hasLost());
    }

    @Test(timeOut = LONG)
    public void aConfluenceSweepsTheBoard() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Mountain");
        inHand("Fiery Confluence");
        for (int i = 0; i < 3; i++) {
            ready("Hill Giant", a);
            ready("Hill Giant", c);
        }
        playTheTurn();
        AssertJUnit.assertFalse("three times one damage to each creature", onBattlefield("Hill Giant"));
    }

    @Test(timeOut = LONG)
    public void aConfluenceDrawsThreeWhenThereIsNothingElse() {
        pod("Pod Balanced", false);
        lands(ai, 2, "Swamp", "Mountain", "Forest");
        final Card confluence = inHand("Riveteers Confluence");
        playTheTurn();
        AssertJUnit.assertFalse("it was cast", confluence.isInZone(ZoneType.Hand));
        AssertJUnit.assertEquals("for three cards", 27, ai.getCardsIn(ZoneType.Library).size());
    }

    // ---- the upkeep

    @Test(timeOut = LONG)
    public void anInstantIsNotCastInTheUpkeepJustBecauseATriggerIsOnTheStack() {
        // from a real game: five of six mana spent in the own upkeep, in answer to a trigger that did not matter
        pod("Pod Balanced", false);
        lands(ai, 4, "Swamp");
        addCard("Risky Move", a); // its trigger is on the stack in every upkeep
        ready("Baneslayer Angel", b);
        game.getPhaseHandler().devModeSet(PhaseType.CLEANUP, a);
        game.getAction().checkStateEffects(true);
        playUntilPhase(game, PhaseType.UPKEEP);
        final Card murder = inHand("Murder");
        playUntilPhase(game, PhaseType.MAIN1);
        AssertJUnit.assertTrue(game.getPhaseHandler().isPlayerTurn(ai));
        AssertJUnit.assertEquals("the trigger has resolved", ai, findCardWithName(game, "Risky Move").getController());
        AssertJUnit.assertTrue("the Murder can wait", murder.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void anInstantStillSavesACreatureInTheUpkeep() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Plains");
        final Card angel = ready("Serra Angel", ai);
        inHand("Gods Willing");
        final Card murder = addCardToZone("Murder", a, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.UPKEEP, ai);
        final SpellAbility kill = murder.getFirstSpellAbility();
        kill.setActivatingPlayer(a);
        kill.getTargets().add(angel);
        game.getStack().addAndUnfreeze(kill);
        playUntilStackClear(game);
        AssertJUnit.assertTrue("Gods Willing was for this", onBattlefield("Serra Angel"));
    }

    // ---- cards nobody has told the AI about

    @Test(timeOut = LONG)
    public void aCreatureWithAnUnknownEnterTriggerIsCast() {
        // from a real game: the commander was never cast, although it would have saved its owner
        pod("Pod Balanced", false);
        lands(ai, 2, "Swamp", "Mountain");
        inHand("Kardur, Doomscourge");
        playTheTurn();
        AssertJUnit.assertTrue("four mana for a 4/3", onBattlefield("Kardur, Doomscourge"));
    }

    @Test(timeOut = LONG)
    public void aGiftGoesToWhoeverIsTheLeastDanger() {
        // from a real game: six creatures in a row were handed to the next player, a grudge or not
        pod("Pod Balanced", false);
        for (int i = 0; i < 3; i++) {
            ready("Craw Wurm", b);
            ready("Craw Wurm", a);
        }
        final Card move = addCard("Risky Move", ai);
        final SpellAbility choose = AbilityFactory.getAbility(move, "DBChoosePlayer");
        choose.setActivatingPlayer(ai);
        AssertJUnit.assertEquals("Cleo has nothing in play", c,
                SpellApiToAi.Converter.get(choose).chooseSinglePlayer(ai, choose, ai.getOpponents(), null));
    }

    // ---- counterspells

    private boolean isCountered(final String spell, final boolean search) {
        pod("Pod Balanced", search);
        lands(ai, 1, "Island", "Island");
        final Card counter = inHand("Counterspell");
        final Card card = addCardToZone(spell, b, ZoneType.Hand);
        lands(b, 8, "Forest");
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, b);
        game.getAction().checkStateEffects(true);
        final SpellAbility sa = card.getFirstSpellAbility();
        sa.setActivatingPlayer(b);
        game.getStack().addAndUnfreeze(sa);
        playUntilStackClear(game);
        return !counter.isInZone(ZoneType.Hand);
    }

    @Test(timeOut = LONG)
    public void theOnlyCounterspellIsNotForAManaRock() {
        // from a real game: the one Counterspell of the game on an unkicked Skyclave Relic
        AssertJUnit.assertFalse(isCountered("Commander's Sphere", false));
        AssertJUnit.assertFalse(isCountered("Commander's Sphere", true));
    }

    @Test(timeOut = LONG)
    public void whatWinsTheGameIsCountered() {
        AssertJUnit.assertTrue(isCountered("Craterhoof Behemoth", false));
        AssertJUnit.assertTrue(isCountered("Expropriate", false));
    }

    // ---- spells that answer a spell

    @Test(timeOut = LONG)
    public void aSpellThatAnswersASpellFindsItsTarget() {
        // from a real game: chosen five times, refused five times for lack of a target, and the commander was gone
        for (int i = 0; i < 6; i++) {
            pod("Pod Balanced", i > 0);
            lands(ai, 3, "Island");
            final Card angel = ready("Baneslayer Angel", ai);
            ready("Baneslayer Angel", b);
            final Card reversal = inHand("Narset's Reversal");
            final Card card = addCardToZone("Terminate", b, ZoneType.Hand);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, b);
            game.getAction().checkStateEffects(true);
            final SpellAbility sa = card.getFirstSpellAbility();
            sa.setActivatingPlayer(b);
            sa.getTargets().add(angel);
            game.getStack().addAndUnfreeze(sa);
            playUntilStackClear(game);
            AssertJUnit.assertFalse("cast", reversal.isInZone(ZoneType.Hand));
            AssertJUnit.assertTrue("and the angel lives", ai.getCreaturesInPlay().stream().anyMatch(c -> c.getName().equals("Baneslayer Angel")));
        }
    }

    @Test(timeOut = LONG)
    public void twoRitualsAndACopySpellComeToAnEnd() {
        // is the ritual good for the copy spell, which is good for the other ritual, which is good for the copy spell...
        pod("Pod Balanced", false);
        lands(ai, 8, "Mountain");
        for (int i = 0; i < 5; i++) {
            addCardToZone("Forest", b, ZoneType.Hand);
        }
        final Card song = inHand("Rousing Refrain");
        inHand("Teach by Example");
        final SpellAbility sa = song.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        ManaAi.doManaRitualLogic(ai, sa, false); // must return at all
    }

    @Test(timeOut = LONG)
    public void aCopyCreatureThatPicksFromTheGraveyardIsCast() {
        // from a real game: the commander of the deck, payable for six turns and never cast
        for (final boolean filled : new boolean[]{true, false}) {
            pod("Pod Balanced", false);
            lands(ai, 2, "Swamp", "Forest", "Island");
            if (filled) {
                addCardToZone("Shivan Dragon", b, ZoneType.Graveyard);
                addCardToZone("Craw Wurm", c, ZoneType.Graveyard);
            }
            final Card mime = inHand("The Mimeoplasm");
            playTheTurn();
            AssertJUnit.assertEquals(filled, !ai.getCardsIn(ZoneType.Hand).contains(mime));
            AssertJUnit.assertEquals("as the Dragon, with six counters", filled, ai.getCreaturesInPlay().anyMatch(c -> c.getNetPower() == 11));
        }
    }
}
