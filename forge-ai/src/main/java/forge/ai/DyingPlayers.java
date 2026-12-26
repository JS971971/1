package forge.ai;

import forge.game.GameObject;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Players the AI is about to finish with the creatures it has ready (see {@link SureKill}). Whatever they have in play goes
 * with them, so a removal spell on it before the attack is thrown away: it is worth more on somebody who will still be there.
 */
public final class DyingPlayers {
    /** What gets rid of a permanent, or keeps it from doing something: of no use against somebody who leaves the game. */
    private static final Set<ApiType> SPENT_ON = EnumSet.of(ApiType.Destroy, ApiType.ChangeZone, ApiType.DealDamage, ApiType.Debuff,
            ApiType.GainControl, ApiType.Tap, ApiType.TapOrUntap, ApiType.Pump, ApiType.PutCounter, ApiType.Discard, ApiType.LoseLife,
            ApiType.Sacrifice, ApiType.Attach, ApiType.Animate, ApiType.Mill);

    private DyingPlayers() {
    }

    /** Asked before the attack of the AI's own turn, see {@link AiController#getDyingPlayers}. */
    static Set<Player> find(final Player ai) {
        final Set<Player> dying = new HashSet<>();
        for (final SureKill.Plan plan : SureKill.find(ai, new Combat(ai))) {
            dying.add(plan.target());
        }
        return dying;
    }

    public static boolean contains(final Player ai, final Player opp) {
        return ai.getController() instanceof PlayerControllerAi
                && ((PlayerControllerAi) ai.getController()).getAi().getDyingPlayers().contains(opp);
    }

    /** Whether everything that is aimed at belongs to somebody who will be dead after the attack. */
    public static boolean isWasted(final Player ai, final SpellAbility sa, final Collection<? extends GameObject> aim) {
        if (sa == null || sa.isTrigger() || !sa.isSpell() && (sa.getPayCosts() == null || !sa.getPayCosts().hasManaCost())
                || !(ai.getController() instanceof PlayerControllerAi)) {
            return false;
        }
        boolean any = false;
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (!part.usesTargeting()) {
                continue;
            }
            if (!SPENT_ON.contains(part.getApi())) {
                return false;
            }
            final Collection<? extends GameObject> targets = part == sa && aim != null && !aim.isEmpty() ? aim : List.copyOf(part.getTargets());
            for (final GameObject t : targets) {
                final Player who = t instanceof Player ? (Player) t : t instanceof Card && ((Card) t).isInPlay() ? ((Card) t).getController() : null;
                if (who == null || !contains(ai, who)) {
                    return false;
                }
                any = true;
            }
        }
        return any;
    }
}
