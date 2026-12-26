package forge.ai;

import forge.ai.simulation.TableView;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.zone.ZoneType;

/**
 * What the mana of a turn is for, at a table of several opponents.
 * <p>
 * Creatures wait for the second main phase, so in the first one the AI only ever chose among whatever does not: a level of a
 * Class with no creature in play, a curse, a Chaos Wand, a creature dashed for three damage. That took the mana, and the
 * commander stayed where it was. Here such a play has to leave the mana for the best permanent that is waiting, or wait itself.
 * <p>
 * The other two questions are for the order the plays are looked at in: a mana rock comes before a slightly bigger creature
 * while the hand cannot be cast, and the commander, which the deck is built around, before any old creature of the same size.
 */
final class ManaPriority {
    private static final int ENOUGH_MANA = 8;

    private ManaPriority() {
    }

    /** Whether the play would take the mana for something better that is only waiting for the combat to be over. Asked until it is. */
    static boolean takesTheManaForSomethingBetter(final AiController controller, final SpellAbility sa) {
        final Player ai = controller.getPlayer();
        if (!TableView.isMultiplayer(ai) || !ai.getGame().getPhaseHandler().isPlayerTurn(ai)
                || !ai.getGame().getPhaseHandler().getPhase().isBefore(PhaseType.MAIN2) || !ai.getGame().getStack().isEmpty()
                || !isSink(sa)) {
            return false;
        }
        final int cost = sa.getPayCosts() == null || sa.getPayCosts().getTotalMana() == null ? 0 : sa.getPayCosts().getTotalMana().getCMC();
        if (cost == 0) {
            return false;
        }
        final CardCollection waiting = new CardCollection(ai.getCardsIn(ZoneType.Hand));
        for (final Card c : ai.getCardsIn(ZoneType.Command)) {
            if (c.isCommander()) {
                waiting.add(c);
            }
        }
        for (final Card c : waiting) {
            if (c == sa.getHostCard() && !sa.isDash() || c.isLand() || !c.isPermanent() || !isSubstantial(ai, c)) {
                continue;
            }
            final SpellAbility spell = c.getFirstSpellAbility();
            if (spell == null || !spell.isSpell()) {
                continue;
            }
            spell.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(spell, ai, 0, false) && !ComputerUtilMana.canPayManaCost(spell, ai, cost, false)
                    && controller.wouldCastAfterCombat(spell)) {
                return true;
            }
        }
        return false;
    }

    /** Plays that do nothing for the combat of this turn, and can be made just as well after it. */
    private static boolean isSink(final SpellAbility sa) {
        final Card host = sa.getHostCard();
        final ApiType api = sa.getApi();
        if (host == null || api == null || sa.isManaAbility() || sa.isPwAbility()) {
            return false;
        }
        if (sa.isDash()) {
            return true; // back in hand at the end of the turn
        }
        if (sa.isSpell()) {
            return api == ApiType.Attach && host.isCurse();
        }
        if (!sa.isActivatedAbility() || !host.isInPlay()) {
            return false;
        }
        switch (api) {
            case Pump:
            case PumpAll:
            case Animate:
            case AnimateAll:
            case PutCounter:
            case PutCounterAll:
            case Attach:
            case DealDamage:
            case DamageAll:
            case Destroy:
            case DestroyAll:
            case Tap:
            case TapAll:
            case Untap:
            case Effect:
            case Debuff:
            case Protection:
            case Sacrifice:
            case SacrificeAll:
            case LoseLife:
            case PermanentCreature:
                return false; // for the attack, or removal: the card logic knows when
            default:
                return true;
        }
    }

    /** A body, the commander, a planeswalker, an answer to the board, or mana when that is what is missing. */
    private static boolean isSubstantial(final Player ai, final Card c) {
        return c.isCommander() || c.isPlaneswalker() || c.isCreature() && c.getCMC() >= 2 || WipeJudge.promise(ai, c) > 0
                || rampBonus(ai, c.getFirstSpellAbility()) > 0;
    }

    /** Added to a play's place in the order when it brings mana the AI is short of. */
    static int rampBonus(final Player ai, final SpellAbility sa) {
        if (sa == null || !sa.isSpell() || ai == null || !TableView.isMultiplayer(ai) || !isRamp(sa)) {
            return 0;
        }
        final int mana = ComputerUtilMana.getAvailableManaEstimate(ai, false);
        if (mana >= ENOUGH_MANA) {
            return 0;
        }
        final Card host = sa.getHostCard();
        int wanted = 0;
        boolean land = false;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            land |= c.isLand();
            if (c != host && !c.isLand()) {
                wanted = Math.max(wanted, c.getCMC());
            }
        }
        for (final Card c : ai.getCardsIn(ZoneType.Command)) {
            if (c.isCommander()) {
                wanted = Math.max(wanted, c.getCMC() + 2 * ai.getCommanderCast(c));
            }
        }
        if (Math.min(ENOUGH_MANA, wanted) <= mana) {
            return 0; // everything in hand can be cast as it is
        }
        return land ? 2 : 4;
    }

    /** A permanent that makes mana or makes spells cheaper, or a spell that puts lands into play. */
    private static boolean isRamp(final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (host == null || host.isLand()) {
            return false;
        }
        if (host.isPermanent()) {
            for (final SpellAbility mana : host.getManaAbilities()) {
                if (mana.getPayCosts() == null || !ComputerUtilCost.isSacrificeSelfCost(mana.getPayCosts())) {
                    return true;
                }
            }
            for (final StaticAbility st : host.getStaticAbilities()) {
                if (st.checkMode(StaticAbilityMode.ReduceCost) && "You".equals(st.getParam("Activator"))
                        && !st.getParamOrDefault("ValidCard", "").contains("Self")) {
                    return true;
                }
            }
            return false;
        }
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            if (a.getApi() == ApiType.ChangeZone && a.getParamOrDefault("Origin", "").contains("Library")
                    && "Battlefield".equals(a.getParam("Destination")) && a.getParamOrDefault("ChangeType", "").contains("Land")) {
                return true;
            }
        }
        return false;
    }

    /** Added to the commander's place in the order: a lot the first time, nothing once the tax has made it expensive. */
    static int commanderBonus(final Player ai, final SpellAbility sa) {
        final Card c = sa.getHostCard();
        if (!sa.isSpell() || c == null || !c.isCommander() || !c.isInZone(ZoneType.Command) || !TableView.isMultiplayer(ai)) {
            return 0;
        }
        return Math.max(-1, 2 - ai.getCommanderCast(c));
    }
}
