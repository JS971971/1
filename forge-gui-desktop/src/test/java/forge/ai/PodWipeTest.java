package forge.ai;

import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Board wipes at a table of four: for the player who is behind, at the right time, whoever sits where. */
public class PodWipeTest extends PodTest {

    private void creatures(final Player p, final int n, final String name) {
        for (int i = 0; i < n; i++) {
            ready(name, p);
        }
    }

    @Test(timeOut = LONG)
    public void theWipeLooksAtEverybodyNotJustTheNextPlayer() {
        for (int seat = 0; seat < 3; seat++) {
            pod("Pod Balanced", false);
            lands(ai, 5, "Plains");
            inHand("Wrath of God");
            final Player strong = new Player[]{a, b, c}[seat];
            creatures(strong, 5, "Craw Wurm");
            playTheTurn();
            AssertJUnit.assertFalse("five wurms at seat " + seat + " and the Wrath stays in hand", onBattlefield("Craw Wurm"));
        }
    }

    @Test(timeOut = LONG)
    public void aWrathIsNotForOneToken() {
        pod("Pod Balanced", false);
        lands(ai, 5, "Plains");
        final Card wrath = inHand("Wrath of God");
        for (final Player p : new Player[]{a, b, c}) {
            creatures(p, 1, "Grizzly Bears");
        }
        playTheTurn();
        AssertJUnit.assertTrue("a bear each is no reason to wipe the board", wrath.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void thePlayerWhoIsAheadKeepsTheWipe() {
        pod("Pod Balanced", false);
        lands(ai, 5, "Plains");
        final Card wrath = inHand("Wrath of God");
        creatures(ai, 4, "Serra Angel");
        for (final Player p : new Player[]{a, b, c}) {
            creatures(p, 2, "Hill Giant");
        }
        playTheTurn();
        AssertJUnit.assertTrue("four angels against six giants at three seats", wrath.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void toxicDelugeIsPaidForWhatItKills() {
        // from a real game: held until its owner was dead
        pod("Pod Balanced", false);
        lands(ai, 6, "Swamp");
        inHand("Toxic Deluge");
        creatures(a, 5, "Craw Wurm"); // 6/4
        ai.setLife(20, null);
        playTheTurn();
        AssertJUnit.assertFalse("the Deluge was the way out", onBattlefield("Craw Wurm"));
        AssertJUnit.assertEquals("four toughness, four life", 16, ai.getLife());
    }

    @Test(timeOut = LONG)
    public void theDiskComesDownBeforeAnythingElse() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Swamp");
        inHand("Nevinyrral's Disk");
        inHand("Phyrexian Arena");
        for (final Player p : new Player[]{a, b, c}) {
            creatures(p, 3, "Craw Wurm");
        }
        playTheTurn();
        AssertJUnit.assertTrue("nine wurms, and the Disk in hand", onBattlefield("Nevinyrral's Disk"));
    }

    @Test(timeOut = LONG)
    public void creaturesThatWillDieAnywayAttackFirst() {
        // from a real game: thirteen creatures wiped away by their own player without attacking
        pod("Pod Balanced", false);
        lands(ai, 5, "Plains");
        inHand("Wrath of God");
        creatures(ai, 2, "Hill Giant");
        creatures(a, 6, "Craw Wurm");
        game.getAction().checkStateEffects(true);
        final int before = a.getLife() + b.getLife() + c.getLife();
        playUntilPhase(game, PhaseType.END_OF_TURN);
        AssertJUnit.assertFalse("the Wrath was cast", onBattlefield("Craw Wurm"));
        AssertJUnit.assertEquals("and the giants had nothing to lose", before - 6, a.getLife() + b.getLife() + c.getLife());
    }

    @Test(timeOut = LONG)
    public void aSacrificeOfCertainCardsIsNoWipe() {
        // "sacrifice those creatures at the end of the turn" names cards, not a kind of card: four of 24 games crashed on it
        pod("Pod Balanced", false);
        final Card host = ready("Bronze Bombshell", b);
        ready("Serra Angel", c);
        final SpellAbility sa = AbilityFactory.getAbility(host.getSVar("TrigSac"), host);
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertNotNull(WipeJudge.decide(ai, sa));
    }
}
