package forge.ai;

import forge.ai.simulation.TableView;
import forge.game.GameObject;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;

/**
 * Whether an instant that removes a creature had better stay in hand. In a duel every creature is the AI's problem. At a table
 * of four most of them are somebody else's, the game is long, and the one Path to Exile in the deck is for the creature that
 * wins games or comes for the AI, not for the first 2/2 of the evening because the spell is cheap.
 */
public final class RemovalPatience {
    /** A creature worth it at any time; about a 5/5 or a 4/4 flyer (see {@link CreatureEvaluator}). */
    private static final int WORTH_IT = 245;
    /** From here on nobody saves cards for later any more. */
    private static final int LATE = 10;
    private static final int WORTH_IT_LATE = 200;

    private RemovalPatience() {
    }

    /** The same for a play that the search has found by itself: a removal spell with a single creature as its target. */
    public static boolean keepIt(final Player ai, final SpellAbility sa, final GameObject aim) {
        if (sa == null || !sa.usesTargeting() || sa.getMaxTargets() != 1 || sa.getApi() != ApiType.Destroy && sa.getApi() != ApiType.DealDamage
                && !(sa.getApi() == ApiType.ChangeZone && "Battlefield".equals(sa.getParam("Origin")))) {
            return false;
        }
        final Object target = aim != null ? aim : sa.getTargetCard();
        return target instanceof Card && ((Card) target).isInPlay() && keepIt(ai, sa, (Card) target);
    }

    static boolean keepIt(final Player ai, final SpellAbility sa, final Card target) {
        if (!sa.isSpell() || sa.isCopied() || !target.isCreature() || !TableView.isMultiplayer(ai)
                || !target.getController().isOpponentOf(ai) || SpellAbilityAi.isSorcerySpeed(sa, ai)) {
            return false;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final boolean handFull = ai.getCardsIn(ZoneType.Hand).size() > ai.getMaxHandSize() && !ai.isUnlimitedHandSize();
        if (handFull && ph.isPlayerTurn(ai)) {
            return false; // better than throwing it away
        }
        final Combat combat = ph.getCombat();
        final boolean attacks = combat != null && combat.isAttacking(target);
        final boolean attacksMe = attacks && ai.equals(combat.getDefenderPlayerByAttacker(target));
        if (attacksMe && target.getNetCombatDamage() * 6 >= ai.getLife()) {
            return false;
        }
        if (combat != null && ph.isPlayerTurn(ai) && combat.isBlocking(target)) {
            return false; // it is in the way, or about to kill something
        }
        for (final SpellAbilityStackInstance si : ai.getGame().getStack()) {
            if (target.equals(si.getSourceCard()) || si.getSpellAbility().getTargets().contains(target)) {
                return false; // something is happening to it right now
            }
        }
        if (ph.is(PhaseType.END_OF_TURN, ai)) {
            return true; // three players have their turns now, and all of them would like to know that it is gone
        }
        if (ai.getLife() * 2 <= ai.getStartingLife()) {
            return false;
        }
        double worth = (ComputerUtilCard.evaluateCreature(target) + ComputerUtilCard.removalEffectBonus(target))
                * CommanderReturn.staysGone(ai, target);
        if (attacks) {
            worth *= attacksMe ? 1.2 : 0.8; // while it is hitting somebody else, that suits the AI as well
        }
        return worth < (ai.getTurn() >= LATE ? WORTH_IT_LATE : WORTH_IT);
    }
}
