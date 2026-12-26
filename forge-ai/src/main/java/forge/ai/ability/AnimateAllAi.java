package forge.ai.ability;

import forge.ai.AiAbilityDecision;
import forge.ai.AiPlayDecision;
import forge.ai.ComputerUtilCard;
import forge.ai.SpellAbilityAi;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardLists;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class AnimateAllAi extends SpellAbilityAi {

    @Override
    protected AiAbilityDecision canPlay(Player aiPlayer, SpellAbility sa) {
        String logic = sa.getParamOrDefault("AILogic", "");

        if ("CreatureAdvantage".equals(logic) && !aiPlayer.getCreaturesInPlay().isEmpty()) {
            // TODO: improve this or implement a better logic for abilities like Oko, the Trickster ultimate
            for (Card c : aiPlayer.getCreaturesInPlay()) {
                if (ComputerUtilCard.doesCreatureAttackAI(aiPlayer, c)) {
                    return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
                }
            }
        }

        if ("Always".equals(logic)) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }
        return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }

    @Override
    protected AiAbilityDecision doTriggerNoCost(Player aiPlayer, SpellAbility sa, boolean mandatory) {
        if (mandatory) {
            return super.doTriggerNoCost(aiPlayer, sa, mandatory);
        }
        if (!sa.hasParam("AILogic") && (sa.hasParam("Power") || sa.hasParam("Toughness")) && sa.hasParam("ValidCards")) {
            return makesUsBigger(aiPlayer, sa) ? new AiAbilityDecision(100, AiPlayDecision.WillPlay)
                    : new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }
        return canPlay(aiPlayer, sa);
    }

    /** "You may have the base power and toughness of your other creatures become 4/4": yes, when it adds up to more. */
    private static boolean makesUsBigger(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        int gain = 0;
        for (final Card c : CardLists.getValidCards(ai.getGame().getCardsIn(ZoneType.Battlefield), sa.getParam("ValidCards"), ai, host, sa)) {
            int change = 0;
            if (sa.hasParam("Power")) {
                change += 2 * (AbilityUtils.calculateAmount(host, sa.getParam("Power"), sa) - c.getCurrentPower());
            }
            if (sa.hasParam("Toughness")) {
                change += AbilityUtils.calculateAmount(host, sa.getParam("Toughness"), sa) - c.getCurrentToughness();
            }
            gain += c.getController().isOpponentOf(ai) ? -change : change;
        }
        return gain > 0;
    }

}
