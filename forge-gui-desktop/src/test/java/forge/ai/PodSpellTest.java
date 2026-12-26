package forge.ai;

import forge.game.card.Card;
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
}
