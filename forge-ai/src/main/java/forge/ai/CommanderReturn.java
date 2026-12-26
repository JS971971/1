package forge.ai;

import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseHandler;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * What it is worth to get rid of a commander. Killed, exiled or sent back to the hand, it is in the command zone and back on
 * the table as soon as its owner has the mana, so all that is won is that mana, and the tax later on. The real card next to
 * it stays gone. Only when the owner cannot pay for a while, or when the commander is about to win the game, is it worth as
 * much as another creature of its size.
 */
public final class CommanderReturn {
    /** What is left of its value when the owner can cast it again on the next turn. */
    private static final double BACK_NEXT_TURN = 0.5;
    /** For each mana the owner is short of. */
    private static final double PER_MISSING_MANA = 0.12;
    private static final int LETHAL = 21;

    private CommanderReturn() {
    }

    /** How much of a permanent's value is really lost by its controller when it leaves the battlefield, from 0 to 1. */
    public static double staysGone(final Player ai, final Card c) {
        if (!c.isCommander() || c.isToken() || !c.getOwner().equals(c.getController()) || isUrgent(ai, c)) {
            return 1;
        }
        return priceShare(c);
    }

    /** The share of a commander's value that its owner loses while it is in the command zone. */
    public static double priceShare(final Card commander) {
        final Player owner = commander.getOwner();
        // the tax it will have by then: it has been cast from the command zone at least once if it is in play
        final int casts = owner.getCommanderCast(commander);
        final int price = commander.getManaCost().getCMC() + 2 * casts;
        final int missing = price - manaNextTurn(owner);
        return Math.min(1, BACK_NEXT_TURN + PER_MISSING_MANA * Math.max(0, missing));
    }

    private static int manaNextTurn(final Player p) {
        int mana = p.getCardsIn(ZoneType.Hand).isEmpty() ? 0 : 1; // most likely another land
        for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
            if (!c.getManaAbilities().isEmpty()) {
                mana++;
            }
        }
        return mana;
    }

    /** It is attacking the AI right now, or one or two more hits of it are the end. */
    private static boolean isUrgent(final Player ai, final Card c) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final Combat combat = ph.getCombat();
        if (combat != null && combat.isAttacking(c) && ai.equals(combat.getDefenderPlayerByAttacker(c))) {
            return true;
        }
        final int dealt = ai.getCommanderDamage(c);
        return dealt > 0 && dealt + 2 * c.getNetCombatDamage() >= LETHAL;
    }
}
