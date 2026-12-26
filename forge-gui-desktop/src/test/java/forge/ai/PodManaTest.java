package forge.ai;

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
}
