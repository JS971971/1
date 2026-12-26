package forge.ai;

import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Blocks and combat plays at a table of four, whoever sits where. */
public class PodCombatTest extends PodTest {

    @Test(timeOut = LONG)
    public void theTwentyFirstCommanderDamageIsBlockedInEverySeat() {
        for (int seat = 0; seat < 3; seat++) {
            pod("Pod Balanced", false);
            final Player attacker = new Player[]{a, b, c}[seat];
            final Card commander = ready("Craw Wurm", attacker);
            commander.setCommander(true);
            attacker.addCommander(commander);
            ai.addCommanderDamage(commander, 16);
            for (int i = 0; i < 3; i++) {
                ready("Hill Giant", ai);
            }
            game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
            final Combat combat = new Combat(attacker);
            combat.addAttacker(commander, ai);
            game.getPhaseHandler().setCombat(combat);
            new AiBlockController(ai, false).assignBlockersForCombat(combat);
            AssertJUnit.assertTrue("dead to commander damage from seat " + seat + " with three blockers at home",
                    combat.isBlocked(commander) || !combat.getBlockers(commander).isEmpty());
        }
    }

    @Test(timeOut = LONG)
    public void aFreeEquipGoesToTheCreatureThatHitsHardest() {
        // from a real game: Embercleave went on a 2/2 with a 7/7 attacking next to it
        pod("Pod Balanced", false);
        lands(ai, 6, "Plains");
        final Card angel = ready("Serra Angel", ai);
        addCard("Llanowar Elves", ai);
        inHand("Hammer of Nazahn");
        playTheTurn();
        AssertJUnit.assertTrue("the Hammer was cast", onBattlefield("Hammer of Nazahn"));
        AssertJUnit.assertTrue("and belongs on the angel", angel.isEquipped());
    }

    /** How often in ten games two of the AI's creatures gang up on the first of the attackers. */
    private int gangBlocks(final String[] mine, final String... attackers) {
        int blocked = 0;
        for (int i = 0; i < 10; i++) {
            pod("Pod Balanced", false);
            ai.setLife(37, null);
            for (final String name : mine) {
                ready(name, ai);
            }
            game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, a);
            final Combat combat = new Combat(a);
            Card first = null;
            for (final String name : attackers) {
                final Card c = ready(name, a);
                combat.addAttacker(c, ai);
                first = first == null ? c : first;
            }
            game.getPhaseHandler().setCombat(combat);
            new AiBlockController(ai, false).assignBlockersForCombat(combat);
            if (combat.getBlockers(first).size() == 2) {
                blocked++;
            }
        }
        return blocked;
    }

    @Test(timeOut = LONG)
    public void twoSmallOnesStopTheBigOneAtFortyLifeToo() {
        // from a real game: the engine of the winner went unblocked past two creatures that would have killed it
        AssertJUnit.assertEquals(10, gangBlocks(new String[]{"Serra Angel", "Rumbling Baloth"}, "Giant Adephage"));
    }

    @Test(timeOut = LONG)
    public void anAttackerNobodyCanGangUpOnDoesNotEndTheThinking() {
        AssertJUnit.assertEquals(10, gangBlocks(new String[]{"Serra Angel", "Rumbling Baloth"}, "Giant Adephage", "Draco"));
    }

    @Test(timeOut = LONG)
    public void aFreeBonusForTheTeamIsTaken() {
        // from a real game: Tanazir Quandrix attacks, and his "you may" worth twelve damage is declined
        pod("Pod Balanced", false);
        ready("Tanazir Quandrix", ai);
        ready("Suntail Hawk", ai);
        ready("Suntail Hawk", ai);
        playTheTurn();
        AssertJUnit.assertEquals(12, 120 - a.getLife() - b.getLife() - c.getLife());
    }
}
