package forge.ai;

import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Plays that can wait until after the attack, and must: the creature that would finish somebody is not tapped for a counter or a
 * 1/1 token before combat, and the board that wins the game right now is not wiped. Also asked with one opponent left.
 */
public final class KillFirst {
    private static final Set<ApiType> WIPES = EnumSet.of(ApiType.DestroyAll, ApiType.DamageAll, ApiType.ChangeZoneAll, ApiType.SacrificeAll);
    /** Small things that are as good after combat. */
    private static final Set<ApiType> SMALL = EnumSet.of(ApiType.PutCounter, ApiType.GainLife, ApiType.Scry, ApiType.Surveil);

    private KillFirst() {
    }

    /** Whether the play gives away a kill, or a free hit, that the AI has on the board. */
    public static boolean canWait(final Player ai, final SpellAbility sa) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (sa == null || sa.isTrigger() || sa.isManaAbility() || ai.getGame().isSimulationCopy() || !ph.isPlayerTurn(ai)
                || ph.getPhase().isBefore(PhaseType.MAIN1) || !ph.getPhase().isBefore(PhaseType.COMBAT_DECLARE_ATTACKERS)
                || !ai.getGame().getStack().isEmpty()) {
            return false;
        }
        final Card host = sa.getHostCard();
        if (sa.isActivatedAbility() && host != null && host.isCreature() && host.isInPlay() && !host.isSick() && host.getNetCombatDamage() > 0
                && sa.getPayCosts() != null && sa.getPayCosts().hasTapCost()) {
            if (SMALL.contains(sa.getApi()) && host.getNetCombatDamage() > 1 && hitsForFree(ai, host)) {
                return true;
            }
            final int kills = SureKill.find(ai, new Combat(ai), null).size();
            return kills > 0 && SureKill.find(ai, new Combat(ai), host).size() < kills;
        }
        return isWipe(sa) && hitsAnAttacker(sa, SureKill.find(ai, new Combat(ai), null));
    }

    /** There is somebody to attack who has no creature that could block it. */
    private static boolean hitsForFree(final Player ai, final Card attacker) {
        for (final Player opp : ai.getOpponents()) {
            if (CombatUtil.canAttack(attacker, opp) && CombatUtil.getAttackCost(ai.getGame(), attacker, opp) == null
                    && !opp.getCreaturesInPlay().anyMatch(b -> !b.isTapped() && CombatUtil.canBlock(attacker, b))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWipe(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != null && WIPES.contains(part.getApi())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hitsAnAttacker(final SpellAbility sa, final List<SureKill.Plan> kills) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == null || !WIPES.contains(part.getApi())) {
                continue;
            }
            final String valid = part.getParam(part.getApi() == ApiType.ChangeZoneAll ? "ChangeType" : "ValidCards");
            for (final SureKill.Plan kill : kills) {
                for (final Card c : kill.attackers()) {
                    if (valid != null && c.isValid(valid.split(","), sa.getActivatingPlayer(), sa.getHostCard(), part)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
