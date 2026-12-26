package forge.ai;

import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** What removal is spent on at a table of four, and when. */
public class PodRemovalTest extends PodTest {
    /** Makes a creature somebody's commander that has been cast from the command zone once. */
    private static Card commander(final Card c, final Player p) {
        c.setCommander(true);
        p.addCommander(c);
        p.incCommanderCast(c);
        return c;
    }

    // ---- commanders come back

    @Test(timeOut = LONG)
    public void removalGoesToTheCreatureThatStaysGone() {
        // from a real game: Banishing Light on the 3/3 commander, next to the 6/6 that made the army; she was back a turn later
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 8, "Mountain");
        commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertFalse("the real card is exiled", onBattlefield("Serra Angel"));
        AssertJUnit.assertTrue("the commander would be back next turn", onBattlefield("Baneslayer Angel"));
    }

    @Test(timeOut = LONG)
    public void removalHitsTheCommanderWhenItCannotComeBack() {
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 1, "Mountain");
        commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertTrue(onBattlefield("Serra Angel"));
        AssertJUnit.assertFalse("one land: it is gone for the game", onBattlefield("Baneslayer Angel"));
    }

    @Test(timeOut = LONG)
    public void removalHitsTheCommanderThatIsAboutToKill() {
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 8, "Mountain");
        final Card angel = commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        ai.addCommanderDamage(angel, 15);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertFalse("two more hits are lethal", onBattlefield("Baneslayer Angel"));
    }

    // ---- somebody who dies this turn

    @Test(timeOut = LONG)
    public void removalIsNotSpentOnAPlayerWhoDiesThisTurn() {
        // from a real game: two removal spells on a player at three life, then the kill, and nothing left for the last opponent
        pod("Pod Balanced", false);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Glorious Anthem", c);
        addCard("Gilded Lotus", b);
        inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue("the birds are enough", b.hasLost());
        AssertJUnit.assertFalse("and the spell is for somebody who is still there", onBattlefield("Glorious Anthem"));
    }

    @Test(timeOut = LONG)
    public void removalWaitsWhenOnlyTheDyingPlayerHasSomething() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Gilded Lotus", b);
        final Card spell = inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue(b.hasLost());
        AssertJUnit.assertTrue("nothing to use it on", spell.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void theSearchKeepsItToo() {
        pod("Pod Balanced", true);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Gilded Lotus", b);
        final Card spell = inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue(b.hasLost());
        AssertJUnit.assertTrue("nothing to use it on", spell.isInZone(ZoneType.Hand));
    }
}
