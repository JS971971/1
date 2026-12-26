package forge.ai;

import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseType;
import forge.game.spellability.SpellAbility;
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

    @Test(timeOut = LONG)
    public void aGoadedCreatureDoesNotCallOffTheAttackOfTheOthers() {
        pod("Pod Balanced", false);
        final Card goaded = ready("Hill Giant", ai);
        final Card angel = ready("Serra Angel", ai);
        goaded.addGoad(game.getNextTimestamp(), a);
        game.getAction().checkStateEffects(true);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
        final Combat combat = new Combat(ai);
        combat.addAttacker(angel, b); // the giant was left at home, which goad does not allow
        AssertJUnit.assertFalse(CombatUtil.validateAttackers(combat));
        AssertJUnit.assertTrue(AiController.repairAttack(ai, combat));
        AssertJUnit.assertTrue("the angel had nothing to do with it", combat.isAttacking(angel, b));
        AssertJUnit.assertTrue("the goaded giant attacks", combat.isAttacking(goaded));
        AssertJUnit.assertNotSame("and not the one who goaded it", a, combat.getDefenderByAttacker(goaded));
        AssertJUnit.assertTrue(CombatUtil.validateAttackers(combat));
    }

    // ---- who stays home

    @Test(timeOut = LONG)
    public void theBestBlockerStaysHomeWhenItsAttackIsWorthLess() {
        // from a real game: a 1/4 deathtouch commander attacked for one, turn after turn, and the answer was 24
        for (final String style : new String[]{"Pod Controlling", "Pod Balanced", "Pod Leader Hunter"}) {
            pod(style, false);
            ai.setLife(39, null);
            final Card rats = ready("Typhoid Rats", ai);
            ready("Air Elemental", ai);
            ready("Craw Wurm", a);
            ready("Craw Wurm", a);
            ready("Hill Giant", a);
            playTheTurn();
            AssertJUnit.assertFalse(style + ": one damage for six", rats.isTapped());
            AssertJUnit.assertTrue(style + ": nobody can stop the Elemental", a.getLife() + b.getLife() + c.getLife() < 120);
        }
    }

    @Test(timeOut = LONG)
    public void nobodyStaysHomeAgainstNobody() {
        pod("Pod Controlling", false);
        ready("Typhoid Rats", ai);
        ready("Air Elemental", ai);
        playTheTurn();
        AssertJUnit.assertEquals(115, a.getLife() + b.getLife() + c.getLife());
    }

    // ---- trades

    @Test(timeOut = LONG)
    public void aCommanderIsNotTradedForARat() {
        // from a real game: the commander, alone, into three 1/1s with deathtouch, with an open player next to them
        for (int i = 0; i < 10; i++) {
            pod("Pod Aggressive", false);
            final Card commander = ready("Hill Giant", ai);
            commander.setCommander(true);
            ai.addCommander(commander);
            for (int n = 0; n < 3; n++) {
                ready("Typhoid Rats", a);
            }
            ready("Craw Wurm", a).setTapped(true);
            ready("Grizzly Bears", b).setTapped(true);
            ready("Grizzly Bears", c).setTapped(true);
            playTheTurn();
            AssertJUnit.assertTrue(a.getLife() + " " + b.getLife() + " " + c.getLife(), onBattlefield("Hill Giant"));
            AssertJUnit.assertEquals("there are players without a blocker", 77, b.getLife() + c.getLife());
        }
    }

    @Test(timeOut = LONG)
    public void somebodyGoesForThePlaneswalkerThatIsLeftAlone() {
        // from a real game: 39 life, two 2/2s at home, and a commander with loyalty 2 and no creature next to it
        pod("Pod Controlling", false);
        ai.setLife(39, null);
        ready("Giant Spider", ai);
        ready("Craw Wurm", a);
        ready("Hill Giant", a);
        ready("Hill Giant", a);
        final Card jace = addCard("Jace Beleren", b);
        jace.setCounters(CounterEnumType.LOYALTY, 2);
        playTheTurn();
        AssertJUnit.assertFalse(onBattlefield("Jace Beleren"));
    }

    @Test(timeOut = LONG)
    public void freeHitsAreTakenWhileLifeIsPlenty() {
        for (final int life : new int[]{40, 12}) {
            pod("Pod Controlling", false);
            ai.setLife(life, null);
            ready("Giant Spider", ai);
            ready("Hill Giant", a);
            ready("Hill Giant", c).setTapped(true);
            playTheTurn();
            AssertJUnit.assertEquals("at " + life, life == 40, b.getLife() + c.getLife() < 80);
        }
    }

    // ---- the kill comes first

    @Test(timeOut = LONG)
    public void theKillerIsNotTappedForACounter() {
        // from a real game: an 11/12 flyer paid {W},{T} for a +1/+1 counter, next to a player at ten life without a flyer
        for (final boolean search : new boolean[]{false, true}) {
            pod("Pod Balanced", search);
            lands(ai, 2, "Plains");
            final Card falconer = ready("Abzan Falconer", ai);
            falconer.setCounters(CounterEnumType.P1P1, 9);
            ready("Hill Giant", ai);
            a.setLife(10, null);
            b.setLife(3, null);
            ready("Craw Wurm", a);
            final SpellAbility outlast = falconer.getSpellAbilities().stream().filter(s -> s.getApi() == ApiType.PutCounter).findFirst().orElseThrow();
            outlast.setActivatingPlayer(ai);
            AssertJUnit.assertTrue(KillFirst.canWait(ai, outlast));
            playTheTurn();
            AssertJUnit.assertTrue(a.hasLost());
            AssertJUnit.assertTrue(b.hasLost());
        }
    }

    @Test(timeOut = LONG)
    public void whoeverWouldKillTheAiGoesFirst() {
        // from a real game: two players to choose from, and the one with the 13/14 flyer was left alive
        for (final boolean flyerAtA : new boolean[]{true, false}) {
            pod("Pod Balanced", false);
            ai.setLife(10, null);
            for (int i = 0; i < 4; i++) {
                ready("Craw Wurm", ai);
            }
            a.setLife(20, null);
            b.setLife(20, null);
            ready("Shivan Dragon", flyerAtA ? a : b).setTapped(true);
            final Card big = findCardWithName(game, "Shivan Dragon");
            big.setCounters(CounterEnumType.P1P1, 8);
            ready("Craw Wurm", flyerAtA ? b : a).setTapped(true);
            for (int i = 0; i < 5; i++) {
                addCard("Gilded Lotus", flyerAtA ? b : a);
                ready("Wall of Stone", flyerAtA ? b : a).setTapped(true);
            }
            playTheTurn();
            AssertJUnit.assertTrue((flyerAtA ? a : b).hasLost());
        }
    }

    @Test(timeOut = LONG)
    public void theWinningBoardIsNotWiped() {
        // from a real game: Cleansing Nova with 22 power ready and the last opponent at six
        for (final boolean search : new boolean[]{false, true}) {
            pod("Pod Balanced", search);
            b.concede();
            c.concede();
            game.getAction().checkGameOverCondition();
            lands(ai, 5, "Plains");
            for (int i = 0; i < 4; i++) {
                ready("Air Elemental", ai);
            }
            a.setLife(6, null);
            ready("Craw Wurm", a);
            ready("Craw Wurm", a);
            for (int i = 0; i < 5; i++) {
                ready("Shivan Dragon", a).setTapped(true);
            }
            final SpellAbility wipe = inHand("Day of Judgment").getFirstSpellAbility();
            wipe.setActivatingPlayer(ai);
            AssertJUnit.assertTrue(KillFirst.canWait(ai, wipe));
            playTheTurn();
            AssertJUnit.assertTrue(a.hasLost());
        }
    }
}
