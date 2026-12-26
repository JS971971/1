package forge.ai.ability;

import com.google.common.collect.Iterables;

import forge.ai.AiAbilityDecision;
import forge.ai.AiPlayDecision;
import forge.ai.AiPlayerPredicates;
import forge.ai.SpellAbilityAi;
import forge.ai.politics.TablePolitics;
import forge.ai.simulation.TableView;
import forge.game.player.Player;
import forge.game.player.PlayerCollection;
import forge.game.player.PlayerPredicates;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.Map;

public class ChoosePlayerAi extends SpellAbilityAi {
    @Override
    protected AiAbilityDecision canPlay(Player ai, SpellAbility sa) {
        return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
    }

    @Override
    public AiAbilityDecision chkDrawback(Player ai, SpellAbility sa) {
        return canPlay(ai, sa);
    }

    @Override
    protected AiAbilityDecision doTriggerNoCost(Player ai, SpellAbility sa, boolean mandatory) {
        return canPlay(ai, sa);
    }

    /**
     * One of the opponents, with no word in the card script about what for: what follows decides. Somebody who gets something
     * out of it should be the least of the AI's worries, somebody who suffers should be the player who is ahead, or the one the
     * AI has a score to settle with.
     */
    private static Player bestOpponentFor(final Player ai, final SpellAbility sa, final Iterable<Player> choices) {
        final PlayerCollection opponents = new PlayerCollection(choices).filter(PlayerPredicates.isOpponentOf(ai));
        if (opponents.size() < 2) {
            return Iterables.getFirst(choices, null);
        }
        final boolean gift = isGift(sa);
        Player best = null;
        int bestScore = Integer.MIN_VALUE;
        for (final Player p : opponents) {
            int score = TableView.threat(ai, p);
            if (gift) {
                score = -score - Math.max(0, TablePolitics.attackBonus(ai, p));
            } else {
                score += TablePolitics.attackBonus(ai, p); // not somebody the AI has promised to leave alone
            }
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return best;
    }

    /** Whether the chosen player is better off for being chosen. When in doubt it is something bad. */
    private static boolean isGift(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            // what a coin flip, a vote or a choice leads to
            for (final SpellAbility further : part.getAdditionalAbilities().values()) {
                if (isGift(further)) {
                    return true;
                }
            }
            if (part.getApi() == null) {
                continue;
            }
            if (part.getParamOrDefault("NewController", "").contains("Chosen")) {
                return true;
            }
            final boolean theirs = part.getParamOrDefault("Defined", "").contains("Chosen")
                    || part.getParamOrDefault("Controller", "").contains("Chosen") || part.getParamOrDefault("TokenOwner", "").contains("Chosen");
            switch (part.getApi()) {
                case Draw:
                case GainLife:
                case Token:
                case CopyPermanent:
                case CopySpellAbility:
                case BecomeMonarch:
                    if (theirs) {
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    @Override
    public Player chooseSinglePlayer(Player ai, SpellAbility sa, Iterable<Player> choices, Map<String, Object> params) {
        Player chosen = null;
        if (sa.hasParam("Protect")) {
            chosen = new PlayerCollection(choices).min(PlayerPredicates.compareByLife());
        }
        else if ("Curse".equals(sa.getParam("AILogic"))) {
            PlayerCollection curseChoices = new PlayerCollection(choices).filter(PlayerPredicates.isOpponentOf(ai));
            if (!curseChoices.isEmpty()) {
                chosen = curseChoices.max(AiPlayerPredicates.compareByBoardPosition);
            }
            if (chosen == null) {
                chosen = Iterables.getFirst(choices, null);
                System.out.println("No good curse choices. Picking first available: " + chosen);
            }
        }
        else if ("Pump".equals(sa.getParam("AILogic"))) {
            chosen = Iterables.contains(choices, ai) ? ai : Iterables.getFirst(choices, null);
        }
        else if ("BestAllyBoardPosition".equals(sa.getParam("AILogic"))) {
            PlayerCollection prefChoices = new PlayerCollection(choices);
            prefChoices.removeAll(ai.getOpponents());
            if (!prefChoices.isEmpty()) {
                chosen = prefChoices.max(AiPlayerPredicates.compareByBoardPosition);
            }
            if (chosen == null) {
                chosen = Iterables.getFirst(choices, null);
                System.out.println("No good curse choices. Picking first available: " + chosen);
            }
        } else if ("MostCardsInHand".equals(sa.getParam("AILogic"))) {
            int cardsInHand = 0;
            for (final Player p : choices) {
                int hand = p.getCardsIn(ZoneType.Hand).size();
                if (hand >= cardsInHand) {
                    chosen = p;
                    cardsInHand = hand;
                }
            }
        } else if ("LeastCreatures".equals(sa.getParam("AILogic"))) {
            int creats = 50;
            for (final Player p : choices) {
                int curr = p.getCreaturesInPlay().size();
                if (curr <= creats) {
                    chosen = p;
                    creats = curr;
                }
            }
        } else {
            chosen = Iterables.contains(choices, ai) ? ai : bestOpponentFor(ai, sa, choices);
        }
        return chosen;
    }
}
