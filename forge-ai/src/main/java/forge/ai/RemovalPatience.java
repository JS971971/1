package forge.ai;

import forge.ai.simulation.TableView;
import forge.game.GameObject;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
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
            // Somebody makes it bigger right now. A trigger of its own is no reason: it resolves without the creature as well.
            if (target.getController().equals(si.getActivatingPlayer()) && si.getSpellAbility().getTargets().contains(target)) {
                return false;
            }
        }
        if (ph.is(PhaseType.END_OF_TURN, ai)) {
            return true; // three players have their turns now, and all of them would like to know that it is gone
        }
        if (ai.getLife() * 2 <= ai.getStartingLife()) {
            return false;
        }
        double worth = (ComputerUtilCard.evaluateCreature(target) + ComputerUtilCard.removalEffectBonus(target) + (grows(target) ? 40 : 0))
                * CommanderReturn.staysGone(ai, target);
        if (attacks) {
            worth *= attacksMe ? 1.2 : 0.8; // while it is hitting somebody else, that suits the AI as well
        }
        // the bar comes down turn by turn, for a spell that is not even a card, and when the mana has no other use
        int bar = Math.max(WORTH_IT_LATE, WORTH_IT - Math.max(0, ai.getTurn() - 4) * (WORTH_IT - WORTH_IT_LATE) / (LATE - 4));
        if (replacesItself(sa)) {
            bar -= 45;
        }
        if (ph.is(PhaseType.MAIN2, ai) || ph.is(PhaseType.END_OF_TURN) && ph.isPlayerNextTurn(ai)) {
            bar -= 15;
        }
        return worth < bar;
    }

    /** It draws a card, or brings another spell. */
    private static boolean replacesItself(final SpellAbility sa) {
        if (sa.getHostCard().hasKeyword(Keyword.CASCADE)) {
            return true;
        }
        for (SpellAbility part = sa.getSubAbility(); part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.Draw && "You".equals(part.getParamOrDefault("Defined", "You"))) {
                return true;
            }
        }
        return false;
    }

    /** It will be bigger next time, perhaps too big for this very spell. */
    private static boolean grows(final Card c) {
        for (final Trigger t : c.getTriggers()) {
            final SpellAbility effect = t.ensureAbility();
            if (effect != null && t.getMode() != TriggerType.ChangesZone && makesItBigger(effect)) {
                return true;
            }
        }
        for (final SpellAbility ab : c.getSpellAbilities()) {
            if (ab.isActivatedAbility() && makesItBigger(ab)) {
                return true;
            }
        }
        return false;
    }

    private static boolean makesItBigger(final SpellAbility effect) {
        return (effect.getApi() == ApiType.PutCounter || effect.getApi() == ApiType.MultiplyCounter)
                && !effect.usesTargeting() && "Self".equals(effect.getParamOrDefault("Defined", "Self"));
    }
}
