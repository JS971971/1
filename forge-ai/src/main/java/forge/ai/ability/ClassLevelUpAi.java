package forge.ai.ability;

import forge.ai.AiAbilityDecision;
import forge.ai.AiPlayDecision;
import forge.ai.SpellAbilityAi;
import forge.ai.SpellApiToAi;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;

public class ClassLevelUpAi extends SpellAbilityAi {
    /** Whether all the level brings is something for the AI's creatures. */
    private static boolean isForCreatures(final Card host, final int level) {
        boolean any = false;
        for (final StaticAbility level1 : host.getStaticAbilities()) {
            if (!level1.isClassLevelNAbility(level)) {
                continue;
            }
            for (final String kind : new String[] {"AddTrigger", "AddStaticAbility", "AddAbility", "AddReplacementEffect"}) {
                if (!level1.hasParam(kind)) {
                    continue;
                }
                for (final String name : level1.getParam(kind).split(" & ")) {
                    final String script = AbilityUtils.getSVar(level1, name);
                    any = true;
                    boolean creatures = script.contains("Creature.YouCtrl");
                    final int at = script.indexOf("Execute$ ");
                    if (!creatures && at >= 0) {
                        creatures = AbilityUtils.getSVar(level1, script.substring(at + 9).split("[ |]")[0]).contains("Creature.YouCtrl");
                    }
                    if (!creatures) {
                        return false;
                    }
                }
            }
        }
        return any;
    }

    @Override
    protected AiAbilityDecision canPlay(Player aiPlayer, SpellAbility sa) {
        // TODO does leveling up affect combat? Otherwise wait for Main2
        Card host = sa.getHostCard();
        final int level = host.getClassLevel() + 1;
        if (aiPlayer.getCreaturesInPlay().isEmpty() && isForCreatures(host, level)) {
            return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi); // "creatures you control have haste", with none in play
        }
        for (StaticAbility stAb : host.getStaticAbilities()) {
            if (!stAb.hasParam("AddTrigger") || !stAb.isClassLevelNAbility(level)) {
                continue;
            }
            for (String sTrig : stAb.getParam("AddTrigger").split(" & ")) {
                Trigger t = host.getTriggerForStaticAbility(AbilityUtils.getSVar(stAb, sTrig), stAb);
                if (t.getMode() != TriggerType.ClassLevelGained) {
                    continue;
                }
                SpellAbility effect = t.ensureAbility();
                effect.setActivatingPlayer(aiPlayer);
                if (!SpellApiToAi.Converter.get(effect).doTrigger(aiPlayer, effect, false)) {
                    return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
                }
            }
        }
        return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
    }

}
