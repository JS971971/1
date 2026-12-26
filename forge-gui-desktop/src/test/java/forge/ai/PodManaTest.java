package forge.ai;

import forge.game.card.Card;
import forge.game.zone.ZoneType;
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
}
