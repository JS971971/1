package forge.ai;

import forge.ai.politics.TablePolitics;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.combat.AttackRequirement;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.player.Player;

import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finishing somebody off at a table of several opponents. The attack logic picks one opponent by board, grudges and style
 * and only asks whether <em>that</em> one can be killed, so it would walk past a player at five life with nothing untapped
 * to hit the leader, or spread lethal damage over two players. Nobody at a real table does that.
 * <p>
 * This looks at every opponent and finds the fewest attackers that kill, whatever is blocked: blockers are given to the
 * attackers they stop the most damage of. Only what is on the table counts, no tricks on either side.
 */
final class SureKill {
    /** Whom to attack with what. */
    record Plan(Player target, List<Card> attackers) {
    }

    private record Hitter(Card card, int damage, int stopped, List<Card> blockers) {
    }

    private SureKill() {
    }

    /**
     * The players that can be killed by separate attacks this turn, the most dangerous first, each with the creatures
     * that do it. Empty in a duel, where the ordinary assault check says the same.
     */
    static List<Plan> find(final Player ai, final Combat combat) {
        return ai.getOpponents().size() < 2 ? new ArrayList<>() : find(ai, combat, null);
    }

    /** The same without one of the AI's creatures, and for any number of opponents. */
    static List<Plan> find(final Player ai, final Combat combat, final Card without) {
        final List<Plan> plans = new ArrayList<>();
        if (ai.cantWin()) {
            return plans;
        }
        final List<Card> free = new ArrayList<>();
        for (final Card c : ai.getCreaturesInPlay()) {
            if (c != without && !combat.isAttacking(c) && c.getNetCombatDamage() > 0 && !AiAttackController.isLostByAttacking(c)) {
                free.add(c);
            }
        }
        final Integer max = combat.getAttackConstraints().getGlobalRestrictions().getMax();
        int room = max == null ? Integer.MAX_VALUE : max - combat.getAttackers().size();
        final Set<Player> done = new HashSet<>();
        while (!free.isEmpty() && room > 0) {
            Plan best = null;
            int bestThreat = Integer.MIN_VALUE;
            for (final Player opp : ai.getOpponents()) {
                if (done.contains(opp) || TablePolitics.isSpared(ai, opp)) {
                    continue;
                }
                final Integer perDefender = combat.getAttackConstraints().getGlobalRestrictions().getDefenderMax().get(opp);
                final List<Card> attackers = fewestThatKill(ai, opp, allowedToAttack(opp, free, combat), perDefender == null ? room : Math.min(room, perDefender));
                if (attackers == null || isSuicide(ai, opp, done, attackers)) {
                    continue;
                }
                int threat = ComputerUtil.evaluateBoardPosition(ai, opp) + TablePolitics.attackBonus(ai, opp);
                if (survives(ai, opp, done, attackers)) {
                    threat += STAYS_ALIVE; // whoever would have killed the AI goes first, whatever grudges there are
                }
                if (threat > bestThreat) {
                    bestThreat = threat;
                    best = new Plan(opp, attackers);
                }
            }
            if (best == null) {
                break;
            }
            plans.add(best);
            done.add(best.target);
            free.removeAll(best.attackers);
            room -= best.attackers.size();
        }
        return plans;
    }

    private static final int STAYS_ALIVE = 100000;

    /** Whether the AI outlives the next round of attacks when this one is gone and its attackers are tapped. */
    private static boolean survives(final Player ai, final Player target, final Set<Player> dead, final List<Card> attackers) {
        final List<Player> others = new ArrayList<>(ai.getOpponents());
        others.remove(target);
        others.removeAll(dead);
        return others.isEmpty() || !isDead(ai, tappedOf(attackers), others);
    }

    private static CardCollection tappedOf(final List<Card> attackers) {
        final CardCollection tapped = new CardCollection();
        for (final Card c : attackers) {
            if (!c.hasKeyword(Keyword.VIGILANCE)) {
                tapped.add(c);
            }
        }
        return tapped;
    }

    /** Without the creatures that have to attack somebody else (a goaded one, say). */
    private static List<Card> allowedToAttack(final Player opp, final List<Card> free, final Combat combat) {
        final List<Card> allowed = new ArrayList<>();
        for (final Card c : free) {
            final AttackRequirement req = combat.getAttackConstraints().getRequirements().get(c);
            int here = 0;
            int most = 0;
            if (req != null) {
                for (final Pair<GameEntity, Integer> r : req.getSortedRequirements()) {
                    most = Math.max(most, r.getRight());
                    if (opp.equals(r.getLeft())) {
                        here = r.getRight();
                    }
                }
            }
            if (here >= most) {
                allowed.add(c);
            }
        }
        return allowed;
    }

    /** Whether the attack would leave the AI dead to the opponents who are still there, when staying home would not. */
    static boolean isSuicide(final Player ai, final Player target, final Set<? extends GameEntity> dead, final List<Card> attackers) {
        final List<Player> others = new ArrayList<>(ai.getOpponents());
        others.remove(target);
        others.removeAll(dead);
        if (others.isEmpty()) {
            return false;
        }
        return isDead(ai, tappedOf(attackers), others) && !isDead(ai, null, others);
    }

    private static boolean isDead(final Player ai, final CardCollection tapped, final List<Player> others) {
        return ComputerUtil.predictNextCombatsRemainingLife(ai, true, false, 0, tapped, others) == Integer.MIN_VALUE;
    }

    /** The fewest of the creatures that kill the player through the best blocks there are, or null. */
    static List<Card> fewestThatKill(final Player ai, final Player opp, final Collection<Card> free, final int room) {
        if (opp.cantLose() || opp.getLife() <= 0 || opp.cantLoseForZeroOrLessLife() || !opp.canLoseLife()) {
            return null;
        }
        final int life = opp.getLife();
        final List<Hitter> hitters = new ArrayList<>();
        int most = 0;
        for (final Card c : free) {
            if (!CombatUtil.canAttack(c, opp) || CombatUtil.getAttackCost(ai.getGame(), c, opp) != null
                    || AiAttackController.isDamageProtected(opp, c)) {
                continue;
            }
            // without the bonuses an ability might give: they are a hope, not a certainty
            final int damage = ComputerUtilCombat.damageIfUnblocked(c, opp, null, true);
            if (damage > 0) {
                hitters.add(new Hitter(c, damage, damage, null));
                most += damage;
            }
        }
        if (most < life || ComputerUtil.hasAFogEffect(opp, ai, true)) {
            return null; // the usual answer, and it was cheap
        }
        // the blocks
        final List<Card> blockers = AiAttackController.getPotentialCombatCreatures(opp);
        for (int i = 0; i < hitters.size(); i++) {
            final Hitter h = hitters.get(i);
            final List<Card> can = new ArrayList<>();
            int wall = 0;
            for (final Card b : blockers) {
                if (CombatUtil.canBlock(h.card, b)) {
                    can.add(b);
                    wall += Math.max(0, b.getLethalDamage());
                }
            }
            int stopped = can.isEmpty() ? 0 : h.damage;
            if (stopped > 0 && h.card.hasKeyword(Keyword.TRAMPLE) && !h.card.hasKeyword(Keyword.DEATHTOUCH)) {
                stopped = Math.min(stopped, wall);
            }
            hitters.set(i, new Hitter(h.card, h.damage, stopped, can));
        }
        // those nobody can stop come first, then the hardest hitters
        hitters.sort(Comparator.comparingInt((Hitter h) -> h.damage - h.stopped).thenComparingInt(Hitter::damage).reversed());
        final List<Hitter> sent = new ArrayList<>();
        for (final Hitter h : hitters) {
            if (sent.size() >= room) {
                return null;
            }
            sent.add(h);
            if (damageThroughBlocks(sent) >= life) {
                // the weakest may not have been needed after all
                for (int i = sent.size() - 1; i >= 0 && sent.size() > 1; i--) {
                    final Hitter out = sent.remove(i);
                    if (damageThroughBlocks(sent) < life) {
                        sent.add(i, out);
                    }
                }
                final List<Card> result = new ArrayList<>();
                sent.forEach(s -> result.add(s.card));
                return result;
            }
        }
        return null;
    }

    /**
     * The damage that is left when the blockers stop as much as they can. An attacker that needs two blockers counts as
     * stopped by one, so this is never too high. Taking the attackers by the damage a block stops, and giving each one a
     * blocker if the blocks made so far can be rearranged for it, is the best the defender can do.
     */
    private static int damageThroughBlocks(final List<Hitter> sent) {
        final List<Hitter> order = new ArrayList<>(sent);
        order.sort(Comparator.comparingInt(Hitter::stopped).reversed());
        final Map<Card, List<Hitter>> blocks = new HashMap<>();
        int damage = 0;
        for (final Hitter h : order) {
            damage += h.damage;
            if (h.stopped > 0 && giveBlocker(h, blocks, new HashSet<>())) {
                damage -= h.stopped;
            }
        }
        return damage;
    }

    private static boolean giveBlocker(final Hitter h, final Map<Card, List<Hitter>> blocks, final Set<Card> tried) {
        for (final Card b : h.blockers) {
            if (!tried.add(b)) {
                continue;
            }
            final List<Hitter> busy = blocks.computeIfAbsent(b, k -> new ArrayList<>());
            if (b.canBlockAny() || busy.size() <= b.canBlockAdditional()) {
                busy.add(h);
                return true;
            }
            for (int i = 0; i < busy.size(); i++) {
                final Hitter other = busy.get(i);
                if (giveBlocker(other, blocks, tried)) {
                    busy.set(i, h);
                    return true;
                }
            }
        }
        return false;
    }

    /** The attacks of the plans, as they are declared. */
    static Map<Card, GameEntity> attacks(final List<Plan> plans) {
        final Map<Card, GameEntity> all = new LinkedHashMap<>();
        for (final Plan p : plans) {
            p.attackers.forEach(c -> all.put(c, p.target));
        }
        return all;
    }
}
