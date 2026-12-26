package forge.ai;

import forge.game.card.Card;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Attacks at a table of four that a person would, or would not, make. */
public class PodAttackTest extends PodTest {

    /** Everybody at 40 except Ben, who is nearly dead behind an empty board; Anna is far ahead. */
    private void annaAheadBenNearlyDead(final int benLife) {
        pod("Pod Balanced", false);
        for (int i = 0; i < 3; i++) {
            ready("Shivan Dragon", a).setTapped(true);
        }
        b.setLife(benLife, null);
    }

    @Test(timeOut = LONG)
    public void aPlayerWhoIsDeadOnTheBoardIsFinishedOff() {
        // from a real game: 18 power was split between two players although the 11 life of one had nothing in the way
        annaAheadBenNearlyDead(11);
        for (int i = 0; i < 4; i++) {
            ready("Hill Giant", ai);
        }
        playTheTurn();
        AssertJUnit.assertTrue("twelve damage and no blockers, but Ben is still there at " + b.getLife(), b.hasLost());
    }

    @Test(timeOut = LONG)
    public void noMoreThanItTakesGoesToTheOneWhoDies() {
        annaAheadBenNearlyDead(3);
        final Card angel = ready("Serra Angel", ai);
        for (int i = 0; i < 3; i++) {
            ready("Hill Giant", ai);
        }
        playTheTurn();
        AssertJUnit.assertTrue("Ben should be dead", b.hasLost());
        AssertJUnit.assertTrue("the other attackers had somewhere else to go",
                a.getLife() < 40 || c.getLife() < 40 || !angel.isTapped());
    }

    @Test(timeOut = LONG)
    public void blockersAreCounted() {
        pod("Pod Balanced", false);
        b.setLife(6, null);
        ready("Grizzly Bears", b);
        final Card one = ready("Hill Giant", ai);
        final Card two = ready("Hill Giant", ai);
        AssertJUnit.assertNull("one of the two is blocked", SureKill.fewestThatKill(ai, b, java.util.List.of(one, two), 9));
        final Card three = ready("Hill Giant", ai);
        AssertJUnit.assertEquals("three are enough", 3, SureKill.fewestThatKill(ai, b, java.util.List.of(one, two, three), 9).size());
        final Card flyer = ready("Shivan Dragon", ai);
        b.setLife(5, null);
        AssertJUnit.assertEquals("the bears cannot block the dragon", java.util.List.of(flyer),
                SureKill.fewestThatKill(ai, b, java.util.List.of(one, two, three, flyer), 9));
    }

    @Test(timeOut = LONG)
    public void twoPlayersCanBeFinishedInOneTurn() {
        annaAheadBenNearlyDead(3);
        c.setLife(3, null);
        ready("Hill Giant", ai);
        ready("Hill Giant", ai);
        playTheTurn();
        AssertJUnit.assertTrue("Ben: " + b.getLife() + ", Cleo: " + c.getLife(), b.hasLost() && c.hasLost());
    }

    @Test(timeOut = LONG)
    public void aKillIsNotWorthDyingFor() {
        pod("Pod Balanced", false);
        ai.setLife(5, null);
        b.setLife(3, null);
        ready("Craw Wurm", a); // six power: the giant has to stay home
        final Card giant = ready("Hill Giant", ai);
        playTheTurn();
        AssertJUnit.assertFalse("attacking with the only blocker loses the game", giant.isTapped());
    }
}
