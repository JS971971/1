package forge.ai;

import forge.ai.politics.TablePolitics;
import forge.ai.simulation.TableView;
import forge.game.ability.ApiType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.spellability.TargetChoices;
import forge.game.zone.ZoneType;

/**
 * Whether a counterspell had better stay in hand. Three opponents cast three times the spells, and most of them are no concern of
 * the AI's: the one Counterspell is for what hits the AI, what answers its own spell, or what would win somebody the game, not for
 * the first mana rock with a mana value of three.
 */
public final class CounterPatience {
    /** On the scale of {@link PlayRelevance#stackValue}: a spell for five mana, or a creature of about that size. */
    private static final int WORTH_IT = 245;
    private static final int LEADER = 40;

    private CounterPatience() {
    }

    public static boolean keepIt(final Player ai, final SpellAbility counter, final SpellAbility top) {
        if (top == null || top.getActivatingPlayer() == null || !counter.isSpell() || counter.isCopied() || !TableView.isMultiplayer(ai)
                || !top.getActivatingPlayer().isOpponentOf(ai)) {
            return false;
        }
        if (ai.getLife() * 2 <= ai.getStartingLife() || ai.getCardsIn(ZoneType.Hand).size() > ai.getMaxHandSize()) {
            return false;
        }
        if (PlayRelevance.threatensAi(ai, top) || aimsAt(ai, top)) {
            return false;
        }
        if ((top.getApi() == ApiType.DestroyAll || top.getApi() == ApiType.DamageAll || top.getApi() == ApiType.ChangeZoneAll)
                && !ai.getCreaturesInPlay().isEmpty()) {
            return false;
        }
        int bar = WORTH_IT;
        final Player caster = top.getActivatingPlayer();
        if (caster.equals(TablePolitics.runawayFor(ai)) || caster.equals(TableView.leader(ai))) {
            bar -= LEADER;
        } else if (TablePolitics.isPartner(ai, caster)) {
            bar += 2 * LEADER;
        }
        int value = PlayRelevance.stackValue(ai, top);
        if (top.getApi() == ApiType.Counter) {
            // in a fight over a spell it is that spell which counts
            for (final SpellAbilityStackInstance si : ai.getGame().getStack()) {
                if (ai.equals(si.getActivatingPlayer())) {
                    return false; // and one of them is the AI's
                }
                if (caster.equals(si.getActivatingPlayer())) {
                    value = Math.max(value, PlayRelevance.stackValue(ai, si.getSpellAbility()));
                }
            }
        }
        return value < bar;
    }

    /** Whatever it does, it is aimed at the AI, or something of the AI's. */
    private static boolean aimsAt(final Player ai, final SpellAbility top) {
        for (SpellAbility part = top; part != null; part = part.getSubAbility()) {
            if (part.usesTargeting()) {
                final TargetChoices t = part.getTargets();
                for (final Player p : t.getTargetPlayers()) {
                    if (p.equals(ai)) {
                        return true;
                    }
                }
                if (t.getTargetCards().stream().anyMatch(c -> ai.equals(c.getController()))) {
                    return true;
                }
                for (final SpellAbility s : t.getTargetSpells()) {
                    if (ai.equals(s.getActivatingPlayer())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
