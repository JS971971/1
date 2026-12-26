package forge.ai.politics;

import com.google.common.eventbus.Subscribe;
import forge.ai.AiProfileUtil;
import forge.ai.AiProps;
import forge.ai.PlayerControllerAi;
import forge.ai.politics.Lines.When;
import forge.ai.simulation.TableView;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameEntityView;
import forge.game.GameLogEntryType;
import forge.game.GameObject;
import forge.game.GameOutcome;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.combat.Combat;
import forge.game.event.GameEventAddLog;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventGameOutcome;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventSpellResolved;
import forge.game.event.GameEventTurnBegan;
import forge.game.event.GameEventTurnPhase;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * How the players at a table of three or more get on with each other: who hurt whom, who promised what, who is running away
 * with the game. It leans on whom an AI player attacks and whose permanents it cares about; it never makes a play that the
 * game logic would call wrong. In a duel, and in the copies of the game the AI thinks with, there is none.
 * <p>
 * It hears of everything through the game's events, so nothing is known here that the players at the table could not see.
 */
public final class TablePolitics {
    /** What a player can ask an AI for. */
    public enum Request {
        MERCY("Ask for mercy"), HELP("Ask for help"), TRUCE("Offer a truce");

        private final String caption;

        Request(final String caption) {
            this.caption = caption;
        }

        @Override
        public String toString() {
            return caption;
        }
    }

    /** What a person can say about what an AI player did, or just like that. */
    public enum Reaction {
        THREATEN("Threaten", "Mess with me and I'm coming for you.", false),
        GUILT("Guilt trip", "Really? What did I ever do to you?", true),
        FORGIVE("Let it go", "No hard feelings.", true),
        CALL_OUT("Turn the table on them", "Is everybody seeing this? {them} is the problem here.", false),
        TAUNT("Taunt", "Is that all you've got?", false),
        PRAISE("Compliment", "Nice play, honestly.", false);

        private final String caption;
        private final String line;
        /** Only makes sense when they did something. */
        private final boolean needsADeed;

        Reaction(final String caption, final String line, final boolean needsADeed) {
            this.caption = caption;
            this.line = line;
            this.needsADeed = needsADeed;
        }

        public boolean needsADeed() {
            return needsADeed;
        }

        @Override
        public String toString() {
            return caption + ": \"" + line.replace("{them}", "They") + "\"";
        }
    }

    /** What an AI player did to the person, for as long as it is worth a word. */
    private static final class Deed {
        String text;
        double weight;
        int turn;
        double damage;
    }

    /** The answer to a {@link Request}. */
    public record Answer(boolean yes, String text) {
    }

    /** For an AI that wants something from a person: shows the offer and brings back the answer. */
    public interface Negotiator {
        boolean considerOffer(String from, String offer);
    }

    private enum Kind { NO_ATTACK, HELP }

    private static final class Promise {
        final Player from;
        final Player to;
        final Kind kind;
        /** Whom the help is against. */
        final Player against;
        /** Given in return for a promise of the other one. */
        final boolean mutual;
        /** Own turns the promise still holds for. */
        int turns;

        Promise(final Player from, final Player to, final Kind kind, final Player against, final boolean mutual, final int turns) {
            this.from = from;
            this.to = to;
            this.kind = kind;
            this.against = against;
            this.mutual = mutual;
            this.turns = turns;
        }
    }

    /** What one AI player thinks of one other player. */
    private static final class Opinion {
        /** -100 (hate) to 100 (friend). */
        double feeling;
        /** The worst thing they did, the way it would be said out loud: "that 13-point hit", "my Sol Ring". */
        String why;
        double whyWeight;
        int favors;
        int truces;
        int lies;
        int lastHarm;
        double damageThisTurn;
        int damageTurn = -1;
        TableMemory.Record memory;
        /** Own turns this player still thinks twice before attacking them, after a threat or a bad conscience. */
        int wary;
        /** They threatened this player; and the turn it hurt them again after that, or -1. */
        boolean threatened;
        int provoked = -1;
        /** Threats that nothing came of. */
        int bluffs;
        int compliments;
        int forgiven;
        int lastWord = -1;

        void hurt(final double how, final String what, final int turn) {
            feeling = Math.max(-100, feeling - how);
            lastHarm = turn;
            if (what != null && how >= whyWeight * 0.8) {
                why = what;
                whyWeight = how;
            }
        }

        void please(final double how) {
            feeling = Math.min(100, feeling + how);
        }
    }

    private static final class Mind {
        final Persona persona;
        final Map<Player, Opinion> about = new LinkedHashMap<>();
        int lastLineTurn = -1;
        int lastOffer = -100;
        int plannedTurn = -1;
        final Map<String, Answer> given = new HashMap<>();

        Mind(final Persona persona) {
            this.persona = persona;
        }
    }

    private static final int RUNAWAY_LEAST = 350;
    /** What a promise not to attack takes off a player's score as a target: more than anything can add. */
    private static final int OUT_OF_BOUNDS = 1000000;
    private static final int TALK_KEPT = 40;

    private final Game game;
    private final Random random;
    private final Map<Player, Mind> minds = new LinkedHashMap<>();
    private final List<Promise> promises = new ArrayList<>();
    private final Map<Player, Player> lastHurtBy = new HashMap<>();
    private final Set<Player> gone = new HashSet<>();
    private final Map<Player, Player> killers = new HashMap<>();
    private final Deque<String> talk = new ArrayDeque<>();
    /** While somebody reacts to something: what is being said about it. */
    private List<String> listening;
    private Player turnOwner;
    private boolean saved;
    /** The one person at the table, who gets to see how the others feel; null when there are several or none. */
    private final Player person;
    /** What the AI players did to that person lately. */
    private final Map<Player, Deed> deeds = new HashMap<>();
    /** Who was running away with the game when last looked, for each AI player. */
    private final Map<Player, String> runawayKey = new HashMap<>();
    private final Map<Player, Player> runaway = new HashMap<>();
    private final Map<Player, Integer> runawayLead = new HashMap<>();

    private TablePolitics(final Game game) {
        this.game = game;
        this.random = new Random(game.getId() * 31L + game.getRegisteredPlayers().size() + System.nanoTime());
        for (final Player p : game.getRegisteredPlayers()) {
            if (p.getController() instanceof PlayerControllerAi && AiProfileUtil.getBoolProperty(p, AiProps.POLITICS)) {
                minds.put(p, new Mind(Persona.of(p)));
            }
        }
        for (final Map.Entry<Player, Mind> e : minds.entrySet()) {
            for (final Player other : game.getRegisteredPlayers()) {
                if (other.isOpponentOf(e.getKey())) {
                    e.getValue().about.put(other, firstImpression(e.getValue(), other));
                }
            }
        }
        turnOwner = game.getPhaseHandler().getPlayerTurn();
        Player one = null;
        int people = 0;
        for (final Player p : game.getRegisteredPlayers()) {
            if (!(p.getController() instanceof PlayerControllerAi)) {
                one = p;
                people++;
            }
        }
        person = people == 1 ? one : null;
    }

    /** Puts the right face on every portrait. */
    private void showSigns() {
        if (person == null) {
            return;
        }
        final Map<Integer, TableSigns.Sign> signs = new HashMap<>();
        for (final Player ai : partners(person)) {
            signs.put(ai.getId(), new TableSigns.Sign(TableSigns.moodOf(opinion(ai, person).feeling),
                    promise(ai, person, Kind.NO_ATTACK, null) != null, moodAbout(ai, person), whatTheyDid(ai)));
        }
        TableSigns.show(game.getId(), signs);
    }

    /** The politics of a game, or null when it has none: a duel, a copy of the game, switched off, nobody who takes part. */
    public static TablePolitics of(final Game game) {
        if (game == null || game.isSimulationCopy() || game.isGameOver() || game.getRegisteredPlayers().size() < 3) {
            return null;
        }
        final TablePolitics table;
        synchronized (game) {
            Object known = game.getTablePolitics();
            if (known == null) {
                final TablePolitics fresh = new TablePolitics(game);
                game.setTablePolitics(fresh);
                if (!fresh.minds.isEmpty()) {
                    game.subscribeToEvents(fresh);
                    fresh.introductions();
                    fresh.showSigns();
                }
                known = fresh;
            }
            table = (TablePolitics) known;
        }
        return table.minds.isEmpty() || !TableMemory.isPoliticsOn() ? null : table;
    }

    /** The same for one player: null as well when there is only one opponent left, since all deals are off then. */
    private static TablePolitics of(final Player ai) {
        if (ai == null || ai.getOpponents().size() < 2) {
            return null;
        }
        final TablePolitics table = of(ai.getGame());
        return table != null && table.minds.containsKey(ai) ? table : null;
    }

    // ---- what the AI asks when it decides ------------------------------------------------------------------------------

    /** Added to an opponent's score as somebody to attack. */
    public static int attackBonus(final Player ai, final Player opp) {
        final TablePolitics table = of(ai);
        return table == null ? 0 : table.bonus(ai, opp);
    }

    /** Whether the player gave its word to go after somebody: that is no time to count blockers. */
    public static boolean hasPromisedHelp(final Player ai) {
        final TablePolitics table = of(ai);
        return table != null && table.owesHelp(ai);
    }

    private synchronized boolean owesHelp(final Player ai) {
        return promise(ai, null, Kind.HELP, null) != null;
    }

    /** The opponent who runs away with the game in the eyes of this player, or null. */
    public static Player runawayFor(final Player ai) {
        final TablePolitics table = of(ai);
        return table == null ? null : table.runawaySafely(ai);
    }

    private synchronized Player runawaySafely(final Player ai) {
        return runaway(ai);
    }

    private synchronized int bonus(final Player ai, final Player opp) {
        final Opinion o = opinion(ai, opp);
        if (o == null) {
            return 0;
        }
        if (isOffLimits(ai, opp)) {
            return -OUT_OF_BOUNDS;
        }
        double sum = o.feeling < 0 ? -2.4 * o.feeling : -1.5 * o.feeling;
        if (opp == runaway(ai)) {
            sum += 160 + Math.min(240, runawayLead.getOrDefault(ai, 0) / 3); // the further ahead, the more it is everybody's problem
        }
        if (promise(ai, null, Kind.HELP, opp) != null) {
            sum += 500;
        } else if (o.wary > 0) {
            sum -= 220;
        }
        return (int) sum;
    }

    /** How much more, or less, than usual what an opponent has matters to this player, in percent, by the player's id. */
    public static Map<Integer, Integer> attention(final Player ai) {
        final TablePolitics table = of(ai);
        if (table == null) {
            return Map.of();
        }
        final Map<Integer, Integer> out = new HashMap<>();
        for (final Player opp : ai.getOpponents()) {
            out.put(opp.getId(), table.percent(ai, opp));
        }
        return out;
    }

    private synchronized int percent(final Player ai, final Player opp) {
        final Opinion o = opinion(ai, opp);
        if (o == null) {
            return 100;
        }
        double p = 100 - (o.feeling < 0 ? 0.35 : 0.2) * o.feeling;
        if (opp == runaway(ai)) {
            p += 25;
        }
        if (promise(ai, null, Kind.HELP, opp) != null) {
            p += 60;
        } else if (o.wary > 0) {
            p -= 25;
        }
        if (isPartner(ai, opp, runaway(ai))) {
            p -= 50; // no attack, and no robbery either
        }
        return (int) p;
    }

    /**
     * Whether there is a truce with this opponent that the player means to keep in every way: whoever shakes hands and takes the
     * other one's best creature in the same breath has not understood what was agreed. Somebody who runs away with the game is
     * no partner.
     */
    public static boolean isPartner(final Player ai, final Player opp) {
        final TablePolitics table = of(ai);
        return table != null && table.isPartner(ai, opp, table.runaway(ai));
    }

    private synchronized boolean isPartner(final Player ai, final Player opp, final Player ahead) {
        return opp != ahead && isOffLimits(ai, opp);
    }

    /** Whether the player gave its word not to attack this one, a planeswalker included, and means to keep it. */
    public static boolean isSpared(final Player ai, final GameEntity target) {
        final TablePolitics table = of(ai);
        final Player who = target instanceof Player ? (Player) target : target instanceof Card ? defenderOf((Card) target) : null;
        return table != null && who != null && table.isOffLimits(ai, who);
    }

    /** Takes back every attacker that was sent at somebody the player promised to leave alone. */
    public static void keepPromises(final Player ai, final Combat combat) {
        if (of(ai) == null) {
            return;
        }
        for (final Card c : new ArrayList<>(combat.getAttackers())) {
            if (ai.equals(c.getController()) && isSpared(ai, combat.getDefenderByAttacker(c))) {
                combat.removeFromCombat(c);
            }
        }
    }

    private static Player defenderOf(final Card c) {
        return c.isBattle() ? c.getProtectingPlayer() : c.getController();
    }

    private synchronized boolean isOffLimits(final Player ai, final Player opp) {
        return promise(ai, opp, Kind.NO_ATTACK, null) != null && !isTempted(ai, opp);
    }

    /** Whether breaking the promise is worth it to somebody of this character. The same answer all turn long. */
    private boolean isTempted(final Player ai, final Player opp) {
        final int unfaithful = 100 - minds.get(ai).persona.loyalty();
        if (unfaithful <= 0 || !game.getPhaseHandler().isPlayerTurn(ai)) {
            return false;
        }
        final boolean chance = power(ai) >= opp.getLife() || opp == runaway(ai);
        final int roll = new Random(game.getId() * 7919L + game.getPhaseHandler().getTurn() * 131L + ai.getId() * 17L + opp.getId()).nextInt(100);
        return chance && roll < unfaithful; // a promise is worth more than two points of damage, even to a liar
    }

    private static int power(final Player ai) {
        return ai.getCreaturesInPlay().stream().filter(c -> !c.isTapped() && !c.isSick()).mapToInt(Card::getNetCombatDamage).sum();
    }

    /** The opponent who is so far ahead that the others had better stop fighting each other, or null. */
    private Player runaway(final Player ai) {
        final PhaseHandler ph = game.getPhaseHandler();
        final String key = ph.getTurn() + "/" + ph.getPhase() + "/" + game.getCardsIn(ZoneType.Battlefield).size();
        if (key.equals(runawayKey.get(ai))) {
            return runaway.get(ai);
        }
        Player top = null;
        int first = 0;
        int second = 0;
        for (final Player p : game.getPlayers()) {
            final int t = TableView.threat(ai, p);
            if (top == null || t > first) {
                second = first;
                first = t;
                top = p;
            } else {
                second = Math.max(second, t);
            }
        }
        final Player ahead = top != null && top.isOpponentOf(ai) && first - second >= RUNAWAY_LEAST && first >= second * 1.35 ? top : null;
        runawayKey.put(ai, key);
        runaway.put(ai, ahead);
        runawayLead.put(ai, ahead == null ? 0 : first - second - RUNAWAY_LEAST);
        return ahead;
    }

    private Opinion opinion(final Player ai, final Player other) {
        final Mind mind = minds.get(ai);
        return mind == null ? null : mind.about.get(other);
    }

    /** A promise that still holds; null for {@code to} or {@code against} fits all. */
    private Promise promise(final Player from, final Player to, final Kind kind, final Player against) {
        for (final Promise p : promises) {
            if (p.from == from && p.kind == kind && (to == null || p.to == to) && (against == null || p.against == against)) {
                return p;
            }
        }
        return null;
    }

    // ---- asking for something ------------------------------------------------------------------------------------------

    /** Who can be asked for something: the AI players still in the game who take part in the politics. */
    public synchronized List<Player> partners(final Player asker) {
        final List<Player> out = new ArrayList<>();
        for (final Player p : minds.keySet()) {
            if (p.isInGame() && p.isOpponentOf(asker)) {
                out.add(p);
            }
        }
        return out;
    }

    /** Somebody asks an AI player for something. {@code against} is whom the help is against. */
    public synchronized Answer ask(final Player asker, final Player ai, final Request request, final Player against) {
        final Mind mind = minds.get(ai);
        final Opinion o = opinion(ai, asker);
        if (o == null || !ai.isInGame() || game.getPlayers().size() < 3) {
            return new Answer(false, "There is nobody left to make deals with.");
        }
        final PhaseHandler ph = game.getPhaseHandler();
        final String key = ph.getTurn() + "/" + asker.getId() + "/" + request + "/" + (against == null ? "" : against.getId());
        final Answer before = mind.given.get(key);
        if (before != null) {
            return new Answer(before.yes(), say(ai, When.SAME_ANSWER, asker, against, null) + (before.yes() ? " (Yes.)" : " (No.)"));
        }
        if (request != Request.HELP && promise(ai, asker, Kind.NO_ATTACK, null) != null) {
            return new Answer(true, "We already have a deal, remember?");
        }
        if (request != Request.HELP && ph.isPlayerTurn(ai) && ph.inCombat() && !ph.getCombat().getAttackersOf(asker).isEmpty()) {
            return new Answer(false, say(ai, When.TOO_LATE, asker, against, null));
        }
        final When refusal = refusal(mind, o, ai, asker, request, against);
        if (refusal == null) {
            grant(ai, asker, request, against, o);
        }
        final When reply = refusal != null ? refusal : request == Request.MERCY ? When.YES_MERCY : request == Request.HELP ? When.YES_HELP : When.YES_TRUCE;
        final Answer answer = new Answer(refusal == null, say(ai, reply, asker, against, o.why));
        mind.given.put(key, answer);
        showSigns();
        return answer;
    }

    /** Why the answer is no, or null when it is yes. */
    private When refusal(final Mind mind, final Opinion o, final Player ai, final Player asker, final Request request, final Player against) {
        final boolean far = asker == runaway(ai);
        final boolean ahead = far || asker == TableView.leader(ai) && TableView.threat(ai, asker) > TableView.threat(ai, ai) * 1.1;
        final int lies = o.lies + (o.memory == null ? 0 : Math.min(1, o.memory.theyBrokeTheirWord));
        double score = random.nextInt(31) - 15 - 20 * o.favors;
        When why = o.favors >= 2 ? When.NO_ENOUGH : When.NO;
        double worst = o.favors >= 2 ? 40 : 15;
        if (lies > 0) {
            score -= 38 * lies;
            why = When.NO_LIAR;
            worst = 38 * lies;
        }
        final double cold = -o.feeling * 0.45;
        score -= cold;
        if (cold > worst && o.why != null) {
            why = When.NO_GRUDGE;
            worst = cold;
        }
        final double lead = far ? 70 : ahead ? 25 : 0;
        score -= lead;
        if (lead > worst) {
            why = When.NO_LEADER;
        }
        switch (request) {
            case MERCY -> {
                score += mind.persona.mercy();
                final double left = asker.getLife() / (double) Math.max(1, asker.getStartingLife());
                if (left <= 0.5 && asker == ai.getWeakestOpponent()) {
                    score += 30;
                } else if (left > 0.75) {
                    score -= 15; // begging at 35 life
                }
                if (power(ai) >= asker.getLife()) {
                    score -= 20;
                }
            }
            case HELP -> {
                if (against == null || promise(ai, against, Kind.NO_ATTACK, null) != null) {
                    return When.NO_FRIEND;
                }
                score += 45 - 0.4 * opinion(ai, against).feeling;
                if (against == runaway(ai)) {
                    score += 45;
                } else if (against == TableView.leader(ai)) {
                    score += 25;
                } else if (against == ai.getWeakestOpponent() && against.getLife() < asker.getLife()) {
                    score -= 35;
                    if (why == When.NO) {
                        why = When.NO_HARMLESS;
                    }
                }
            }
            case TRUCE -> {
                // who keeps every word is glad to give it, and so is who does not mean it
                score += 42 + Math.max(0.1 * mind.persona.loyalty(), 0.15 * (100 - mind.persona.loyalty())) - 10 * o.truces;
                if (ai.getLife() <= ai.getStartingLife() / 2) {
                    score += 15;
                }
                if (power(asker) > power(ai)) {
                    score += 10; // peace with the bigger army is worth something
                }
                if (promise(ai, asker, Kind.HELP, null) != null) {
                    score += 15;
                }
            }
        }
        return score >= 50 ? null : why;
    }

    private void grant(final Player ai, final Player asker, final Request request, final Player against, final Opinion o) {
        final PhaseHandler ph = game.getPhaseHandler();
        final boolean attackStillToCome = ph.isPlayerTurn(ai) && ph.getPhase().isBefore(PhaseType.COMBAT_DECLARE_ATTACKERS);
        // what is promised in the middle of the AI's own turn, after its attack, is meant for the next one
        final int turns = ph.isPlayerTurn(ai) && !attackStillToCome ? 2 : 1;
        o.favors += request == Request.TRUCE ? 0 : 1;
        switch (request) {
            case MERCY -> promises.add(new Promise(ai, asker, Kind.NO_ATTACK, null, false, turns));
            case HELP -> promises.add(new Promise(ai, asker, Kind.HELP, against, false, turns + 1));
            case TRUCE -> truce(ai, asker, turns);
        }
    }

    private void truce(final Player ai, final Player other, final int turns) {
        final boolean theirAttackIsOver = game.getPhaseHandler().isPlayerTurn(other)
                && !game.getPhaseHandler().getPhase().isBefore(PhaseType.COMBAT_DECLARE_ATTACKERS);
        promises.removeIf(p -> p.kind == Kind.NO_ATTACK && (p.from == ai && p.to == other || p.from == other && p.to == ai));
        promises.add(new Promise(ai, other, Kind.NO_ATTACK, null, true, turns));
        promises.add(new Promise(other, ai, Kind.NO_ATTACK, null, true, theirAttackIsOver ? 2 : 1));
        final Opinion back = opinion(other, ai);
        if (back != null) {
            back.please(5);
        }
        final Opinion o = opinion(ai, other);
        if (o != null) {
            o.please(5);
            o.truces++;
        }
    }

    // ---- having a word with somebody -----------------------------------------------------------------------------------

    /** What an AI player did to the person at the screen that still wants an answer, or an empty text. */
    public synchronized String whatTheyDid(final Player ai) {
        final Deed deed = deeds.get(ai);
        return deed == null ? "" : deed.text;
    }

    /** The last thing an AI player said, or an empty text. */
    public synchronized String lastWordsOf(final Player ai) {
        String last = "";
        for (final String line : talk) {
            if (line.startsWith(ai.getName() + ": ")) {
                last = line;
            }
        }
        return last;
    }

    /** Whether the person already said something to this player this turn: more would only be noise. */
    public synchronized boolean hasSpokenTo(final Player asker, final Player ai) {
        final Opinion o = opinion(ai, asker);
        return o == null || o.lastWord == game.getPhaseHandler().getTurn();
    }

    /**
     * The person says what they think of an AI player, with everybody listening.
     *
     * @return what was said, one line each, and what came of it
     */
    public synchronized List<String> react(final Player asker, final Player ai, final Reaction reaction) {
        final Mind mind = minds.get(ai);
        final Opinion o = opinion(ai, asker);
        final int turn = game.getPhaseHandler().getTurn();
        if (o == null || !ai.isInGame() || o.lastWord == turn) {
            return List.of();
        }
        o.lastWord = turn;
        final boolean deed = deeds.remove(ai) != null;
        final List<String> heard = new ArrayList<>();
        listening = heard;
        record(asker.getName() + ": \"" + reaction.line.replace("{them}", ai.getName()) + "\"");
        final double grudge = mind.persona.grudge() / 100.0;
        final int luck = random.nextInt(31) - 15;
        String result = "";
        When reply = null;
        String why = o.why;
        switch (reaction) {
            case THREATEN -> {
                final int theirs = strength(asker);
                final boolean scary = theirs * 3 >= ai.getLife() || theirs > 0 && theirs >= strength(ai);
                final double score = (scary ? 75 : 25) - 25 * o.bluffs - 12 * (grudge - 1) + luck;
                o.threatened = true;
                o.provoked = -1;
                if (score >= 50) {
                    o.wary = Math.max(o.wary, 2);
                    o.feeling = Math.max(-100, o.feeling - 3);
                    reply = When.THREAT_WORKS;
                    result = ai.getName() + " will think twice about attacking you. If it happens anyway and you do nothing, the threat was empty.";
                } else {
                    o.hurt(6 * grudge, null, o.lastHarm);
                    reply = When.THREAT_FAILS;
                    result = ai.getName() + " isn't impressed.";
                }
            }
            case GUILT -> {
                if (o.feeling < -12 && o.why != null) {
                    reply = When.GUILT_NO;
                    result = "It didn't work: you started it.";
                } else {
                    final boolean ahead = asker == TableView.leader(ai) && TableView.threat(ai, asker) > TableView.threat(ai, ai) * 1.1;
                    final double score = 32 + 0.5 * mind.persona.mercy() + (asker == ai.getWeakestOpponent() ? 15 : 0) - (ahead ? 30 : 0) + luck;
                    if (deed && score >= 50) {
                        o.please(12);
                        o.wary = Math.max(o.wary, 1);
                        reply = When.GUILT_WORKS;
                        result = ai.getName() + " feels bad about it and will go easier on you.";
                    } else {
                        reply = When.GUILT_FAILS;
                        result = "It didn't work.";
                    }
                }
            }
            case FORGIVE -> {
                o.please((deed ? 9.0 : 3.0) / (1 + o.forgiven++));
                reply = When.FORGIVEN;
                for (final Player other : partners(asker)) {
                    if (other != ai) {
                        opinion(other, asker).please(1.5); // good company
                    }
                }
                result = ai.getName() + " likes you a little better.";
            }
            case CALL_OUT -> {
                o.hurt(6 * grudge, null, o.lastHarm);
                reply = When.CALLED_OUT;
            }
            case TAUNT -> {
                o.hurt(12 * grudge, "that big mouth of yours", o.lastHarm);
                o.wary = 0;
                reply = When.TAUNTED;
                result = ai.getName() + " is more likely to come after you now.";
            }
            case PRAISE -> {
                final boolean tooMuch = o.compliments >= 2;
                o.please(tooMuch ? 0 : 6.0 / (1 + o.compliments));
                o.compliments++;
                reply = tooMuch ? When.FLATTERED : When.PRAISED;
                result = tooMuch ? ai.getName() + " sees through it." : ai.getName() + " likes you a little better.";
            }
        }
        say(ai, reply, asker, null, why);
        if (reaction == Reaction.CALL_OUT) {
            result = callOut(asker, ai, deed);
        }
        listening = null;
        heard.add("");
        heard.add(result);
        showSigns();
        return heard;
    }

    /** The others make up their own mind about who the problem is. */
    private String callOut(final Player asker, final Player target, final boolean deed) {
        final List<String> with = new ArrayList<>();
        final List<String> against = new ArrayList<>();
        for (final Player other : partners(asker)) {
            if (other == target || !other.isOpponentOf(target)) {
                continue;
            }
            final Opinion me = opinion(other, asker);
            final Opinion them = opinion(other, target);
            double score = 25 + random.nextInt(21) - 10 + 0.4 * me.feeling - 0.8 * them.feeling + (deed ? 5 : -5);
            score += target == runaway(other) ? 50 : target == TableView.leader(other) ? 25 : 0;
            score -= asker == runaway(other) ? 60 : asker == TableView.leader(other) ? 25 : 0;
            if (promise(other, target, Kind.NO_ATTACK, null) != null) {
                score -= 20;
            }
            if (score >= 40) {
                them.hurt(12, null, them.lastHarm);
                with.add(other.getName());
                say(other, When.AGREE, asker, target, null);
            } else if (score < 15) {
                me.hurt(3, null, me.lastHarm);
                against.add(other.getName());
                say(other, When.TABLE_NO, asker, target, null);
            }
        }
        if (with.isEmpty()) {
            return against.isEmpty() ? "Nobody takes sides." : "The table doesn't buy it.";
        }
        return String.join(" and ", with) + (with.size() == 1 ? " is" : " are") + " more likely to go after " + target.getName() + " now.";
    }

    private static int strength(final Player p) {
        return p.getCreaturesInPlay().stream().mapToInt(Card::getNetCombatDamage).sum();
    }

    /** Something was done to the person at the screen: worth a word, and a test of whatever threat they made. */
    private void didToPerson(final Player from, final String text, final double weight, final double damage) {
        if (person == null || !minds.containsKey(from) || !from.isOpponentOf(person)) {
            return;
        }
        final int turn = game.getPhaseHandler().getTurn();
        final Deed deed = deeds.computeIfAbsent(from, k -> new Deed());
        if (damage > 0) {
            deed.damage = deed.turn == turn ? deed.damage + damage : damage;
        }
        final double now = damage > 0 ? 100.0 * deed.damage / Math.max(20, person.getStartingLife()) : weight;
        if (deed.text == null || deed.turn != turn || now >= deed.weight) {
            deed.text = damage > 0 ? "hit you for " + (int) deed.damage : text;
            deed.weight = now;
        }
        deed.turn = turn;
        final Opinion o = opinion(from, person);
        if (o != null && o.threatened && o.provoked < 0) {
            o.provoked = turn;
        }
    }

    /** The person's turn is over: were the threats worth anything? */
    private void checkThreats() {
        for (final Player ai : partners(person)) {
            final Opinion o = opinion(ai, person);
            if (o.threatened && o.provoked >= 0) {
                final boolean paidBack = o.lastHarm >= o.provoked;
                o.threatened = false;
                o.provoked = -1;
                o.bluffs = Math.max(0, o.bluffs + (paidBack ? -1 : 1));
                if (paidBack) {
                    o.wary = Math.max(o.wary, 1);
                } else {
                    o.wary = 0;
                }
                remark(ai, paidBack ? When.MEANT_IT : When.BLUFF, person, null, null, 100);
            }
        }
        deeds.clear();
    }

    /** At the start of its first main phase an AI that is in trouble may propose a truce to whoever could finish it. */
    public static void makeOffers(final Player ai) {
        final TablePolitics table = of(ai);
        if (table != null) {
            table.propose(ai);
        }
    }

    private void propose(final Player ai) {
        final Player to;
        final String offer;
        final int turn = game.getPhaseHandler().getTurn();
        synchronized (this) {
            final Mind mind = minds.get(ai);
            if (mind.plannedTurn == turn || turn - mind.lastOffer < 3 * game.getPlayers().size()) {
                return;
            }
            mind.plannedTurn = turn;
            Player danger = null;
            for (final Player opp : ai.getOpponents()) {
                if (danger == null || opp.getCreaturesInPlay().stream().mapToInt(Card::getNetCombatDamage).sum()
                        > danger.getCreaturesInPlay().stream().mapToInt(Card::getNetCombatDamage).sum()) {
                    danger = opp;
                }
            }
            if (danger == null || danger == runaway(ai) || promise(ai, danger, Kind.NO_ATTACK, null) != null
                    || promise(ai, null, Kind.HELP, danger) != null || opinion(ai, danger).feeling < -45) {
                return; // nobody makes peace with the one the whole table should be fighting
            }
            final int coming = danger.getCreaturesInPlay().stream().mapToInt(Card::getNetCombatDamage).sum();
            if (ai.getLife() > ai.getStartingLife() / 2 || coming * 3 < ai.getLife() || power(ai) >= danger.getLife()) {
                return; // no need to
            }
            mind.lastOffer = turn;
            to = danger;
            offer = say(ai, When.OFFER_TRUCE, to, null, null);
        }
        final boolean yes;
        if (minds.containsKey(to)) {
            yes = considerTruce(to, ai);
        } else if (to.getController() instanceof Negotiator) {
            yes = ((Negotiator) to.getController()).considerOffer(ai.getName(), offer); // not while holding the lock: a person takes their time
        } else {
            return;
        }
        synchronized (this) {
            if (yes) {
                truce(ai, to, 1);
            }
            say(ai, yes ? When.THANKS : When.REFUSED, to, null, null);
            showSigns();
        }
    }

    private synchronized boolean considerTruce(final Player ai, final Player asker) {
        final Opinion o = opinion(ai, asker);
        final When refusal = o == null ? When.NO : refusal(minds.get(ai), o, ai, asker, Request.TRUCE, null);
        say(ai, refusal == null ? When.YES_TRUCE : refusal, asker, null, o == null ? null : o.why);
        return refusal == null;
    }

    // ---- what happens at the table -------------------------------------------------------------------------------------

    @Subscribe
    public void onDamage(final GameEventPlayerDamaged ev) {
        quietly(() -> {
            final Player target = player(ev.target());
            final CardView source = ev.source();
            final Player from = source == null ? null : player(source.getController());
            if (target == null || from == null || from == target || ev.amount() <= 0) {
                return;
            }
            lastHurtBy.put(target, from);
            final double share = 100.0 * ev.amount() / Math.max(20, target.getStartingLife());
            final int turn = game.getPhaseHandler().getTurn();
            if (target == person) {
                didToPerson(from, null, 0, ev.amount());
            }
            final Opinion o = opinion(target, from);
            if (o != null) {
                if (o.damageTurn != turn) {
                    o.damageTurn = turn;
                    o.damageThisTurn = 0;
                }
                o.damageThisTurn += ev.amount();
                final double before = Math.min(45, 100.0 * (o.damageThisTurn - ev.amount()) / Math.max(20, target.getStartingLife()));
                final double now = Math.min(45, 100.0 * o.damageThisTurn / Math.max(20, target.getStartingLife()));
                resent(target, o, now - before, null, turn);
                final double whole = now * minds.get(target).persona.grudge() / 100.0;
                if (now >= 12 && whole >= o.whyWeight * 0.8) {
                    o.why = "that " + (int) o.damageThisTurn + "-point hit";
                    o.whyWeight = whole;
                }
                if (now >= 22 && target.getLife() > 0) {
                    hurtBy.put(target, from); // the life has not been taken off yet, and there may be more to come
                }
            }
            for (final Player other : minds.keySet()) {
                final Opinion about = opinion(other, from);
                final Opinion victim = opinion(other, target);
                if (about != null && victim != null && (victim.feeling < -20 || target == runaway(other))) {
                    about.please(Math.min(8, share * 0.25)); // the enemy of my enemy
                }
            }
        });
    }

    /** Who has just been hit hard, and by whom: worth a remark once it is clear that they are still there to make it. */
    private final Map<Player, Player> hurtBy = new HashMap<>();

    @Subscribe
    public void onLife(final GameEventPlayerLivesChanged ev) {
        quietly(() -> {
            final Player target = player(ev.player());
            final Player from = ev.newLives() < ev.oldLives() ? hurtBy.remove(target) : null;
            final Opinion o = from == null ? null : opinion(target, from);
            if (o != null && ev.newLives() > 0) {
                remark(target, When.HURT, from, null, "that " + (int) o.damageThisTurn + "-point hit", 100);
            }
        });
    }

    private void resent(final Player ai, final Opinion o, final double how, final String what, final int turn) {
        o.hurt(how * minds.get(ai).persona.grudge() / 100.0, what, turn);
    }

    /** What these do to something of another player's is not meant kindly. */
    private static final Set<ApiType> HOSTILE = EnumSet.of(ApiType.Destroy, ApiType.ChangeZone, ApiType.GainControl, ApiType.Counter,
            ApiType.DealDamage, ApiType.Fight, ApiType.Sacrifice, ApiType.Discard, ApiType.Debuff, ApiType.ExchangeControl);

    @Subscribe
    public void onCast(final GameEventSpellAbilityCast ev) {
        quietly(() -> {
            final SpellAbility sa = game.getStack().isEmpty() ? null : game.getStack().peekAbility();
            final Player from = sa == null ? null : sa.getActivatingPlayer();
            if (from == null) {
                return;
            }
            final Set<Player> told = new HashSet<>();
            countTheLosses(); // of the one before
            if (isForEverybody(sa)) {
                wiper = from;
                wiperCast = game.getPhaseHandler().getTurn();
                wipe = sa.getId();
                wiped = false;
                before.clear();
                for (final Card c : game.getCardsIn(ZoneType.Battlefield)) {
                    if (!c.isLand()) {
                        before.put(c, c.getController());
                    }
                }
            }
            for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
                if (!part.usesTargeting() || part.getApi() == null || !HOSTILE.contains(part.getApi())) {
                    continue;
                }
                for (final GameObject t : part.getTargets()) {
                    final Card what = t instanceof Card ? (Card) t : t instanceof SpellAbility ? ((SpellAbility) t).getHostCard() : null;
                    if (what == null) {
                        continue; // damage to a player is noticed when it is dealt
                    }
                    final Player victim = t instanceof SpellAbility ? ((SpellAbility) t).getActivatingPlayer()
                            : what.isInPlay() ? what.getController() : what.getOwner();
                    if (victim == person && victim != from) {
                        didToPerson(from, "went after your " + shortName(what), what.isCommander() ? 24 : 5 + 3 * what.getCMC(), 0);
                    }
                    final Opinion o = victim == from ? null : opinion(victim, from);
                    if (o == null) {
                        continue;
                    }
                    double worth = worth(what);
                    if (part.getApi() == ApiType.GainControl && part.getParamOrDefault("LoseControl", "").contains("EOT")) {
                        worth *= 0.4; // it comes back
                    }
                    resent(victim, o, worth, "my " + shortName(what), game.getPhaseHandler().getTurn());
                    if (worth >= 14 && told.add(victim)) {
                        remark(victim, When.MY_CARD, from, null, "my " + shortName(what), 70);
                    }
                }
            }
        });
    }

    private static double worth(final Card what) {
        return what.isCommander() ? 24 : what.isToken() ? 5 : Math.min(22, 5 + 3 * what.getCMC());
    }

    /** What takes permanents without pointing at any: board wipes, and "each opponent sacrifices a creature". */
    private static final Set<ApiType> WIPES = EnumSet.of(ApiType.DestroyAll, ApiType.ChangeZoneAll, ApiType.DamageAll, ApiType.PumpAll,
            ApiType.SacrificeAll, ApiType.Sacrifice, ApiType.RepeatEach, ApiType.PutCounterAll);

    /** Whose board wipe is on the way or has just happened, when it was cast, and what was in play before. */
    private Player wiper;
    private int wiperCast;
    private int wipe;
    private boolean wiped;
    private final Map<Card, Player> before = new HashMap<>();

    private static boolean isForEverybody(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != null && WIPES.contains(part.getApi()) && !part.usesTargeting()) {
                return true;
            }
        }
        return false;
    }

    @Subscribe
    public void onResolved(final GameEventSpellResolved ev) {
        wiped |= wiper != null && ev.spell() != null && ev.spell().getId() == wipe; // damage kills only after this
    }

    @Subscribe
    public void onPhase(final GameEventTurnPhase ev) {
        quietly(this::countTheLosses);
    }

    /** Who lost what to a board wipe, and holds it against whoever did it: less when it hit them as well. */
    private void countTheLosses() {
        if (!wiped || wiper == null) {
            return;
        }
        final Player from = wiper;
        final Map<Player, Double> lost = new LinkedHashMap<>();
        final Map<Player, Card> worst = new HashMap<>();
        final Set<Card> there = new HashSet<>(game.getCardsIn(ZoneType.Battlefield));
        for (final Map.Entry<Card, Player> e : before.entrySet()) {
            if (!there.contains(e.getKey())) {
                lost.merge(e.getValue(), worth(e.getKey()), Double::sum);
                worst.merge(e.getValue(), e.getKey(), (x, y) -> worth(x) >= worth(y) ? x : y);
            }
        }
        wiper = null;
        wiped = false;
        before.clear();
        final double own = lost.getOrDefault(from, 0.0);
        for (final Map.Entry<Player, Double> e : lost.entrySet()) {
            final Opinion o = e.getKey() == from ? null : opinion(e.getKey(), from);
            if (o == null || e.getValue() <= own) {
                continue; // fair enough
            }
            final Card what = worst.get(e.getKey());
            resent(e.getKey(), o, Math.min(30, own > 0 ? e.getValue() / 2 : e.getValue()), "my " + shortName(what), wiperCast);
            if (e.getValue() >= 14) {
                remark(e.getKey(), When.MY_CARD, from, null, "my " + shortName(what), 70);
            }
        }
    }

    @Subscribe
    public void onAttack(final GameEventAttackersDeclared ev) {
        quietly(() -> {
            final Player attacker = player(ev.player());
            if (attacker == null) {
                return;
            }
            final int turn = game.getPhaseHandler().getTurn();
            final Map<Player, Integer> attacked = new LinkedHashMap<>();
            for (final GameEntityView d : ev.attackersMap().keySet()) {
                final int count = ev.attackersMap().get(d).size();
                final Player who;
                if (d instanceof PlayerView) {
                    who = player((PlayerView) d);
                } else {
                    final Card c = d instanceof CardView ? game.findById(d.getId()) : null;
                    who = c == null ? null : defenderOf(c);
                    if (who != null && who == person && who != attacker) {
                        didToPerson(attacker, "attacked your " + shortName(c), Math.min(15, 4 * count), 0);
                    }
                    final Opinion o = who == attacker ? null : opinion(who, attacker);
                    if (o != null) {
                        resent(who, o, Math.min(15, 4 * count), "going after my " + shortName(c), turn);
                    }
                }
                if (who != null && who != attacker && count > 0) {
                    attacked.merge(who, count, Integer::sum);
                }
            }
            Player main = null;
            for (final Map.Entry<Player, Integer> e : attacked.entrySet()) {
                final Player who = e.getKey();
                final Promise broken = promise(attacker, who, Kind.NO_ATTACK, null);
                if (broken != null) {
                    breakPromise(broken);
                }
                if (main == null || e.getValue() > attacked.get(main)) {
                    main = who;
                }
            }
            final Opinion o = main == null ? null : opinion(attacker, main);
            if (o == null || minds.get(attacker).lastLineTurn == turn) {
                return;
            }
            if (promise(attacker, null, Kind.HELP, main) != null) {
                remark(attacker, When.ATTACK_AS_AGREED, main, null, null, 100);
            } else if (main == runaway(attacker)) {
                remark(attacker, When.ATTACK_LEADER, main, null, null, 60);
            } else if (o.feeling < -25 && o.why != null) {
                remark(attacker, When.ATTACK_GRUDGE, main, null, o.why, 75);
            }
        });
    }

    private void breakPromise(final Promise broken) {
        promises.remove(broken);
        final Player liar = broken.from;
        final Player victim = broken.to;
        if (minds.containsKey(liar)) {
            say(liar, When.I_BREAK_MY_WORD, victim, null, null);
        }
        if (victim == person) {
            didToPerson(liar, "broke a promise to you", 60, 0);
        }
        promises.removeIf(p -> p.from == victim && p.to == liar); // and nobody owes them anything any more
        final Opinion o = opinion(victim, liar);
        if (o != null) {
            o.lies++;
            resent(victim, o, 45, "that broken promise", game.getPhaseHandler().getTurn());
            say(victim, When.YOU_BREAK_YOUR_WORD, liar, null, null);
        }
        for (final Player other : minds.keySet()) {
            final Opinion about = other == victim || other == liar ? null : opinion(other, liar);
            if (about != null) {
                about.hurt(6, null, about.lastHarm); // everybody at the table saw that
            }
        }
    }

    @Subscribe
    public void onTurn(final GameEventTurnBegan ev) {
        quietly(() -> {
            lookForTheDead();
            final Player ended = turnOwner;
            turnOwner = player(ev.turnOwner());
            if (ended != null && ended == person) {
                checkThreats();
            }
            final Mind over = minds.get(ended);
            if (over != null) {
                for (final Opinion o : over.about.values()) {
                    o.wary = Math.max(0, o.wary - 1);
                }
            }
            // whatever was promised for the turn that is over has been kept
            for (final Promise p : new ArrayList<>(promises)) {
                if (p.from == ended && --p.turns <= 0) {
                    promises.remove(p);
                    final Opinion o = p.kind == Kind.NO_ATTACK && p.mutual ? opinion(p.to, p.from) : null;
                    if (o != null) {
                        o.please(6); // a kept word
                    }
                }
            }
            final Mind mind = minds.get(turnOwner);
            if (mind == null) {
                return;
            }
            mind.given.clear();
            final int round = Math.max(3, game.getPlayers().size());
            for (final Opinion o : mind.about.values()) {
                o.feeling *= o.feeling < 0 ? 0.9 : 0.95;
                o.whyWeight *= 0.9;
                if (ev.turnNumber() - o.lastHarm > 2 * round && ev.turnNumber() > 3 * round && o.feeling < 15) {
                    o.please(2);
                }
            }
        });
    }

    private void lookForTheDead() {
        for (final Player p : game.getRegisteredPlayers()) {
            if (!p.isInGame() && gone.add(p)) {
                final Player killer = lastHurtBy.get(p);
                promises.removeIf(x -> x.from == p || x.to == p || x.against == p);
                if (killer != null && killer != p) {
                    killers.put(p, killer);
                    if (minds.containsKey(killer) && killer.isInGame() && !game.isGameOver()) {
                        remark(killer, When.KNOCKOUT, p, null, null, 100);
                    }
                }
            }
        }
    }

    // ---- talking -------------------------------------------------------------------------------------------------------

    /** Says something now and then: as often as the character talks, and not twice in a turn. */
    private void remark(final Player ai, final When when, final Player you, final Player them, final String why, final int percent) {
        final Mind mind = minds.get(ai);
        final int turn = game.getPhaseHandler().getTurn();
        if (mind != null && mind.lastLineTurn != turn && random.nextInt(100) * 100 < percent * mind.persona.talk()) {
            mind.lastLineTurn = turn;
            say(ai, when, you, them, why);
        }
    }

    private String say(final Player ai, final When when, final Player you, final Player them, final String why) {
        final String text = Lines.pick(minds.get(ai).persona.voice(), when, random)
                .replace("{you}", you == null ? "" : you.getName()).replace("{them}", them == null ? "" : them.getName())
                .replace("{why}", why == null ? "that" : why).replace("{cmdr}", you == null ? "" : commander(you));
        final String first = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        final String line = ai.getName() + ": \"" + first + "\"";
        if (minds.get(ai).persona.talk() > 0 || isAnswer(when)) {
            record(line);
        }
        return first;
    }

    private String record(final String line) {
        if (listening != null) {
            listening.add(line);
        }
        talk.addLast(line);
        if (talk.size() > TALK_KEPT) {
            talk.removeFirst();
        }
        game.fireEvent(new GameEventAddLog(GameLogEntryType.TABLE_TALK, line));
        return line;
    }

    private static boolean isAnswer(final When when) {
        return when.compareTo(When.YES_MERCY) >= 0;
    }

    /** What was said lately, the newest last. */
    public synchronized List<String> recentTalk() {
        return new ArrayList<>(talk);
    }

    private static String commander(final Player p) {
        return p.getCommanders().isEmpty() ? "" : p.getCommanders().get(0).getName();
    }

    /** How everybody feels about a player, and which promises hold, for that player to read. */
    public synchronized List<String> moods(final Player about) {
        final List<String> out = new ArrayList<>();
        for (final Player ai : partners(about)) {
            out.add(ai.getName() + ": " + moodAbout(ai, about));
        }
        return out;
    }

    /** How one AI player feels about somebody, in a sentence or two. */
    public synchronized String moodAbout(final Player ai, final Player about) {
        final Opinion o = opinion(ai, about);
        if (o == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder(mood((int) o.feeling));
        if (o.feeling < -15 && o.why != null) {
            sb.append(" (").append(o.why).append(")");
        }
        if (promise(ai, about, Kind.NO_ATTACK, null) != null) {
            sb.append(promise(about, ai, Kind.NO_ATTACK, null) != null ? ". You have a truce" : ". Promised to leave you alone");
        }
        if (o.wary > 0 && promise(ai, about, Kind.NO_ATTACK, null) == null) {
            sb.append(". Thinks twice about attacking you");
        }
        final Promise help = promise(ai, about, Kind.HELP, null);
        if (help != null) {
            sb.append(". Promised to go after ").append(help.against.getName());
        }
        return sb.append(".").toString();
    }

    static String mood(final int feeling) {
        return feeling <= -60 ? "Wants you gone" : feeling <= -30 ? "Holds a grudge" : feeling <= -12 ? "A little annoyed"
                : feeling < 12 ? "Neutral" : feeling < 30 ? "Friendly" : "Likes you a lot";
    }

    // ---- earlier games -------------------------------------------------------------------------------------------------

    private static String nameOf(final Player p) {
        final String character = p.getController() instanceof PlayerControllerAi ? AiProfileUtil.getProperty(p, AiProps.POLITICS_CHARACTER) : "";
        return character.isEmpty() ? p.getName() : character;
    }

    private Opinion firstImpression(final Mind mind, final Player other) {
        final Opinion o = new Opinion();
        final boolean somebody = !(other.getController() instanceof PlayerControllerAi) || !AiProfileUtil.getProperty(other, AiProps.POLITICS_CHARACTER).isEmpty();
        if (mind.persona.isCharacter() && somebody) {
            o.memory = TableMemory.get(mind.persona.character(), nameOf(other));
            if (o.memory != null) {
                // old stories tip close decisions; they do not decide the new game
                o.feeling = Math.max(-25, Math.min(25, o.memory.feeling * 0.4));
                if (o.feeling < -5) {
                    o.why = "last time";
                    o.whyWeight = 5;
                }
            }
        }
        return o;
    }

    private void introductions() {
        for (final Map.Entry<Player, Mind> e : minds.entrySet()) {
            final Mind mind = e.getValue();
            if (!mind.persona.isCharacter() || mind.persona.talk() == 0) {
                continue;
            }
            Player to = null;
            When what = When.MEET;
            for (final Map.Entry<Player, Opinion> about : mind.about.entrySet()) {
                final TableMemory.Record r = about.getValue().memory;
                if (r == null) {
                    continue;
                }
                When w = When.REMATCH;
                try {
                    w = r.last.isEmpty() ? When.REMATCH : When.valueOf(r.last);
                } catch (final IllegalArgumentException x) {
                    // written by another version
                }
                if (r.commanderWins >= 2 && r.commander.equals(commander(about.getKey()))) {
                    w = When.SAME_COMMANDER;
                }
                final boolean person = !minds.containsKey(about.getKey());
                if (to == null || w.compareTo(what) > 0 && minds.containsKey(to) || person && minds.containsKey(to)) {
                    to = about.getKey(); // people first: they came to play against the characters
                    what = w;
                }
            }
            say(e.getKey(), what, to, null, null);
        }
    }

    @Subscribe
    public void onOutcome(final GameEventGameOutcome ev) {
        quietly(() -> {
            lookForTheDead();
            final GameOutcome outcome = game.getOutcome();
            if (saved || outcome == null) {
                return;
            }
            saved = true;
            Player winner = null;
            if (!outcome.isDraw() && outcome.getWinningPlayer() != null) {
                for (final Player p : game.getRegisteredPlayers()) {
                    if (p.getRegisteredPlayer() == outcome.getWinningPlayer()) {
                        winner = p;
                    }
                }
            }
            for (final Map.Entry<Player, Mind> e : minds.entrySet()) {
                final Persona persona = e.getValue().persona;
                if (!persona.isCharacter()) {
                    continue;
                }
                for (final Map.Entry<Player, Opinion> about : e.getValue().about.entrySet()) {
                    remember(e.getKey(), persona, about.getKey(), about.getValue(), winner);
                }
            }
            TableMemory.flush();
        });
    }

    private void remember(final Player me, final Persona persona, final Player other, final Opinion o, final Player winner) {
        final Mind mind = minds.get(other);
        if (mind != null && !mind.persona.isCharacter()) {
            return; // a random name that will not come back
        }
        final TableMemory.Record r = o.memory != null ? o.memory : new TableMemory.Record();
        r.games++;
        r.last = "";
        if (winner == me) {
            r.iWon++;
            r.last = When.BEAT_YOU.name();
        }
        if (winner == other) {
            r.theyWon++;
            r.last = When.LOST_TO_YOU.name();
            final String commander = TableMemory.clean(commander(other));
            r.commanderWins = commander.equals(r.commander) ? r.commanderWins + 1 : 1;
            r.commander = commander;
        }
        if (killers.get(other) == me) {
            r.iKilledThem++;
            r.last = When.I_KILLED_YOU.name();
        }
        if (killers.get(me) == other) {
            r.theyKilledMe++;
            o.hurt(12 * persona.grudge() / 100.0, null, 0);
            r.last = When.YOU_KILLED_ME.name();
        }
        if (o.lies > 0) {
            r.theyBrokeTheirWord += o.lies;
            r.last = When.YOU_BROKE_YOUR_WORD.name();
        }
        r.feeling = (int) Math.max(-100, Math.min(100, o.feeling));
        TableMemory.put(persona.character(), nameOfPast(other, mind), r);
    }

    /** The controllers are gone when the game is over. */
    private static String nameOfPast(final Player p, final Mind mind) {
        return mind != null && mind.persona.isCharacter() ? mind.persona.character() : p.getName();
    }

    // --------------------------------------------------------------------------------------------------------------------

    /** "Garruk", not "Garruk, Primal Hunter": that is how people talk about a legend. */
    private static String shortName(final Card c) {
        final String name = c.getName();
        final int comma = name.indexOf(',');
        return name.isEmpty() ? "creature" : comma > 0 ? name.substring(0, comma) : name;
    }

    private Player player(final PlayerView view) {
        if (view != null) {
            for (final Player p : game.getRegisteredPlayers()) {
                if (p.getId() == view.getId()) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Gossip must never stop a game. */
    private synchronized void quietly(final Runnable r) {
        try {
            if (TableMemory.isPoliticsOn()) {
                r.run();
                showSigns();
            }
        } catch (final RuntimeException e) {
            System.err.println("Table politics: " + e + (e.getStackTrace().length > 0 ? " at " + e.getStackTrace()[0] : ""));
        }
    }
}
