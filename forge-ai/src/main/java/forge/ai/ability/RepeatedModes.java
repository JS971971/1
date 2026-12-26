package forge.ai.ability;

import forge.ai.ComputerUtilCombat;
import forge.ai.SpellApiToAi;
import forge.ai.WipeJudge;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.ArrayList;
import java.util.List;

/**
 * "Choose three. You may choose the same mode more than once." The ordinary choice wants as many different modes that are each
 * worth a card of their own at the same moment, which hardly ever happens, so these spells were never cast. Here every
 * combination is weighed, and a mode chosen three times is weighed as three times the effect: one damage to each creature does
 * nothing, three damage is a board wipe.
 */
final class RepeatedModes {
    /** All of it together has to be worth about a card and a half. */
    private static final double WORTH_CASTING = 80;
    private static final double KILL = 1000;
    private static final double CARD = 40;

    private RepeatedModes() {
    }

    /** The best combination of modes, or an empty list when none is worth it (or, {@code forced}, when there is none at all). */
    static List<AbilitySub> choose(final Player ai, final SpellAbility sa, final List<AbilitySub> modes, final int count, final boolean forced) {
        final double[][] worth = new double[modes.size()][count + 1];
        for (int m = 0; m < modes.size(); m++) {
            final AbilitySub mode = modes.get(m);
            mode.setActivatingPlayer(ai);
            final boolean wanted = SpellApiToAi.Converter.get(mode).canPlayWithSubs(ai, mode).willingToPlay();
            for (int times = 1; times <= count; times++) {
                worth[m][times] = worth(ai, mode, times, wanted);
            }
        }
        final int[] best = new int[modes.size()];
        final double[] bestWorth = {Double.NEGATIVE_INFINITY};
        fill(worth, new int[modes.size()], 0, count, 0, best, bestWorth);
        final List<AbilitySub> chosen = new ArrayList<>();
        if (bestWorth[0] == Double.NEGATIVE_INFINITY || !forced && bestWorth[0] < WORTH_CASTING) {
            return chosen;
        }
        for (int m = 0; m < best.length; m++) {
            for (int i = 0; i < best[m]; i++) {
                chosen.add(modes.get(m));
            }
        }
        return chosen;
    }

    private static void fill(final double[][] worth, final int[] times, final int mode, final int left, final double sum,
                             final int[] best, final double[] bestWorth) {
        if (mode == times.length) {
            if (left == 0 && sum > bestWorth[0]) {
                bestWorth[0] = sum;
                System.arraycopy(times, 0, best, 0, times.length);
            }
            return;
        }
        for (int n = 0; n <= left; n++) {
            if (worth[mode][n] == Double.NEGATIVE_INFINITY) {
                break; // once is impossible, so is more often
            }
            times[mode] = n;
            fill(worth, times, mode + 1, left - n, sum + worth[mode][n], best, bestWorth);
        }
        times[mode] = 0;
    }

    /** What the mode is worth when it is chosen this many times. */
    private static double worth(final Player ai, final AbilitySub mode, final int times, final boolean wanted) {
        final Card host = mode.getHostCard();
        double life = lifeLost(ai, mode) * times;
        if (life > 0 && ai.getLife() - life < 5) {
            return Double.NEGATIVE_INFINITY;
        }
        life *= 3;
        if (mode.usesTargeting()) {
            // the same target twice is no use, and a second one is for the card logic to find
            return times > 1 ? Double.NEGATIVE_INFINITY : wanted ? 2 * CARD - life : Double.NEGATIVE_INFINITY;
        }
        final ApiType api = mode.getApi();
        if (api == null) {
            return Double.NEGATIVE_INFINITY;
        }
        switch (api) {
            case DamageAll: {
                final int dmg = times * AbilityUtils.calculateAmount(host, mode.getParam("NumDmg"), mode);
                final WipeJudge.Toll toll = WipeJudge.toll(ai, mode, dmg);
                return toll.theirs().isEmpty() ? toll.mine().isEmpty() ? 0 : -toll.loss() : toll.net() - life;
            }
            case DestroyAll:
            case SacrificeAll:
            case PumpAll: {
                final WipeJudge.Toll toll = WipeJudge.toll(ai, mode);
                return times > 1 ? toll.net() : WipeJudge.wipePart(mode) == mode ? toll.net() : wanted ? CARD : 0;
            }
            case DealDamage:
            case LoseLife: {
                final int each = AbilityUtils.calculateAmount(host, mode.getParam(api == ApiType.LoseLife ? "LifeAmount" : "NumDmg"), mode);
                double sum = 0;
                for (final Player p : AbilityUtils.getDefinedPlayers(host, mode.getParamOrDefault("Defined", "You"), mode)) {
                    final int amount = api == ApiType.LoseLife ? times * each
                            : times * ComputerUtilCombat.predictDamageTo(p, each, host, false);
                    if (p.isOpponentOf(ai)) {
                        sum += p.canLoseLife() && p.getLife() <= amount && !p.cantLoseForZeroOrLessLife() ? KILL : 5 * amount;
                    } else {
                        sum -= p.getLife() <= amount ? KILL : 5 * amount;
                    }
                }
                return sum - life;
            }
            case Draw: {
                final int cards = times * (mode.hasParam("NumCards") ? AbilityUtils.calculateAmount(host, mode.getParam("NumCards"), mode) : 1);
                return ai.getCardsIn(ZoneType.Library).size() <= cards + 2 ? Double.NEGATIVE_INFINITY : CARD * cards - life;
            }
            case GainLife:
                return ai.canGainLife() ? 2 * times * AbilityUtils.calculateAmount(host, mode.getParam("LifeAmount"), mode) - life : 0;
            case Token:
            case Proliferate:
                return (wanted || api == ApiType.Token ? CARD : 5) * times - life;
            case ChangeZone: {
                if (!mode.getParamOrDefault("ChangeType", "").contains("Land") || mode.getParamOrDefault("Origin", "").contains("Battlefield")) {
                    return wanted ? CARD * times - life : 0;
                }
                final CardCollection lands = new CardCollection();
                for (final ZoneType z : ZoneType.listValueOf(mode.getParam("Origin"))) {
                    lands.addAll(CardLists.filter(ai.getCardsIn(z), Card::isLand));
                }
                return Math.min(times, lands.size()) * CARD * (ai.getLandsInPlay().size() < 7 ? 1.1 : 0.7) - life;
            }
            default:
                return wanted ? CARD * (times == 1 ? 1 : 1 + 0.5 * (times - 1)) - life : 0;
        }
    }

    /** The life that the mode costs the AI itself ("you draw a card and you lose 1 life"). */
    private static int lifeLost(final Player ai, final AbilitySub mode) {
        int life = 0;
        for (SpellAbility a = mode.getSubAbility(); a != null; a = a.getSubAbility()) {
            if (a.getApi() == ApiType.LoseLife && "You".equals(a.getParamOrDefault("Defined", "You"))) {
                life += AbilityUtils.calculateAmount(a.getHostCard(), a.getParam("LifeAmount"), a);
            }
        }
        return ai.canLoseLife() ? life : 0;
    }
}
