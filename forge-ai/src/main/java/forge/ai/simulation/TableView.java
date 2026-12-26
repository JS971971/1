package forge.ai.simulation;

import forge.ai.PlayerControllerAi;
import forge.ai.AiController;
import forge.ai.AiProps;
import forge.ai.CommanderReturn;
import forge.ai.WipeJudge;
import forge.ai.politics.TablePolitics;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.player.PlayerCollection;
import forge.game.zone.ZoneType;

import java.util.Arrays;

/**
 * How a position looks to a player at a table with several opponents (a Commander pod).
 * <p>
 * The evaluator the rollouts share was made for two players: it subtracts the board of every opponent in full, averages
 * their life totals, and most terms look at the "weakest opponent" only. At a table of four that makes the AI value a
 * removal spell on a harmless board as much as one on the board that is about to win, see ten points of damage as next
 * to nothing, and even score a kill as a loss on life (the low life total leaves the average). The terms here correct
 * that, and are zero as soon as a single opponent is left, so duels are scored exactly as before.
 */
public final class TableView {
    /** What the opponents' boards weigh together against the AI's own; how that is split depends on the threat focus. */
    private static final double TABLE_WEIGHT = 1.3;
    /** A player out of the game: one opponent less to beat, and one less who can answer or attack the AI. */
    static final int ELIMINATION_VALUE = 700;
    /** Per point of life missing from a starting total, rising to twice as much as the opponent gets close to dead. */
    private static final double LIFE_PRESSURE = 2.5;
    private static final int OPPONENT_CARD_VALUE = 12;
    /** The threat focus of a style that has no preference for attacking the leader or anybody else. */
    private static final int NEUTRAL_FOCUS = 60;

    /** The settings of one AI player for games with several opponents, from its profile (see {@link AiProps}). */
    public static final class Style {
        /** Percent: how much life totals and knocking players out matter. */
        public int aggression = 100;
        /** Percent of the attention that goes to the strongest opponent; an even split between three would be 33. */
        public int threatFocus = 60;
        /** Percent of the usual interest in what an opponent has, by player id: grudges, promises, somebody running away with it. */
        private java.util.Map<Integer, Integer> attention = java.util.Map.of();

        static Style fromProfile(final AiController ai) {
            final Style s = new Style();
            s.aggression = clamp(ai.getIntProperty(AiProps.TABLE_AGGRESSION), 0, 400);
            s.threatFocus = clamp(ai.getIntProperty(AiProps.TABLE_THREAT_FOCUS), 0, 100);
            s.attention = TablePolitics.attention(ai.getPlayer());
            return s;
        }

        private double attention(final Player opp) {
            return attention.getOrDefault(opp.getId(), 100) / 100.0;
        }

        private static int clamp(final int v, final int min, final int max) {
            return Math.max(min, Math.min(max, v));
        }
    }

    private TableView() {
    }

    /** Whether more than one opponent is still in the game. */
    public static boolean isMultiplayer(final Player ai) {
        return ai != null && ai.getOpponents().size() > 1;
    }

    /**
     * How a play style chooses whom to attack.
     *
     * @param leader      the strongest opponent, null when the style does not care
     * @param leaderBonus added to the leader's score (negative: the style would rather pick on somebody else)
     * @param weakest     the opponent with the least life, null when the style does not care
     * @param weakBonus   added to the weakest opponent's score
     * @param board       percent of the usual weight for what an opponent has in play
     * @param weakness    percent of the usual weight for an opponent low on life
     */
    public record Taste(Player leader, int leaderBonus, Player weakest, int weakBonus, int board, int weakness) {
        private static final Taste NONE = new Taste(null, 0, null, 0, 100, 100);
    }

    /** Whom the AI likes to attack at a table of several opponents. Not asked in copies of the game: those are for the moves. */
    public static Taste taste(final Player ai) {
        if (!isMultiplayer(ai) || ai.getGame().isSimulationCopy() || !(ai.getController() instanceof PlayerControllerAi)) {
            return Taste.NONE;
        }
        final AiController controller = ((PlayerControllerAi) ai.getController()).getAi();
        if (!controller.getBoolProperty(AiProps.TABLE_AWARE)) {
            return Taste.NONE;
        }
        final int off = Style.fromProfile(controller).threatFocus - NEUTRAL_FOCUS;
        if (off >= 0) {
            return off == 0 ? Taste.NONE : new Taste(leader(ai), 8 * off, null, 0, 100, Math.max(30, 100 - 2 * off));
        }
        return new Taste(leader(ai), 8 * off, ai.getWeakestOpponent(), -14 * off, Math.max(30, 100 + 2 * off), 100 - 2 * off);
    }

    /** The value of what a player has on the battlefield, by the same rules as {@link GameStateEvaluator}. */
    static int boardValue(final Game game, final Player viewer, final Player owner, final GameStateEvaluator eval) {
        int sum = 0;
        for (final Card c : owner.getCardsIn(ZoneType.Battlefield)) {
            if (!DonateCombo.isGiftedTarget(viewer, c)) {
                sum += eval.evalCard(game, viewer, c);
            }
        }
        return sum;
    }

    /**
     * The weights of the opponents' boards, strongest first. They add up to {@link #TABLE_WEIGHT} for any number of
     * opponents, so that an AI at a table of four does not see itself three times behind when it is level with everyone.
     */
    static double[] weights(final int opponents, final int threatFocus) {
        final double[] w = new double[opponents];
        final double even = 1.0 / opponents;
        final double first = Math.max(even, threatFocus / 100.0);
        for (int i = 0; i < opponents; i++) {
            w[i] = TABLE_WEIGHT * (i == 0 ? first : (1 - first) / (opponents - 1));
        }
        return w;
    }

    /** What has to be added to the shared evaluation of a position when there are, or were, several opponents. */
    static int adjust(final Player simAi, final Style style) {
        if (style == null) {
            return 0;
        }
        final Game game = simAi.getGame();
        int gone = 0;
        for (final Player p : game.getLostPlayers()) {
            if (p.isOpponentOf(simAi)) {
                gone++;
            }
        }
        final PlayerCollection opponents = simAi.getOpponents();
        if (opponents.size() + gone < 2) {
            return 0;
        }
        final double aggression = style.aggression / 100.0;
        double adj = gone * (ELIMINATION_VALUE * (0.5 + 0.5 * aggression));
        final GameStateEvaluator eval = new GameStateEvaluator();
        final int n = opponents.size();
        final int[] boards = new int[n];
        for (int i = 0; i < n; i++) {
            boards[i] = boardValue(game, simAi, opponents.get(i), eval);
        }
        final int[] sorted = boards.clone();
        Arrays.sort(sorted);
        final double[] w = weights(n, style.threatFocus);
        for (int i = 0; i < n; i++) {
            adj += sorted[n - 1 - i] * (1 - w[i]); // the evaluator took the whole board off already
        }
        for (int i = 0; i < n; i++) {
            final double more = style.attention(opponents.get(i)) - 1;
            if (more != 0) {
                int rank = 0;
                while (sorted[n - 1 - rank] != boards[i]) {
                    rank++;
                }
                adj -= boards[i] * w[rank] * more;
            }
        }
        for (final Player opp : opponents) {
            if (opp.cantLoseForZeroOrLessLife() || !opp.canLoseLife()) {
                continue;
            }
            final double start = Math.max(1, opp.getStartingLife());
            final double missing = Math.max(0, Math.min(start, start - opp.getLife()));
            adj += aggression * style.attention(opp) * LIFE_PRESSURE * missing * (1 + missing / start);
        }
        // a commander in the command zone is not gone: its owner still has most of it, as long as it can be paid
        for (int i = 0; i < n; i++) {
            for (final Card c : opponents.get(i).getCardsIn(ZoneType.Command)) {
                if (c.isCommander() && c.isCreature()) {
                    adj -= eval.evalCard(game, simAi, c) * (1 - CommanderReturn.priceShare(c)) * TABLE_WEIGHT / n;
                }
            }
        }
        // a Nevinyrral's Disk on the table: the wipe it promises, not its mana value, is what it is there for
        for (final Card c : simAi.getCardsIn(ZoneType.Battlefield)) {
            if (!c.isCreature() && !c.isLand()) {
                adj += 0.6 * WipeJudge.promise(simAi, c);
            }
        }
        return (int) Math.round(adj);
    }

    /** How much of a threat an opponent is: what they have in play, cards in hand, and how close they are to dying. */
    public static int threat(final Player viewer, final Player opp) {
        int t = boardValue(viewer.getGame(), viewer, opp, new GameStateEvaluator());
        t += OPPONENT_CARD_VALUE * opp.getCardsIn(ZoneType.Hand).size();
        t += 2 * Math.max(0, opp.getLife());
        t += 60 * viewer.getCounters(CounterEnumType.POISON);
        return t;
    }

    /** The opponent who is furthest ahead: whose permanents and spells matter most. Null when there is none. */
    public static Player leader(final Player ai) {
        Player best = null;
        int bestThreat = Integer.MIN_VALUE;
        for (final Player opp : ai.getOpponents()) {
            final int t = threat(ai, opp);
            if (t > bestThreat) {
                bestThreat = t;
                best = opp;
            }
        }
        return best;
    }
}
