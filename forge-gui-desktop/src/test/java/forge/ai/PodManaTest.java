package forge.ai;

import forge.game.card.Card;
import forge.game.zone.ZoneType;
import forge.game.phase.PhaseType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Lands and mana the way a person plays them, from games at a table of four. */
public class PodManaTest extends PodTest {

    @Test(timeOut = LONG)
    public void theTappedLandComesOnTheTurnWithNothingToCast() {
        // from a real game: Shivan Reef on turn one for nothing, and the Temple cost a mana on turn three
        pod("Pod Balanced", false);
        for (final String card : new String[]{"Mountain", "Temple of Epiphany", "Shivan Reef", "Mountain", "Path to Exile",
                "Rowdy Research", "Arcane Signet", "Spirited Companion"}) {
            inHand(card);
        }
        playTheTurn();
        AssertJUnit.assertTrue("the first turn is free for the Temple", onBattlefield("Temple of Epiphany"));
    }

    @Test(timeOut = LONG)
    public void theUntappedLandComesWhenItsManaIsNeeded() {
        pod("Pod Balanced", false);
        addCard("Mountain", ai);
        for (final String card : new String[]{"Mountain", "Temple of Epiphany", "Arcane Signet", "Thopter Engineer"}) {
            inHand(card);
        }
        playTheTurn();
        AssertJUnit.assertTrue("the Signet can be cast this turn", onBattlefield("Arcane Signet"));
        AssertJUnit.assertEquals("the Temple waits", 0, countCardsWithName(game, "Temple of Epiphany", ZoneType.Battlefield));
    }

    @Test(timeOut = LONG)
    public void lateInTheGameTheTappedLandComesWhenAllElseIsPaidFor() {
        pod("Pod Balanced", false);
        addCards("Mountain", 5, ai);
        for (final String card : new String[]{"Mountain", "Temple of Epiphany", "Thopter Engineer"}) {
            inHand(card);
        }
        playTheTurn();
        AssertJUnit.assertTrue("five mana are enough for the Engineer", onBattlefield("Thopter Engineer"));
        AssertJUnit.assertTrue("so the Temple costs nothing", onBattlefield("Temple of Epiphany"));
    }

    // ---- what the mana is for

    @Test(timeOut = LONG)
    public void aCreatureComesBeforeAClassLevelForCreatures() {
        // from a real game: five mana for two levels, no creature in play and two in hand, and seven damage every turn
        for (final boolean flatMonteCarlo : new boolean[]{false, true}) {
            pod("Pod Balanced", flatMonteCarlo);
            lands(ai, 3, "Mountain", "Forest");
            addCard("Barbarian Class", ai);
            inHand("Craw Wurm");
            ready("Hill Giant", a);
            playTheTurn();
            AssertJUnit.assertTrue("a 6/4 or haste for nobody", onBattlefield("Craw Wurm"));
        }
    }

    @Test(timeOut = LONG)
    public void theBigCreatureIsNotGivenUpForAWand() {
        for (final boolean flatMonteCarlo : new boolean[]{false, true}) {
            pod("Pod Balanced", flatMonteCarlo);
            lands(ai, 3, "Mountain", "Forest");
            addCard("Chaos Wand", ai);
            inHand("Craw Wurm");
            playTheTurn();
            AssertJUnit.assertTrue("six mana, and the Wand takes four of them", onBattlefield("Craw Wurm"));
        }
    }

    @Test(timeOut = LONG)
    public void rampComesFirstWhenTheHandCannotBeCast() {
        // from a real game: Thought Vessel held from turn 7 to turn 33, on three lands
        pod("Pod Balanced", false);
        lands(ai, 3, "Forest");
        final Card cultivate = inHand("Cultivate");
        inHand("Trained Armodon");
        inHand("Craw Wurm");
        inHand("Colossal Dreadmaw");
        playTheTurn();
        AssertJUnit.assertFalse("three lands, two six drops and no land in hand", cultivate.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void theCommanderComesBeforeAnyOldCreature() {
        pod("Pod Balanced", false);
        lands(ai, 6, "Forest");
        final Card commander = addCardToZone("Rampaging Baloths", ai, ZoneType.Command);
        commander.setCommander(true);
        ai.addCommander(commander);
        inHand("Craw Wurm");
        playTheTurn();
        AssertJUnit.assertTrue("six mana for one of the two", onBattlefield("Rampaging Baloths"));
    }

    @Test(timeOut = LONG)
    public void landsAreKeptWhileTheHandNeedsThem() {
        // from a real game: two lands discarded with three in play, two land drops missed, dead on four lands with two six-drops
        pod("Pod Balanced", false);
        lands(ai, 3, "Island");
        for (final String card : new String[]{"Island", "Forest", "Swamp", "Divination", "Craw Wurm", "Air Elemental", "Shivan Dragon"}) {
            inHand(card);
        }
        final long lands = ((PlayerControllerAi) ai.getController()).getAi().getCardsToDiscard(2, null, null).stream().filter(Card::isLand).count();
        AssertJUnit.assertEquals(0, lands);
    }

    @Test(timeOut = LONG)
    public void landsAreDiscardedWhenThereAreEnough() {
        pod("Pod Balanced", false);
        lands(ai, 8, "Island");
        for (final String card : new String[]{"Island", "Swamp", "Divination", "Air Elemental"}) {
            inHand(card);
        }
        final long lands = ((PlayerControllerAi) ai.getController()).getAi().getCardsToDiscard(2, null, null).stream().filter(Card::isLand).count();
        AssertJUnit.assertEquals(2, lands);
    }

    @Test(timeOut = LONG)
    public void hasteIsUsed() {
        // from a real game: a 6/5 flyer with haste cast after combat, with the mana for it all along
        for (int i = 0; i < 4; i++) {
            pod("Pod Balanced", i > 0);
            lands(ai, 4, "Mountain");
            inHand("Lightning Elemental");
            playTheTurn();
            AssertJUnit.assertEquals(116, a.getLife() + b.getLife() + c.getLife());
        }
    }

    @Test(timeOut = LONG)
    public void aSpellThatMakesAnAttackerComesBeforeCombat() {
        // from a real game: three spells after combat made three dragons with haste, one before would have been the kill
        for (int i = 0; i < 4; i++) {
            pod("Pod Balanced", i > 0);
            lands(ai, 4, "Mountain", "Island");
            ready("Manaform Hellkite", ai);
            inHand("Divination");
            playTheTurn();
            AssertJUnit.assertEquals("the Hellkite and a 3/3 dragon", 113, a.getLife() + b.getLife() + c.getLife());
        }
    }

    // ---- colours, free spells, lands with cycling

    @Test(timeOut = LONG)
    public void theColourTheHandNeedsIsFetched() {
        // from a real game: no black source, two black cards and a black commander, and Evolving Wilds found something else
        pod("Pod Balanced", false);
        addCard("Mountain", ai);
        addCard("Talisman of Creativity", ai);
        addCard("Evolving Wilds", ai);
        inHand("Decree of Pain");
        for (final String land : new String[]{"Plains", "Island", "Swamp", "Mountain", "Forest"}) {
            addCardToZone(land, ai, ZoneType.Library);
        }
        for (int i = 0; i < 4 && onBattlefield("Evolving Wilds"); i++) {
            playTheTurn();
            playUntilPhase(game, PhaseType.CLEANUP);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        }
        AssertJUnit.assertTrue(onBattlefield("Swamp"));
    }

    @Test(timeOut = LONG)
    public void aFreeSpellIsCastRightAway() {
        // from a real game: a Sol Ring found by discover went to the hand, and was paid for later
        pod("Pod Balanced", false);
        lands(ai, 5, "Mountain");
        addCardToZone("Trained Armodon", ai, ZoneType.Library);
        inHand("Geological Appraiser");
        playTheTurn();
        AssertJUnit.assertTrue(onBattlefield("Geological Appraiser"));
        AssertJUnit.assertTrue(onBattlefield("Trained Armodon"));
    }

    @Test(timeOut = LONG)
    public void aLandIsPlayedNotCycledWhileItIsNeeded() {
        for (final boolean search : new boolean[]{false, true}) {
            pod("Pod Balanced", search);
            lands(ai, 3, "Plains");
            inHand("Secluded Steppe");
            inHand("Baneslayer Angel");
            inHand("Sun Titan");
            for (int i = 0; i < 3; i++) {
                addCardToZone("Forest", ai, ZoneType.Library);
            }
            playTheTurn();
            AssertJUnit.assertTrue(onBattlefield("Secluded Steppe"));
        }
    }

    // ---- engines

    @Test(timeOut = LONG)
    public void theEngineComesBeforeWhatFeedsIt() {
        // from a real game: Steel Overseer, then Sai ("whenever you cast an artifact spell, create a Thopter"), twice
        for (final boolean search : new boolean[]{false, true}) {
            pod("Pod Balanced", search);
            lands(ai, 8, "Island");
            inHand("Steel Overseer");
            inHand("Sai, Master Thopterist");
            playTheTurn();
            AssertJUnit.assertTrue("search " + search, onBattlefield("Thopter Token") || ai.getCreaturesInPlay().size() == 3);
        }
    }

    @Test(timeOut = LONG)
    public void theDrawEngineIsCast() {
        for (final boolean search : new boolean[]{false, true}) {
            pod("Pod Balanced", search);
            lands(ai, 8, "Island");
            inHand("Vedalken Archmage");
            inHand("Mind Stone");
            inHand("Prophetic Prism");
            playTheTurn();
            AssertJUnit.assertTrue("search " + search, onBattlefield("Vedalken Archmage"));
        }
    }
}
