package forge.ai.simulation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import forge.ai.ComputerUtil;
import forge.ai.ComputerUtilCost;
import forge.ai.PlayerControllerAi;
import forge.card.mana.ManaAtom;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameLogEntryType;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CounterEnumType;
import forge.game.cost.CostDiscard;
import forge.game.cost.CostPart;
import forge.game.cost.CostPayLife;
import forge.game.cost.CostSacrifice;
import forge.game.event.GameEventAddLog;
import forge.game.keyword.Keyword;
import forge.game.mana.Mana;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.AITimeoutTracker;

/**
 * Finds combos by trying them out, with any number of opponents and for any cards.
 * <p>
 * The other loop plans of this package ({@link LoopRunner} and what it calls) each know one combo by the names of its
 * cards. This one knows none. It plays short lines of the AI's own cards in copies of the game and compares positions: when a
 * line comes back to a position that is <i>at least as good as an earlier one in every respect and better in one</i> (more
 * mana, one more token, a point of life off an opponent...), the steps in between can be repeated for ever. That is a loop,
 * whoever printed the cards. What it gives in a round decides what it is good for:
 * <ul>
 *   <li><b>damage, drain, mill</b>: go round until nobody else is left. The target moves on to the next opponent when one is
 *       out, and a loop that costs life is only started when the life lasts;</li>
 *   <li><b>mana</b>: only with something to spend it on that wins, which is tried out too, with the pool filled up. After a
 *       few rounds that everybody can answer the rest is taken as read (a shortcut, rule 732) instead of tapping the same
 *       artifact three hundred times;</li>
 *   <li><b>creatures</b>: until there are enough to attack everybody dead, or a good crowd when they cannot attack yet.</li>
 * </ul>
 * A line that simply wins without any loop is found in the same way.
 * <p>
 * <b>What is tried.</b> Trying everything would take for ever, so only cards that look like a part of a machine are: the pieces of
 * a combo of the lists ({@link ComboCatalog}) that is complete, and cards that untap, copy, sacrifice, return, flicker, drain
 * or make a lot of mana. Without two of those nothing is tried and nothing is spent.
 * <p>
 * <b>Hidden cards stay hidden</b>: libraries and the hands of others are shuffled in the copy before anything is tried.
 */
public final class ComboSeeker {
    /** Rounds that are really played before a mana loop is cut short. */
    private static final int ROUNDS_SHOWN = 3;
    /** The most creatures a loop makes: enough for a table at 40 life each, and still a game that can be displayed. */
    private static final int ARMY_MAX = 130;
    /** Creatures made when they cannot attack this turn: the table gets one turn to find an answer. */
    private static final int ARMY_LATER = 40;
    private static final int ROUNDS_MAX = 500;
    /** Steps of a line before and in the loop. */
    private static final int DEPTH_MAX = 7;
    private static final int RESOLVE_MAX = 700;
    private static final boolean TRACE_TRIES = Boolean.getBoolean("combo.tries");

    // -------------------------------------------------------------------------------------------- steps and lines

    enum Kind { PLAY, FLOAT }

    private static final int MOST = Integer.MAX_VALUE;

    /** What a step is aimed at: a player ("the opponent whose turn it is to go") or a card by its name. */
    private static final class Aim {
        final boolean opponent;
        final boolean self;
        final String card;
        final boolean mine;

        Aim(final boolean opponent, final boolean self, final String card, final boolean mine) {
            this.opponent = opponent;
            this.self = self;
            this.card = card;
            this.mine = mine;
        }

        @Override
        public String toString() {
            return opponent ? "an opponent" : self ? "itself" : card;
        }
    }

    /** One thing the AI does, written down so that it can be found again in another copy of the game or a round later. */
    static final class Step {
        final Kind kind;
        final String host;
        final ZoneType zone;
        final String text;
        final List<Aim> aims;
        final String fodder;
        /** X: 0 = there is none, MOST = as much as can be paid, else that much. */
        final int x;

        private Step(final Kind kind, final String host, final ZoneType zone, final String text, final List<Aim> aims,
                     final String fodder, final int x) {
            this.kind = kind;
            this.host = host;
            this.zone = zone;
            this.text = text;
            this.aims = aims;
            this.fodder = fodder;
            this.x = x;
        }

        /** @param what "rocks" (all but the lands), "all", or "treasure" (what is sacrificed for mana) */
        static Step floatMana(final String what) {
            return new Step(Kind.FLOAT, what, ZoneType.Battlefield, "", Collections.emptyList(), null, 0);
        }

        String key() {
            return kind + "|" + host + "|" + zone + "|" + text + "|" + aims + "|" + fodder + "|" + x;
        }

        @Override
        public String toString() {
            if (kind == Kind.FLOAT) {
                return "tap for mana (" + host + ")";
            }
            return host + (aims.isEmpty() ? "" : " -> " + aims) + (fodder == null ? "" : " (with " + fodder + ")") + (x > 0 && x != MOST ? " X=" + x : "")
                    + (zone == ZoneType.Battlefield ? "*" : "");
        }
    }

    enum Payoff {
        /** Everybody else is out when the line is through. */ WIN,
        /** The loop itself takes the others out. */ GRIND,
        /** Somebody else is out when the line is through, not everybody. */ KILL,
        /** Mana for a finisher that wins. */ MANA,
        /** Life for a finisher that is paid with it. */ LIFE,
        /** Creatures that attack this turn. */ ARMY,
        /** One combat after another (Godo with a Helm of the Host). */ COMBATS,
        /** Creatures that have to wait a turn. */ ARMY_LATER
    }

    static final class Line {
        final List<Step> setup;
        final List<Step> cycle;
        final List<Step> finish;
        final Payoff payoff;
        final int manaGoal;
        /** What the search was looking at: the choices on the way are made with the same cards in mind as when it was tried. */
        final Set<String> pieces = new LinkedHashSet<>();

        Line(final List<Step> setup, final List<Step> cycle, final List<Step> finish, final Payoff payoff, final int manaGoal) {
            this.setup = setup;
            this.cycle = cycle;
            this.finish = finish;
            this.payoff = payoff;
            this.manaGoal = manaGoal;
        }

        @Override
        public String toString() {
            return payoff + " setup=" + setup + " cycle=" + cycle + " finish=" + finish;
        }
    }

    // ------------------------------------------------------------------------------------------------- the focus

    /**
     * The pieces of the line that a player is going through, here or in a copy: the triggers on the way are aimed with
     * the line in mind ("untap target permanent" untaps the piece), and none of them stops because it fired often.
     * Kept by the AI of the player and not in a map: a player and its copies are equal to each other.
     */
    private static Set<String> focusOf(final Player ai) {
        return ai != null && ai.getController() instanceof PlayerControllerAi pc ? pc.getAi().getComboPieces() : null;
    }

    /** Whether the player is in the middle of a line. */
    public static boolean inLine(final Player ai) {
        return focusOf(ai) != null;
    }

    private static void focus(final Player ai, final Set<String> names) {
        if (ai.getController() instanceof PlayerControllerAi pc) {
            pc.getAi().setComboPieces(names);
        }
    }

    /** "You may draw a card" from a piece of the line: yes, until the library is nearly gone. Null for no opinion. */
    public static Boolean drawsForTheLine(final Player ai, final SpellAbility sa) {
        if (sa == null || sa.getApi() != ApiType.Draw || sa.usesTargeting() || !isPiece(ai, sa.getHostCard())) {
            return null;
        }
        return ai.getCardsIn(ZoneType.Library).size() > 3;
    }

    /** Whether a card is one of the pieces of the line that the player is going through. */
    public static boolean isPiece(final Player ai, final Card c) {
        final Set<String> names = focusOf(ai);
        return names != null && c != null && names.contains(c.getName());
    }

    /**
     * "Return a creature you control to its owner's hand" in the middle of a line: the piece that does something as it enters,
     * the cheapest first. Null for no opinion.
     */
    public static Card returnForTheLine(final Player ai, final Iterable<Card> options, final ZoneType destination) {
        if (destination != ZoneType.Hand || !inLine(ai) || options == null) {
            return null;
        }
        Card best = null;
        for (final Card c : options) {
            if (!c.isInZone(ZoneType.Battlefield) || !isPiece(ai, c) || c.isToken()) {
                continue;
            }
            boolean enters = false;
            for (final forge.game.trigger.Trigger t : c.getTriggers()) {
                enters |= t.getMode() == forge.game.trigger.TriggerType.ChangesZone && "Battlefield".equals(t.getParam("Destination"));
            }
            if (enters && (best == null || c.getCMC() < best.getCMC())) {
                best = c;
            }
        }
        return best;
    }

    /** "Untap up to five lands": those that make the colour the line lacks, then the ones that make the most; null for no opinion. */
    public static CardCollection untapForTheLine(final Player ai, final CardCollectionView options, final SpellAbility sa, final int max) {
        if (!inLine(ai) || sa == null || sa.getApi() != ApiType.Untap || max < 1) {
            return null;
        }
        final byte color = colorForTheLine(ai, (byte) (ManaAtom.WHITE | ManaAtom.BLUE | ManaAtom.BLACK | ManaAtom.RED | ManaAtom.GREEN));
        final List<Card> own = new ArrayList<>();
        for (final Card c : options) {
            if (ai.equals(c.getController()) && c.isTapped()) {
                own.add(c);
            }
        }
        own.sort(Comparator.comparingInt((Card c) -> {
            int most = 0;
            for (final SpellAbility ma : c.getManaAbilities()) {
                ma.setActivatingPlayer(ai);
                most = Math.max(most, 10 * amount(ma) + (color != 0 && ma.canProduce(Position.letter(color)) ? 5 : 0));
            }
            return -most;
        }));
        return new CardCollection(own.subList(0, Math.min(max, own.size())));
    }

    /** Aims a trigger or a copy for the line the player is going through; false when the normal choice should be made. */
    public static boolean aimForTheLine(final Player ai, final SpellAbility sa) {
        final Set<String> names = ai == null || sa == null ? null : focusOf(ai);
        if (names == null || !ai.equals(sa.getActivatingPlayer())) {
            return false;
        }
        boolean aimed = false;
        try {
            for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
                if (!a.usesTargeting()) {
                    continue;
                }
                final GameEntity target = triggerTarget(ai, a, names);
                if (target == null) {
                    return false;
                }
                a.resetTargets();
                a.getTargets().add(target);
                if (!a.isTargetNumberValid()) {
                    a.resetTargets();
                    return false;
                }
                aimed = true;
            }
        } catch (final RuntimeException e) {
            return false;
        }
        return aimed;
    }

    /** The colour that the pieces of the line lack most, of those offered; 0 for no opinion. */
    public static byte colorForTheLine(final Player ai, final byte offered) {
        final Set<String> names = ai == null ? null : focusOf(ai);
        if (names == null) {
            return 0;
        }
        final int[] lack = new int[5];
        for (final Card c : ai.getCardsIn(List.of(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Graveyard, ZoneType.Exile, ZoneType.Command))) {
            if (!names.contains(c.getName())) {
                continue;
            }
            if (!c.isInZone(ZoneType.Battlefield)) {
                addColors(c.getManaCost(), lack, 2);
                continue;
            }
            for (final SpellAbility sa : c.getSpellAbilities()) {
                if (sa.isActivatedAbility() && sa.getPayCosts() != null && sa.getPayCosts().hasManaCost()) {
                    addColors(sa.getPayCosts().getTotalMana(), lack, 1);
                }
            }
        }
        final Position now = new Position(ai);
        int best = -1;
        for (int i = 0; i < 5; i++) {
            if ((offered & Position.COLORS[i]) != 0 && lack[i] > 0 && (best < 0 || lack[i] - 2 * now.mana[i] > lack[best] - 2 * now.mana[best])) {
                best = i;
            }
        }
        return best < 0 ? 0 : Position.COLORS[best];
    }

    private static void addColors(final forge.card.mana.ManaCost cost, final int[] into, final int weight) {
        if (cost == null || cost.isNoCost()) {
            return;
        }
        for (final forge.card.mana.ManaCostShard shard : cost) {
            for (int i = 0; i < 5; i++) {
                if (!shard.isGeneric() && (shard.getColorMask() & Position.COLORS[i]) != 0) {
                    into[i] += weight;
                }
            }
        }
    }

    private static GameEntity triggerTarget(final Player ai, final SpellAbility a, final Set<String> names) {
        final ApiType api = a.getApi();
        if (api == ApiType.DealDamage || api == ApiType.LoseLife || api == ApiType.Mill) {
            final Player opp = victim(ai, a);
            return opp != null && a.canTarget(opp) ? opp : null;
        }
        final boolean flicker = api == ApiType.ChangeZone && "Battlefield".equals(a.getParam("Origin"))
                && !"Hand".equals(a.getParam("Destination")) && !"Graveyard".equals(a.getParam("Destination"))
                && !"Library".equals(a.getParam("Destination")) && a.getSubAbility() != null;
        final boolean untap = api == ApiType.Untap || api == ApiType.TapOrUntap || api == ApiType.GainControl && a.getSubAbility() != null
                && hasApi(a, ApiType.Untap);
        if (!untap && !flicker) {
            return null;
        }
        Card best = null;
        int bestScore = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c == a.getHostCard() && flicker || !a.canTarget(c)) {
                continue;
            }
            int score = 0;
            if (c.isTapped()) {
                score += 10;
                for (final SpellAbility own : c.getSpellAbilities()) {
                    if (own.isActivatedAbility() && own.getPayCosts() != null && own.getPayCosts().hasTapCost()) {
                        score += own.isManaAbility() ? 5 : 20;
                    }
                }
            }
            if (names.contains(c.getName())) {
                score += 15;
            }
            if (score > bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return bestScore >= 10 ? best : null;
    }

    private static boolean hasApi(final SpellAbility sa, final ApiType api) {
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            if (a.getApi() == api) {
                return true;
            }
        }
        return false;
    }

    /** The opponent that goes next: the one closest to the end that the ability can be aimed at. */
    static Player victim(final Player ai, final SpellAbility sa) {
        Player best = null;
        final boolean mill = sa.getApi() == ApiType.Mill;
        for (final Player opp : ai.getOpponents()) {
            if (!opp.isInGame() || opp.hasLost() || !sa.canTarget(opp) || !mill && opp.getLife() <= 0) {
                continue;
            }
            final int left = mill ? opp.getCardsIn(ZoneType.Library).size() : opp.getLife();
            if (mill && left == 0) {
                continue;
            }
            if (best == null || left < (mill ? best.getCardsIn(ZoneType.Library).size() : best.getLife())) {
                best = opp;
            }
        }
        return best;
    }

    // --------------------------------------------------------------------------------------------- the real game

    private Line line;
    /** Where in the line: part 0 setup, 1 cycle, 2 finish. */
    private int part;
    private int at;
    private int rounds;
    private int turn = -1;
    private Position roundStart;
    /** What the position looked like when a search found nothing. */
    private String barren;
    private int searchesThisTurn;
    private String lastReport = "";

    /** What the last search did, for the log and the tests. */
    public String report() {
        return lastReport;
    }

    public Line current() {
        return line;
    }

    private void drop(final Player ai, final String why) {
        if (line != null) {
            VetoLog.note(ai, "combo-line dropped | " + why);
            lastReport += " / dropped: " + why;
            if (Boolean.getBoolean("combo.trace")) {
                System.out.println("[combo] end: " + why + " | " + System.currentTimeMillis() % 1000000);
            }
        }
        line = null;
        roundStart = null;
        focus(ai, null);
        SacMarks.restore(ai);
    }

    /**
     * The next step of a combo, or null when there is none to play.
     *
     * @param approve    the AI's own last check of a play (it can be played and paid for)
     * @param millis     the time a search may take
     */
    public SpellAbility next(final Player ai, final Predicate<SpellAbility> approve, final long millis) {
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        if (game.isSimulationCopy() || !ph.isPlayerTurn(ai) || !game.getStack().isEmpty()
                || !(ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2)) || !anybodyLeft(ai)) {
            if (line != null && !ph.isPlayerTurn(ai)) {
                drop(ai, "the turn is over");
            }
            return null;
        }
        try {
            if (turn != ph.getTurn()) {
                drop(ai, "a new turn");
                turn = ph.getTurn();
                barren = null;
                searchesThisTurn = 0;
            }
            if (line == null && !seek(ai, millis)) {
                return null;
            }
            final SpellAbility step = advance(ai, approve);
            if (step == null) {
                focus(ai, null);
            }
            return step;
        } catch (final AITimeoutTracker.Expired e) {
            drop(ai, "time");
            throw e;
        } catch (final RuntimeException e) {
            if (Boolean.getBoolean("combo.trace")) {
                e.printStackTrace();
            }
            drop(ai, "error " + e);
            return null;
        }
    }

    private SpellAbility advance(final Player ai, final Predicate<SpellAbility> approve) {
        for (int guard = 0; guard < 12 && line != null; guard++) {
            final List<Step> steps = part == 0 ? line.setup : part == 1 ? line.cycle : line.finish;
            if (at >= steps.size()) {
                at = 0;
                if (part == 0) {
                    part = line.cycle.isEmpty() ? 2 : 1;
                    rounds = 0;
                    roundStart = null;
                    continue;
                }
                if (part == 1) {
                    rounds++;
                    final Position now = new Position(ai);
                    if (roundStart != null && !now.coversInAnyColour(roundStart)) {
                        if (Boolean.getBoolean("combo.trace")) {
                            System.out.println("[combo] before " + roundStart.key() + "\n[combo] after  " + now.key());
                        }
                        drop(ai, "the loop was broken"); // somebody did something about it
                        return null;
                    }
                    if (roundStart != null && line.payoff == Payoff.MANA && now.total() <= roundStart.total()) {
                        drop(ai, "the loop makes nothing");
                        return null;
                    }
                    if (roundStart != null && line.payoff == Payoff.MANA && rounds >= ROUNDS_SHOWN) {
                        shortcut(ai, roundStart, now);
                    }
                    if (enough(ai)) {
                        if (line.finish.isEmpty()) {
                            drop(ai, "done after " + rounds + " rounds");
                            searchesThisTurn = 99; // what the loop has made is there now: on to the attack
                            return null;
                        }
                        part = 2;
                    }
                    roundStart = now;
                    continue;
                }
                if (line.payoff == Payoff.COMBATS) {
                    searchesThisTurn = 99; // it is up to the attack now
                }
                drop(ai, "played to the end");
                return null;
            }
            if (part == 1 && at == 0 && roundStart == null) {
                roundStart = new Position(ai);
            }
            final Step step = steps.get(at);
            focus(ai, line.pieces);
            if (step.kind == Kind.FLOAT) {
                final SpellAbility tap = nextFloat(ai, step.host);
                if (tap != null) {
                    return tap;
                }
                at++;
                continue;
            }
            final SpellAbility sa = find(ai, step);
            if (sa == null || !approve.test(sa)) {
                if (part == 2 && at > 0 || part == 1 && enough(ai)) {
                    at++;
                    continue;
                }
                drop(ai, "cannot play " + step);
                return null;
            }
            // the finisher that is an ability (a Walking Ballista) goes on until it is used up or nobody is left
            if (!(part == 2 && at == line.finish.size() - 1 && step.zone == ZoneType.Battlefield)) {
                at++;
            }
            return sa;
        }
        return null;
    }

    private boolean enough(final Player ai) {
        if (rounds >= ROUNDS_MAX) {
            return true;
        }
        switch (line.payoff) {
            case MANA:
                return ai.getManaPool().totalMana() >= line.manaGoal;
            case LIFE:
                return ai.getLife() >= line.manaGoal || rounds >= 80;
            case ARMY:
                return attackers(ai) >= armyGoal(ai) || ai.getCreaturesInPlay().size() >= ARMY_MAX;
            case ARMY_LATER:
                return rounds >= ARMY_LATER;
            default:
                return !anybodyLeft(ai);
        }
    }

    /** The rounds of a mana loop that nobody answers are taken together: the pool gets what they would have given. */
    private void shortcut(final Player ai, final Position before, final Position after) {
        final int missing = line.manaGoal - ai.getManaPool().totalMana();
        int gain = 0;
        for (int i = 0; i < after.mana.length; i++) {
            gain += after.mana[i] - before.mana[i];
        }
        if (missing <= 0 || gain <= 0) {
            return;
        }
        final int times = (missing + gain - 1) / gain;
        final List<Mana> have = new ArrayList<>();
        ai.getManaPool().iterator().forEachRemaining(have::add);
        final List<Mana> more = new ArrayList<>();
        final StringBuilder what = new StringBuilder();
        for (int i = 0; i < after.mana.length; i++) {
            final int n = (after.mana[i] - before.mana[i]) * times;
            Mana sample = null;
            for (final Mana m : have) {
                if (m.color() == Position.COLORS[i]) {
                    sample = m;
                    break;
                }
            }
            if (n < 0 && -n > after.mana[i] || n > 0 && sample == null) {
                return; // the loop turns one colour into another: play it out
            }
            if (n > 0) {
                for (int k = 0; k < n; k++) {
                    more.add(sample.convertColor(sample.color()));
                }
                what.append(what.length() == 0 ? "" : ", ").append(n).append(" {").append(Position.LETTERS.charAt(i)).append('}');
            }
        }
        ai.getManaPool().addMana(more);
        rounds += times;
        ai.getGame().fireEvent(new GameEventAddLog(GameLogEntryType.MANA, ai + " repeats the loop " + times + " more times: " + what));
    }

    private static boolean anybodyLeft(final Player ai) {
        for (final Player opp : ai.getOpponents()) {
            if (opp.isInGame() && !opp.hasLost()) {
                return true;
            }
        }
        return false;
    }

    /** Creatures that can attack this turn. */
    private static int attackers(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCreaturesInPlay()) {
            if (!c.isTapped() && !c.isSick() && c.getNetCombatDamage() > 0) {
                n++;
            }
        }
        return n;
    }

    /** How many attackers of the size of the ones there now everybody together cannot survive, with some to spare. */
    private static int armyGoal(final Player ai) {
        int power = 0;
        int n = 0;
        for (final Card c : ai.getCreaturesInPlay()) {
            if (c.isToken() && !c.isTapped() && !c.isSick()) {
                power += Math.max(0, c.getNetCombatDamage());
                n++;
            }
        }
        final int each = Math.max(1, n == 0 ? 1 : power / n);
        int goal = 2;
        for (final Player opp : ai.getOpponents()) {
            if (opp.isInGame() && !opp.hasLost()) {
                goal += (opp.getLife() + each - 1) / each + opp.getCreaturesInPlay().size() + 1;
            }
        }
        return goal;
    }

    // ------------------------------------------------------------------------------------------ finding a step again

    private static List<SpellAbility> abilities(final Player ai, final Card c) {
        final List<SpellAbility> out = new ArrayList<>();
        for (final SpellAbility sa : c.getAllPossibleAbilities(ai, true)) {
            if (sa != null && !sa.isLandAbility()) {
                sa.setActivatingPlayer(ai);
                out.add(sa);
            }
        }
        return out;
    }

    private static String text(final SpellAbility sa) {
        final String s = sa.getDescription();
        return s == null ? "" : s.replaceAll("\\s*\\(\\d+\\)", "");
    }

    /** The ability the step is about, aimed and with its price settled, or null when it is not there any more. */
    private static SpellAbility find(final Player ai, final Step step) {
        final List<Card> hosts = new ArrayList<>();
        for (final Card c : ai.getCardsIn(step.zone)) {
            if (c.getName().equals(step.host)) {
                hosts.add(c);
            }
        }
        hosts.sort(Comparator.comparing((Card c) -> !ready(c)).thenComparing(c -> -c.getCounters(CounterEnumType.P1P1)));
        for (final Card c : hosts) {
            for (final SpellAbility sa : abilities(ai, c)) {
                if (text(sa).equals(step.text) && prepare(ai, sa, step)) {
                    return sa;
                }
            }
        }
        return null;
    }

    private static boolean prepare(final Player ai, final SpellAbility sa, final Step step) {
        int i = 0;
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            if (!a.usesTargeting()) {
                continue;
            }
            a.resetTargets();
            final int wanted = Math.max(1, a.getMinTargets());
            for (int k = 0; k < wanted && i < step.aims.size(); k++) {
                final GameEntity target = resolve(ai, a, step.aims.get(i++));
                if (target == null) {
                    return false;
                }
                a.getTargets().add(target);
            }
            if (!a.isTargetNumberValid()) {
                return false;
            }
        }
        if (step.fodder != null) {
            SacMarks.restore(ai);
            Card mark = null;
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                if (c.getName().equals(step.fodder) && c != sa.getHostCard() && (mark == null || c.isTapped() && !mark.isTapped())) {
                    mark = c;
                }
            }
            if (mark == null) {
                return false;
            }
            SacMarks.mark(mark);
        }
        if (step.x == MOST) {
            return ComputerUtilCost.setMaxXValue(sa, ai, false) >= 1;
        }
        if (step.x > 0) {
            sa.setXManaCostPaid(step.x);
        }
        return true;
    }

    private static GameEntity resolve(final Player ai, final SpellAbility a, final Aim aim) {
        if (aim.opponent) {
            return victim(ai, a);
        }
        if (aim.self) {
            return a.canTarget(ai) ? ai : null;
        }
        Card best = null;
        for (final Card c : ai.getGame().getCardsIn(a.getTargetRestrictions().getZone())) {
            if (!c.getName().equals(aim.card) || aim.mine != ai.equals(c.getController()) || !a.canTarget(c)
                    || a.getTargets().contains(c)) {
                continue;
            }
            // "untap target": a tapped one; anything else: one that is ready to be used
            final boolean wantTapped = a.getApi() == ApiType.Untap || a.getApi() == ApiType.ChangeZone;
            if (best == null || wantTapped == c.isTapped() && wantTapped != best.isTapped()) {
                best = c;
            }
        }
        return best;
    }

    private static boolean ready(final Card c) {
        return !c.isTapped() && !(c.isCreature() && c.isSick());
    }

    /** The next permanent to tap when everything is tapped for mana; none that costs anything but the tap. */
    private static SpellAbility nextFloat(final Player ai, final String what) {
        final boolean treasure = what.equals("treasure");
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (!ready(c) || c.isLand() && !what.equals("all") || treasure && !(c.isToken() && c.getType().hasSubtype("Treasure"))) {
                continue;
            }
            SpellAbility best = null;
            int most = 0;
            for (final SpellAbility ma : c.getManaAbilities()) {
                ma.setActivatingPlayer(ai);
                if (!treasure && !onlyTaps(ma) || !ma.canPlay()) {
                    continue;
                }
                final int n = amount(ma);
                if (n > most) {
                    most = n;
                    best = ma;
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    private static boolean onlyTaps(final SpellAbility ma) {
        if (ma.getPayCosts() == null || !ma.getPayCosts().hasTapCost()) {
            return false;
        }
        return ma.getPayCosts().getCostParts().size() == 1;
    }

    private static int amount(final SpellAbility ma) {
        try {
            return Math.max(0, ma.amountOfManaGenerated(true));
        } catch (final RuntimeException e) {
            return 1;
        }
    }

    // --------------------------------------------------------------------------------------- comparing positions

    /** What a loop is measured by: everything of the AI's that can be used again, and what the others have left. */
    static final class Position {
        static final byte[] COLORS = { ManaAtom.WHITE, ManaAtom.BLUE, ManaAtom.BLACK, ManaAtom.RED, ManaAtom.GREEN, (byte) ManaAtom.COLORLESS };
        static final String LETTERS = "WUBRGC";

        static String letter(final byte color) {
            for (int i = 0; i < COLORS.length; i++) {
                if (COLORS[i] == color) {
                    return LETTERS.substring(i, i + 1);
                }
            }
            return "C";
        }

        final int[] mana = new int[6];
        final int life;
        final int library;
        final int hand;
        /** Name (with what it is attached to) -> how many, and how many of them ready to be used. */
        final Map<String, int[]> permanents = new TreeMap<>();
        final Map<String, Integer> counters = new TreeMap<>();
        /** Damage on the creatures: a Triskelion that has to die next round has to have as much of it as in this one. */
        final Map<String, Integer> damage = new TreeMap<>();
        final Map<String, Integer> handCards = new TreeMap<>();
        final Map<String, Integer> yard = new TreeMap<>();
        final Map<String, Integer> exile = new TreeMap<>();
        final Map<String, Integer> command = new TreeMap<>();
        final int othersLife;
        final int othersLibrary;
        final int othersIn;
        /** Opponents without a library: they are out at their next draw. */
        final int othersDry;
        final boolean lost;
        int creatures;

        Position(final Player ai) {
            for (final Mana m : ai.getManaPool()) {
                for (int i = 0; i < 6; i++) {
                    if (m.color() == COLORS[i]) {
                        mana[i]++;
                    }
                }
            }
            life = ai.getLife();
            lost = ai.hasLost();
            library = ai.getCardsIn(ZoneType.Library).size();
            hand = ai.getCardsIn(ZoneType.Hand).size();
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                final String name = c.getName() + (c.getEntityAttachedTo() == null ? "" : ">" + c.getEntityAttachedTo().getName());
                final int[] n = permanents.computeIfAbsent(name, k -> new int[2]);
                n[0]++;
                if (ready(c)) {
                    n[1]++;
                }
                if (c.isCreature()) {
                    creatures++;
                    if (c.getDamage() > 0) {
                        damage.merge(c.getName(), c.getDamage(), Integer::sum);
                    }
                }
                c.getCounters().entrySet().forEach(e -> counters.merge(c.getName() + "/" + e.getElement().getName(), e.getCount(), Integer::sum));
            }
            names(ai, ZoneType.Hand, handCards);
            names(ai, ZoneType.Graveyard, yard);
            names(ai, ZoneType.Exile, exile);
            names(ai, ZoneType.Command, command);
            int l = 0;
            int lib = 0;
            int in = 0;
            int dry = 0;
            for (final Player opp : ai.getOpponents()) {
                if (opp.isInGame() && !opp.hasLost()) {
                    in++;
                    l += Math.max(0, opp.getLife());
                    lib += opp.getCardsIn(ZoneType.Library).size();
                    dry += opp.getCardsIn(ZoneType.Library).isEmpty() ? 1 : 0;
                }
            }
            othersDry = dry;
            othersLife = l;
            othersLibrary = lib;
            othersIn = in;
        }

        private static void names(final Player ai, final ZoneType zone, final Map<String, Integer> into) {
            for (final Card c : ai.getCardsIn(zone)) {
                into.merge(c.getName(), 1, Integer::sum);
            }
        }

        private static boolean has(final Map<String, Integer> now, final Map<String, Integer> then) {
            for (final Map.Entry<String, Integer> e : then.entrySet()) {
                if (now.getOrDefault(e.getKey(), 0) < e.getValue()) {
                    return false;
                }
            }
            return true;
        }

        /** Whether everything that could be done from the earlier position can be done from this one (life and library aside). */
        boolean covers(final Position then) {
            for (int i = 0; i < 5; i++) {
                if (mana[i] < then.mana[i]) {
                    return false;
                }
            }
            return coversInAnyColour(then);
        }

        /** The same when it does not matter which colours the mana has: a round of the real loop may bring it back in others. */
        boolean coversInAnyColour(final Position then) {
            if (total() < then.total() || lost || !damage.equals(then.damage)) {
                return false;
            }
            for (final Map.Entry<String, int[]> e : then.permanents.entrySet()) {
                final int[] n = permanents.get(e.getKey());
                if (n == null || n[0] < e.getValue()[0] || n[1] < e.getValue()[1]) {
                    return false;
                }
            }
            for (final Map.Entry<String, Integer> e : then.counters.entrySet()) {
                final boolean bad = e.getKey().endsWith("/" + CounterEnumType.M1M1.getName());
                if (!bad && counters.getOrDefault(e.getKey(), 0) < e.getValue()) {
                    return false;
                }
            }
            for (final Map.Entry<String, Integer> e : counters.entrySet()) {
                if (e.getKey().endsWith("/" + CounterEnumType.M1M1.getName()) && e.getValue() > then.counters.getOrDefault(e.getKey(), 0)) {
                    return false;
                }
            }
            return has(handCards, then.handCards) && has(yard, then.yard) && has(exile, then.exile) && has(command, then.command);
        }

        int total() {
            int n = 0;
            for (final int m : mana) {
                n += m;
            }
            return n;
        }

        int size() {
            int n = 0;
            for (final int[] p : permanents.values()) {
                n += p[0];
            }
            return n;
        }

        String key() {
            final StringBuilder b = new StringBuilder();
            for (final int m : mana) {
                b.append(m).append(',');
            }
            b.append(life).append('/').append(library).append('/').append(othersLife).append('/').append(othersLibrary).append('/').append(othersIn);
            for (final Map.Entry<String, int[]> e : permanents.entrySet()) {
                b.append(';').append(e.getKey()).append(e.getValue()[0]).append('.').append(e.getValue()[1]);
            }
            return b.append(counters).append(damage).append(handCards).append(yard).append(exile).append(command).toString();
        }
    }

    // --------------------------------------------------------------------------------------------- what to try

    /** What a card could be in a machine; 0 for nothing. */
    private static int machinePart(final Card c) {
        if (c.isLand() && !c.isCreature()) {
            return 0;
        }
        int score = 0;
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (!sa.isActivatedAbility()) {
                continue;
            }
            for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
                if (a.getApi() == ApiType.Untap || a.getApi() == ApiType.UntapAll || a.getApi() == ApiType.CopyPermanent
                        || a.getApi() == ApiType.CopySpellAbility || a.getApi() == ApiType.TapOrUntap) {
                    score = Math.max(score, 3);
                }
                if (a.getApi() == ApiType.ChangeZone && !"Library".equals(a.getParam("Origin"))) {
                    score = Math.max(score, 2);
                }
            }
            if (sa.getPayCosts() != null && !c.isAura()) {
                final CostSacrifice sac = sa.getPayCosts().getCostPartByType(CostSacrifice.class);
                if (sac != null && !sac.payCostFromSource() && !sa.getPayCosts().hasTapCost()) {
                    score = Math.max(score, 3); // an outlet that can be used again and again
                }
            }
            if (sa.isManaAbility() && !c.isLand() && amount(sa) >= 2) {
                score = Math.max(score, 2);
            }
        }
        if (c.hasKeyword(Keyword.PERSIST) || c.hasKeyword(Keyword.UNDYING)) {
            score = Math.max(score, 3);
        }
        final String all = c.getRules() == null ? "" : String.valueOf(c.getRules().getOracleText()).toLowerCase();
        if (all.contains("untap target") || all.contains("untap all") || all.contains("untap up to")) {
            score = Math.max(score, 2);
        }
        if (all.contains("whenever") && (all.contains("loses") && all.contains("life") || all.contains("damage to each opponent")
                || all.contains("damage to any target") || all.contains("gain that much life"))) {
            score = Math.max(score, 2);
        }
        if (all.contains("cost") && all.contains("less to activate") || all.contains("creatures you control") && all.contains("haste")) {
            score = Math.max(score, 1);
        }
        return score;
    }

    private static boolean sparks(final Card c) {
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (sa.isManaAbility() || sa.isSpell() && c.isPermanent()) {
                continue;
            }
            for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
                final ApiType api = a.getApi();
                if (api == ApiType.DealDamage || api == ApiType.LoseLife || api == ApiType.GainLife || api == ApiType.Draw || api == ApiType.DamageAll) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The names worth trying, and whether there is a machine to be had from them. */
    private Set<String> parts(final Player ai, final Set<String> known) {
        final Set<String> have = new HashSet<>();
        final List<Card> own = new ArrayList<>();
        for (final Card c : ai.getCardsIn(List.of(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Command, ZoneType.Graveyard))) {
            if (c.isImmutable()) {
                continue;
            }
            own.add(c);
            have.add(AiCardLists.normalize(c.getName()));
        }
        // a piece that puts the other one onto the battlefield from the library (Godo and his Equipment)
        final Set<String> fetchers = new HashSet<>();
        final Set<String> fetchable = new HashSet<>();
        for (final Card c : own) {
            final String all = c.getRules() == null ? "" : String.valueOf(c.getRules().getOracleText()).toLowerCase();
            if (!c.isLand() && all.contains("search your library") && all.contains("onto the battlefield")) {
                fetchers.add(AiCardLists.normalize(c.getName()));
            }
        }
        if (!fetchers.isEmpty()) {
            ai.getCardsIn(ZoneType.Library).forEach(c -> fetchable.add(AiCardLists.normalize(c.getName())));
        }
        final Set<String> listed = new HashSet<>();
        for (final ComboCatalog.Entry e : ComboCatalog.assemblyEntries()) {
            boolean whole = true;
            boolean fetched = false;
            for (final Set<String> slot : e.slots) {
                final boolean here = !Collections.disjoint(slot, have);
                fetched |= !here && !Collections.disjoint(slot, fetchable);
                whole &= here || !Collections.disjoint(slot, fetchable);
            }
            whole &= !fetched || !Collections.disjoint(fetchers, e.slots.stream().flatMap(Set::stream).collect(Collectors.toList()));
            if (whole) {
                e.slots.forEach(listed::addAll);
            }
        }
        final Set<String> names = new LinkedHashSet<>();
        int machine = 0;
        final Set<String> counted = new HashSet<>();
        if (!fetchers.isEmpty()) {
            for (final Card c : ai.getCardsIn(ZoneType.Library)) {
                if (listed.contains(AiCardLists.normalize(c.getName()))) {
                    names.add(c.getName());
                    known.add(c.getName());
                }
            }
        }
        for (final Card c : own) {
            if (listed.contains(AiCardLists.normalize(c.getName()))) {
                names.add(c.getName());
                known.add(c.getName());
                continue;
            }
            if (c.isInZone(ZoneType.Graveyard) && c.getAllPossibleAbilities(ai, true).isEmpty()) {
                continue;
            }
            final int score = machinePart(c);
            if (score > 0) {
                names.add(c.getName());
                if (counted.add(c.getName())) {
                    machine += score;
                }
            }
        }
        if (known.isEmpty()) {
            return machine < 5 ? Collections.emptySet() : names;
        }
        // what may start a known combo: anything cheap that drains, burns, heals or draws
        sparkNames.clear();
        for (final Card c : ai.getCardsIn(List.of(ZoneType.Battlefield, ZoneType.Hand))) {
            if (sparkNames.size() < 3 && !names.contains(c.getName()) && !c.isLand() && c.getCMC() <= 3 && sparks(c)) {
                names.add(c.getName());
                sparkNames.add(c.getName());
            }
        }
        return names;
    }

    // ---------------------------------------------------------------------------------------------- the search

    private static final class Node {
        /** The copy of the game and the player in it; none while the node only waits, see {@link #rest}. */
        GameSimulator sim;
        Player me;
        final List<Step> steps;
        final List<Position> path;
        final int casts;
        double order;

        Node(final GameSimulator sim, final Player me, final List<Step> steps, final List<Position> path, final int casts) {
            this.sim = sim;
            this.me = me;
            this.steps = steps;
            this.path = path;
            this.casts = casts;
        }

        Game game() {
            return me.getGame();
        }

        Position now() {
            return path.get(path.size() - 1);
        }

        /** Lets go of the copy: a game is several MB, and dozens of lines can be waiting. */
        void rest() {
            sim = null;
            me = null;
        }
    }

    /** How many waiting lines keep their game: the most promising ones. The others are played again if their turn comes. */
    private static int copiesKept() {
        return FlatMonteCarloPicker.constrainedHeap() ? 4 : 12;
    }

    /** Takes the game from the least promising of the lines that have one until there are few enough. */
    private static void keepBest(final List<Node> live) {
        while (live.size() > copiesKept()) {
            Node worst = live.get(0);
            for (final Node n : live) {
                if (n.order >= worst.order) {
                    worst = n;
                }
            }
            live.remove(worst);
            worst.rest();
        }
    }

    /** Plays the line of a node that let go of its game again, in one copy; false when it does not lead to the same position. */
    private boolean wake(final Node node, final Node first, final Set<String> names) {
        copies++;
        final GameSimulator sim = GameSimulator.forRollout(first.game(), first.me, false);
        final Player me = sim.getSimulatedAiPlayer();
        focus(me, names);
        for (final Step step : node.steps) {
            AITimeoutTracker.check();
            if (!timeLeft() || !perform(me, step)) {
                return false;
            }
        }
        if (!new Position(me).key().equals(node.now().key())) {
            return false;
        }
        sim.releaseCopier();
        node.sim = sim;
        node.me = me;
        return true;
    }

    private final Set<String> sparkNames = new HashSet<>();
    private long deadline;
    private int copies;

    private boolean timeLeft() {
        return System.currentTimeMillis() < deadline;
    }

    private boolean seek(final Player ai, final long millis) {
        final Set<String> known = new HashSet<>();
        final Set<String> names = parts(ai, known);
        if (names.isEmpty()) {
            return false;
        }
        // mana only gets less in a turn: what was not there with these cards a moment ago is not there now either
        final StringBuilder where = new StringBuilder();
        for (final Card c : ai.getCardsIn(List.of(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Command, ZoneType.Graveyard, ZoneType.Exile))) {
            if (names.contains(c.getName()) && !c.isToken()) {
                where.append(c.getName()).append(c.isInZone(ZoneType.Battlefield) ? "+" : c.isInZone(ZoneType.Hand) || c.isInZone(ZoneType.Command) ? "-" : "x");
            }
        }
        final String key = where.toString();
        if (key.equals(barren) || searchesThisTurn >= 8) {
            return false;
        }
        // without a combo of the lists a machine is a long shot: a quick look, not a long one
        final long time = System.currentTimeMillis();
        // not longer than the whole decision may take: what is not found by then is left to the rest of the AI
        final long rest = (AITimeoutTracker.deadlineNanos(AITimeoutTracker.key(ai.getGame().getId(), ai.getId()), 60_000_000_000L)
                - System.nanoTime()) / 1_000_000L * 3 / 4;
        deadline = time + Math.min(rest, Integer.getInteger("combo.patience", 1) * (known.isEmpty() ? millis * 2 / 3 : millis) / (searchesThisTurn > 3 ? 2 : 1));
        searchesThisTurn++;
        copies = 0;
        Line found = null;
        try {
            found = search(ai, names, known);
        } finally {
            lastReport = (found == null ? "nothing" : found.toString()) + " | " + copies + " tries in " + (System.currentTimeMillis() - time) + " ms, cards "
                    + names;
        }
        if (Boolean.getBoolean("combo.trace")) {
            System.out.println("[combo] " + lastReport + " | " + System.currentTimeMillis() % 1000000);
        }
        if (found == null) {
            barren = key;
            return false;
        }
        VetoLog.note(ai, "combo-line | " + lastReport);
        found.pieces.addAll(names);
        line = found;
        part = 0;
        at = 0;
        rounds = 0;
        roundStart = null;
        return true;
    }

    private Line search(final Player ai, final Set<String> names, final Set<String> known) {
        final GameSimulator root = GameSimulator.forRollout(ai.getGame(), ai, false);
        HiddenInfoShuffler.shuffle(root.getSimulatedGameState(), root.getGameCopier(), ai, new java.util.Random(ai.getGame().getPhaseHandler().getTurn()));
        final Player me = root.getSimulatedAiPlayer();
        trim(me, names);
        root.releaseCopier();
        final PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.order));
        final Set<String> seen = new HashSet<>();
        final Node first = new Node(root, me, Collections.emptyList(), List.of(new Position(me)), 0);
        open.add(first);
        seen.add(first.now().key());
        final List<Node> live = new ArrayList<>(); // the waiting nodes that hold a game
        Line fallback = null;
        while (!open.isEmpty() && timeLeft()) {
            final Node node = open.poll();
            live.remove(node);
            if (node.sim == null && !wake(node, first, names)) {
                continue;
            }
            for (final Step step : steps(node.me, names, known, sparkNames)) {
                if (!timeLeft()) {
                    break;
                }
                final Node child = after(node, step, names);
                if (TRACE_TRIES) {
                    System.out.println("[try] " + node.steps + " + " + step + (child == null ? " : no" : child.now().covers(node.now())
                            ? " : covers" : "") + (child == null ? "" : " mana=" + child.now().total() + " others=" + child.now().othersLife));
                }
                if (child == null) {
                    continue;
                }
                final Position now = child.now();
                if (now.othersIn == 0) {
                    return new Line(child.steps, Collections.emptyList(), Collections.emptyList(), Payoff.WIN, 0);
                }
                if (combatEngine(child.me)) {
                    return new Line(child.steps, Collections.emptyList(), Collections.emptyList(), Payoff.COMBATS, 0);
                }
                if (now.lost || child.game().isGameOver() || !seen.add(now.key())) {
                    continue;
                }
                if ((now.othersIn < first.now().othersIn || now.othersDry > first.now().othersDry) && now.life > 5 && now.library > 1 && (fallback == null || fallback.payoff == Payoff.ARMY_LATER)) {
                    fallback = new Line(child.steps, Collections.emptyList(), Collections.emptyList(), Payoff.KILL, 0);
                }
                final Line loop = loopIn(child, names);
                if (loop != null) {
                    if (loop.payoff != Payoff.ARMY_LATER) {
                        return loop;
                    }
                    if (fallback == null) {
                        fallback = loop;
                    }
                    continue;
                }
                if (child.steps.size() < DEPTH_MAX) {
                    child.order = order(child, known, sparkNames);
                    open.add(child);
                    live.add(child);
                    keepBest(live);
                }
            }
            if (node != first) {
                node.rest(); // done with; the first one is where waiting lines are played from again
            }
        }
        return fallback;
    }

    /**
     * The libraries are most of what is copied, for nothing, unless one of the cards has to do with them: a dozen cards stand
     * for each of them then.
     */
    private static void trim(final Player me, final Set<String> names) {
        boolean theirs = true;
        boolean mine = true;
        for (final Card c : me.getCardsIn(List.of(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Command, ZoneType.Graveyard, ZoneType.Exile))) {
            final String all = c.getRules() == null ? "" : String.valueOf(c.getRules().getOracleText()).toLowerCase();
            if (names.contains(c.getName())) {
                theirs &= !all.contains("library") && !all.contains("libraries") && !all.contains("mill") && !all.contains("draws");
                mine &= !all.contains("library") && !all.contains("libraries") && !all.contains("mill") && !all.contains("draw");
            }
        }
        for (final Player p : me.getGame().getPlayers()) {
            if (p.equals(me) ? !mine : !theirs) {
                continue;
            }
            final List<Card> library = new ArrayList<>();
            p.getCardsIn(ZoneType.Library).forEach(library::add);
            for (int i = 12; i < library.size(); i++) {
                p.getZone(ZoneType.Library).remove(library.get(i));
            }
        }
    }

    /**
     * A creature that adds a combat phase when it attacks, with a Helm of the Host on it, before combat: every combat makes one
     * more of it with haste, which adds the next combat. The attacks themselves are {@link ExtraCombatPlan}'s.
     */
    private static boolean combatEngine(final Player me) {
        if (!me.getGame().getPhaseHandler().is(PhaseType.MAIN1)) {
            return false;
        }
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            final Card worn = c.getName().equals("Helm of the Host") ? c.getEquipping() : null;
            if (worn == null || !me.equals(worn.getController())) {
                continue;
            }
            for (final forge.game.trigger.Trigger t : worn.getTriggers()) {
                final SpellAbility sa = t.getMode() == forge.game.trigger.TriggerType.Attacks ? t.ensureAbility() : null;
                if (sa != null && hasApi(sa, ApiType.AddPhase)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Short lines first; pieces of a known combo on the way to the battlefield, more mana and more creatures are a good sign. */
    private static double order(final Node n, final Set<String> known, final Set<String> sparks) {
        double o = n.steps.size() * 10;
        final Set<String> played = new HashSet<>();
        for (final Step s : n.steps) {
            if (known.contains(s.host) && played.add(s.host)) {
                o -= 9;
            }
        }
        final Position a = n.path.get(0);
        final Position b = n.now();
        o -= Math.min(6, Math.max(0, b.total() - a.total()));
        o -= Math.min(6, 3 * Math.max(0, b.size() - a.size()));
        for (int i = 0; i < n.steps.size(); i++) {
            final Step s = n.steps.get(i);
            o += s.kind == Kind.FLOAT && i == 0 ? 6 : 0;
            o += sparks.contains(s.host) ? 12 : 0; // what starts a machine or spends what it makes comes after the machine
            for (int k = 0; k < i; k++) {
                if (n.steps.get(k).key().equals(s.key())) {
                    // the same thing twice running is a waste, or it would have been noticed as a loop; the same thing again after
                    // something else is what the second round of a machine looks like
                    o += k == i - 1 ? 5 : -6;
                    break;
                }
            }
        }
        return o;
    }

    /** Plays the step in a copy of the node's game, or null when it cannot be played or changes nothing. */
    private Node after(final Node node, final Step step, final Set<String> names) {
        AITimeoutTracker.check();
        if (step.kind == Kind.PLAY) {
            // a copy is what costs time: none for something that cannot be played anyway
            final SpellAbility there = find(node.me, step);
            if (there == null || !there.canPlay() || !ComputerUtilCost.canPayCost(there, node.me, false)) {
                return null;
            }
        }
        copies++;
        final GameSimulator sim = GameSimulator.forRollout(node.game(), node.me, false);
        final Player me = sim.getSimulatedAiPlayer();
        focus(me, names);
        if (!perform(me, step)) {
            return null;
        }
        sim.releaseCopier(); // or it would hold on to the game it was copied from
        final Position now = new Position(me);
        final List<Step> steps = new ArrayList<>(node.steps);
        steps.add(step);
        final List<Position> path = new ArrayList<>(node.path);
        path.add(now);
        return new Node(sim, me, steps, path, node.casts + (step.zone == ZoneType.Battlefield ? 0 : 1));
    }

    private boolean perform(final Player me, final Step step) {
        if (step.kind == Kind.FLOAT) {
            boolean any = false;
            for (int i = 0; i < 80; i++) {
                final SpellAbility tap = nextFloat(me, step.host);
                if (tap == null || !ComputerUtil.handlePlayingSpellAbility(me, tap, null)) {
                    break;
                }
                any = true;
            }
            return any && settle(me);
        }
        final SpellAbility sa = find(me, step);
        if (sa == null || !sa.canPlay() || !ComputerUtilCost.canPayCost(sa, me, false)) {
            return false;
        }
        me.getGame().copyLastState();
        final boolean played = ComputerUtil.handlePlayingSpellAbility(me, sa, null);
        final boolean settled = played && settle(me);
        if (TRACE_TRIES && !settled) {
            System.out.println("[no] " + step + " played=" + played + " stack=" + me.getGame().getStack().size() + " others=" + new Position(me).othersLife);
        }
        return settled;
    }

    /** Resolves everything on the stack; false when it does not come to an end while others are still in the game. */
    private boolean settle(final Player me) {
        final Game game = me.getGame();
        final Set<Card> affected = new HashSet<>();
        game.getAction().checkStateEffects(false, affected);
        game.getStack().addAllTriggeredAbilitiesToStack();
        for (int i = 0; !game.getStack().isEmpty() && !game.isGameOver(); i++) {
            if (i >= RESOLVE_MAX || !timeLeft()) {
                return false;
            }
            game.getStack().resolveStack();
            game.getAction().checkStateEffects(false, affected);
            game.getStack().addAllTriggeredAbilitiesToStack();
        }
        return true;
    }

    /** What can be done in the position, each thing once. */
    private static List<Step> steps(final Player me, final Set<String> names, final Set<String> known, final Set<String> sparks) {
        // a piece that could still be cast now
        boolean waiting = false;
        for (final Card c : me.getCardsIn(List.of(ZoneType.Hand, ZoneType.Command))) {
            if (!waiting && known.contains(c.getName()) && !sparks.contains(c.getName()) && !c.isImmutable()) {
                for (final SpellAbility sa : abilities(me, c)) {
                    waiting |= ComputerUtilCost.canPayCost(sa, me, false);
                }
            }
        }
        final Map<String, Step> out = new LinkedHashMap<>();
        boolean untaps = false;
        boolean untapsLands = false;
        for (final ZoneType zone : List.of(ZoneType.Battlefield, ZoneType.Command, ZoneType.Hand, ZoneType.Graveyard, ZoneType.Exile)) {
            final Set<String> done = new HashSet<>();
            for (final Card c : me.getCardsIn(zone)) {
                if (sparks.contains(c.getName()) && waiting && !c.isInZone(ZoneType.Battlefield)) {
                    continue; // first the pieces, then what sets them off
                }
                if (!names.contains(c.getName()) || c.isImmutable() || !done.add(c.getName() + c.isTapped() + c.getCounters() + c.isSick())) {
                    continue;
                }
                final String all = c.getRules() == null ? "" : String.valueOf(c.getRules().getOracleText()).toLowerCase();
                if (all.contains("untap")) {
                    untaps = true;
                    untapsLands |= all.contains("lands") || all.contains("untap target permanent") || all.contains("untap all permanents");
                }
                for (final SpellAbility sa : abilities(me, c)) {
                    if (sa.isEquip() && c.getEntityAttachedTo() != null && !known.contains(c.getName())
                            || sa.isPwAbility() && !known.contains(c.getName())) {
                        continue;
                    }
                    if (sa.isManaAbility() && zone == ZoneType.Battlefield && onlyTaps(sa)) {
                        continue; // left to the payments and to the floating step
                    }
                    if (deadEnd(sa)) {
                        continue;
                    }
                    for (final Step s : variants(me, sa, zone, names)) {
                        out.putIfAbsent(s.key(), s);
                    }
                }
            }
        }
        if (untaps) {
            // tapping creatures and artifacts for mana, and with something that untaps lands the lands as well
            for (final Step s : List.of(Step.floatMana("rocks"), Step.floatMana("all"))) {
                if ((untapsLands || s.host.equals("rocks")) && nextFloat(me, s.host) != null) {
                    out.putIfAbsent(s.key(), s);
                }
            }
        }
        int treasure = 0;
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            treasure += c.isToken() && c.getType().hasSubtype("Treasure") ? 1 : 0;
        }
        if (treasure > 1) {
            final Step s = Step.floatMana("treasure");
            out.putIfAbsent(s.key(), s);
        }
        return new ArrayList<>(out.values());
    }

    /** Costs that cannot be part of a loop and that the AI should not pay to try one. */
    private static boolean deadEnd(final SpellAbility sa) {
        if (sa.getPayCosts() == null) {
            return false;
        }
        for (final CostPart p : sa.getPayCosts().getCostParts()) {
            if (p instanceof CostDiscard && !p.payCostFromSource()) {
                return true;
            }
        }
        return sa.isCycling() || sa.isMorphUp();
    }

    private static List<Step> variants(final Player me, final SpellAbility sa, final ZoneType zone, final Set<String> names) {
        final String host = sa.getHostCard().getName();
        final String text = text(sa);
        final List<Integer> xs = new ArrayList<>();
        if (!sa.costHasManaX()) {
            xs.add(0);
        } else {
            // a creature that is as big as X is often better small, with the mana kept for what makes it a machine
            if (sa.isSpell() && sa.getHostCard().isCreature() && sa.getHostCard().getBaseToughness() == 0 && me.getManaPool().totalMana() < 40) {
                xs.add(2); // the finisher that takes all the mana of a loop is tried out separately
            } else {
                xs.add(MOST);
            }
        }
        List<List<Aim>> aims = new ArrayList<>();
        aims.add(Collections.emptyList());
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            if (!a.usesTargeting()) {
                continue;
            }
            final List<Aim> single = aims(me, a, names);
            final int n = Math.max(1, a.getMinTargets());
            for (int k = 0; k < n; k++) {
                final List<List<Aim>> longer = new ArrayList<>();
                for (final List<Aim> have : aims) {
                    for (final Aim one : single) {
                        if (longer.size() < 10) {
                            final List<Aim> next = new ArrayList<>(have);
                            next.add(one);
                            longer.add(next);
                        }
                    }
                }
                aims = longer;
            }
        }
        final List<String> fodder = new ArrayList<>();
        final CostSacrifice sac = sa.getPayCosts() == null ? null : sa.getPayCosts().getCostPartByType(CostSacrifice.class);
        if (sac != null && !sac.payCostFromSource()) {
            // what comes back, what there is more of and what is no part of it; a piece that is gone for good only when there is nothing else
            boolean spare = false;
            for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
                spare |= c != sa.getHostCard() && expendable(c, names) && c.isValid(sac.getType().split(";"), me, sa.getHostCard(), sa);
            }
            for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
                if (spare && !expendable(c, names)) {
                    continue;
                }
                if (c != sa.getHostCard() && !fodder.contains(c.getName()) && fodder.size() < 5
                        && c.isValid(sac.getType().split(";"), me, sa.getHostCard(), sa)) {
                    fodder.add(c.getName());
                }
            }
        } else {
            fodder.add(null);
        }
        final List<Step> out = new ArrayList<>();
        for (final List<Aim> a : aims) {
            for (final String f : fodder) {
                for (final int x : xs) {
                    out.add(new Step(Kind.PLAY, host, zone, text, a, f, x));
                }
            }
        }
        return out;
    }

    private static boolean expendable(final Card c, final Set<String> names) {
        return c.isToken() || !names.contains(c.getName()) || c.hasKeyword(Keyword.UNDYING) || c.hasKeyword(Keyword.PERSIST)
                || c.getRules() != null && String.valueOf(c.getRules().getOracleText()).toLowerCase().contains("graveyard");
    }

    private static List<Aim> aims(final Player me, final SpellAbility a, final Set<String> names) {
        final List<Aim> out = new ArrayList<>();
        for (final Player opp : me.getOpponents()) {
            if (opp.isInGame() && a.canTarget(opp)) {
                out.add(new Aim(true, false, null, false));
                break;
            }
        }
        if (a.canTarget(me) && a.getApi() != ApiType.DealDamage && a.getApi() != ApiType.LoseLife) {
            out.add(new Aim(false, true, null, true));
        }
        if (a.getApi() == ApiType.DealDamage && out.size() > 0) {
            // at the others, or at the card itself (a Triskelion that comes back when it dies); not at the rest of the team
            final Card host = a.getHostCard();
            if (host != null && host.isCreature() && host.isInZone(ZoneType.Battlefield) && a.canTarget(host)
                    && (host.hasKeyword(Keyword.UNDYING) || host.hasKeyword(Keyword.PERSIST))) {
                out.add(new Aim(false, false, host.getName(), true));
            }
            return out;
        }
        if (a.getApi() == ApiType.Tap) {
            return out; // tapping things for its own sake is for the combat, not for a machine
        }
        final boolean untap = a.getApi() == ApiType.Untap;
        final Set<String> done = new HashSet<>();
        final List<Card> cards = new ArrayList<>();
        a.getTargetRestrictions().getZone().forEach(z -> me.getCardsIn(z).forEach(cards::add));
        cards.sort(Comparator.comparing((Card c) -> !names.contains(c.getName())).thenComparing(c -> -c.getCMC()));
        for (final Card c : cards) {
            if (untap && !c.isTapped()) {
                continue;
            }
            if (out.size() < 7 && a.canTarget(c) && done.add(c.getName()) && (names.contains(c.getName()) || !c.isLand() || done.size() < 3)) {
                out.add(new Aim(false, false, c.getName(), true));
            }
        }
        return out;
    }

    /** The loop that ends at this node, if there is one and it is good for something. */
    private Line loopIn(final Node n, final Set<String> names) {
        final Position now = n.now();
        for (int i = n.path.size() - 2; i >= 0; i--) {
            final Position then = n.path.get(i);
            if (!now.covers(then)) {
                continue;
            }
            final int damage = then.othersLife - now.othersLife + 1000 * (then.othersIn - now.othersIn);
            final int mill = then.othersLibrary - now.othersLibrary;
            final int mana = now.total() - then.total();
            final int creatures = now.creatures - then.creatures;
            final int life = now.life - then.life;
            if (damage <= 0 && mill <= 0 && mana <= 0 && creatures <= 0 && life <= 0) {
                continue;
            }
            final List<Step> setup = new ArrayList<>(n.steps.subList(0, i));
            final List<Step> cycle = new ArrayList<>(n.steps.subList(i, n.steps.size()));
            // once more, to be sure that it was not a one time thing ("activate only once each turn")
            Node again = n;
            for (final Step s : cycle) {
                again = again == null ? null : after(again, s, names);
            }
            if (again == null || again.now().othersIn > 0 && !again.now().covers(now)) {
                continue;
            }
            final int lifeCost = Math.max(0, now.life - again.now().life);
            final int cardCost = Math.max(0, now.library - again.now().library);
            if (damage > 0 && again.now().othersLife < now.othersLife || mill > 0 && again.now().othersLibrary < now.othersLibrary || again.now().othersIn == 0) {
                final int perRound = Math.max(1, damage > 0 ? now.othersLife - again.now().othersLife : now.othersLibrary - again.now().othersLibrary);
                final int need = (damage > 0 ? now.othersLife : now.othersLibrary) / perRound + now.othersIn;
                if (lifeCost * need < now.life && cardCost * need < now.library) {
                    return new Line(setup, cycle, Collections.emptyList(), Payoff.GRIND, 0);
                }
            }
            // the second round has to give as much: the first may have been paid by something that is only there once
            if (mana > 0 && again.now().total() - now.total() >= mana && lifeCost == 0 && cardCost == 0) {
                final Line spent = spend(n, setup, cycle, then, now, names);
                if (spent != null) {
                    return spent;
                }
            }
            if (life > 0 && again.now().life > now.life && cardCost == 0) {
                final Line spent = spendLife(n, setup, cycle, now, names);
                if (spent != null) {
                    return spent;
                }
            }
            if (creatures > 0 && again.now().creatures > now.creatures && lifeCost * ARMY_LATER < now.life && cardCost * ARMY_LATER < now.library) {
                final int fresh = attackers(again.me) - attackers(n.me);
                return new Line(setup, cycle, Collections.emptyList(),
                        fresh > 0 && n.game().getPhaseHandler().is(PhaseType.MAIN1) ? Payoff.ARMY : Payoff.ARMY_LATER, 0);
            }
        }
        return null;
    }

    /** With all the life that the loop can gain: fifty of it at a time make an end of the others (Aetherflux Reservoir)? */
    private Line spendLife(final Node n, final List<Step> setup, final List<Step> cycle, final Position now, final Set<String> names) {
        boolean paid = false;
        for (final Card c : n.me.getCardsIn(ZoneType.Battlefield)) {
            for (final SpellAbility sa : c.getSpellAbilities()) {
                paid |= sa.isActivatedAbility() && !sa.isManaAbility() && sa.getPayCosts() != null
                        && sa.getPayCosts().hasSpecificCostType(CostPayLife.class) && harmful(sa, c);
            }
        }
        if (!paid) {
            return null;
        }
        final int goal = now.life + 60 * now.othersIn + 10;
        final GameSimulator sim = GameSimulator.forRollout(n.game(), n.me, false);
        final Player me = sim.getSimulatedAiPlayer();
        me.setLife(goal, null);
        final List<Step> finish = finisher(new Node(sim, me, Collections.emptyList(), List.of(new Position(me)), 0), 1, names);
        return finish == null ? null : new Line(setup, cycle, finish, Payoff.LIFE, goal);
    }

    /** With all the mana that the loop can make: is there something that wins with it? */
    private Line spend(final Node n, final List<Step> setup, final List<Step> cycle, final Position then, final Position now,
                       final Set<String> names) {
        final int goal = Math.min(600, 2 * now.othersLife + 30);
        final GameSimulator sim = GameSimulator.forRollout(n.game(), n.me, false);
        final Player me = sim.getSimulatedAiPlayer();
        final List<Mana> pool = new ArrayList<>();
        me.getManaPool().iterator().forEachRemaining(pool::add);
        for (int i = 0; i < 6; i++) {
            if (now.mana[i] > then.mana[i]) {
                for (final Mana m : pool) {
                    if (m.color() == Position.COLORS[i]) {
                        final List<Mana> more = new ArrayList<>();
                        for (int k = me.getManaPool().totalMana(); k < goal; k++) {
                            more.add(m.convertColor(m.color()));
                        }
                        me.getManaPool().addMana(more);
                        break;
                    }
                }
            }
        }
        final Node rich = new Node(sim, me, Collections.emptyList(), List.of(new Position(me)), 0);
        final List<Step> finish = finisher(rich, 0, names);
        return finish == null ? null : new Line(setup, cycle, finish, Payoff.MANA, goal);
    }

    private List<Step> finisher(final Node n, final int depth, final Set<String> names) {
        final List<Step> tries = new ArrayList<>();
        final Set<String> done = new HashSet<>();
        for (final ZoneType zone : List.of(ZoneType.Battlefield, ZoneType.Command, ZoneType.Hand)) {
            for (final Card c : n.me.getCardsIn(zone)) {
                if (c.isLand() || !done.add(zone + c.getName())) {
                    continue;
                }
                for (final SpellAbility sa : abilities(n.me, c)) {
                    if (!sa.isManaAbility() && !deadEnd(sa) && harmful(sa, c)) {
                        tries.addAll(variants(n.me, sa, zone, Set.of(c.getName())));
                    }
                }
            }
        }
        for (final Step s : tries) {
            if (!timeLeft()) {
                return null;
            }
            Node child = after(n, s, names);
            if (TRACE_TRIES) {
                System.out.println("[spend] " + s + (child == null ? " : no" : " others=" + child.now().othersLife + " mana=" + child.now().total()));
            }
            if (child == null) {
                continue;
            }
            final List<Step> line = new ArrayList<>();
            line.add(s);
            if (child.now().othersIn > 0 && s.zone == ZoneType.Battlefield && child.now().othersLife < n.now().othersLife) {
                // an ability that hurts: a few times for real, and what it uses up says how often it can be done
                Position before = child.now();
                int counters = plusCounters(child.me, s.host);
                for (int i = 0; i < 3 && timeLeft(); i++) {
                    if (!perform(child.me, s)) {
                        break;
                    }
                    final Position p = new Position(child.me);
                    if (p.othersIn == 0) {
                        return line;
                    }
                    final int hurt = before.othersLife - p.othersLife + (before.othersIn > p.othersIn ? 1 : 0);
                    if (hurt <= 0) {
                        break;
                    }
                    final int left = plusCounters(child.me, s.host);
                    final int need = (p.othersLife + hurt - 1) / hurt + p.othersIn;
                    if (i > 0 && (before.total() - p.total()) * need <= p.total() && (counters - left) * need <= left
                            && (before.life - p.life) * need < p.life && p.permanents.keySet().containsAll(before.permanents.keySet())
                            && (before.hand - p.hand) * need <= p.hand) {
                        return line;
                    }
                    before = p;
                    counters = left;
                }
                continue;
            }
            if (child.now().othersIn == 0) {
                return line;
            }
            if (depth < 1 && !child.now().lost && s.zone != ZoneType.Battlefield) {
                final List<Step> rest = finisher(child, depth + 1, names);
                if (rest != null) {
                    line.addAll(rest);
                    return line;
                }
            }
        }
        return null;
    }

    private static int plusCounters(final Player me, final String name) {
        int n = 0;
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            n += c.getName().equals(name) ? c.getCounters(CounterEnumType.P1P1) : 0;
        }
        return n;
    }

    /** Whether the ability can hurt somebody, or brings a permanent that can. */
    private static boolean harmful(final SpellAbility sa, final Card c) {
        if (sa.isSpell() && c.isPermanent()) {
            return true;
        }
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            final ApiType api = a.getApi();
            if (api == ApiType.DealDamage || api == ApiType.LoseLife || api == ApiType.DamageAll || api == ApiType.EachDamage || api == ApiType.Mill
                    || api == ApiType.Repeat || api == ApiType.RepeatEach || api == ApiType.Draw || api == ApiType.LosesGame || api == ApiType.WinsGame) {
                return true;
            }
        }
        return false;
    }
}
