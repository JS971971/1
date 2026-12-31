package forge.gamemodes.nights;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import forge.LobbyPlayer;
import forge.ai.LobbyPlayerAi;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.gui.GuiBase;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.player.GamePlayerUtil;
import forge.util.FileUtil;
import forge.util.MyRandom;

/**
 * Commander Nights: a season with a regular group. Five characters, each with a deck of their own, a way to get on with others
 * and a memory of what was done to them (see forge.ai.politics), meet for eight nights and a final. Every night there are
 * three tables to choose from, with different guests, a house rule and something to go for. Afterwards everybody tunes their
 * deck: the rivals to what they lost to and, if the group is fine with it, towards a combo. There is no user interface in here.
 */
public final class CommanderNights {
    /** The five of the group, in the order they are listed. */
    public static final List<String> GROUP = List.of("Celthric", "Sutlin", "Augusta", "Garrick", "Mirelle");
    private static final int[] PLACE_POINTS = { 5, 3, 2, 1 };
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Season season;
    private static boolean loaded;
    private static File file;
    private static Season.Table tonight;
    private static int gameId = -1;
    private static NightLedger ledger;
    private static Runnable listener;
    /** The points of the last night, line by line, for the result screen. */
    private static List<String> lastTally = List.of();
    private static String lastHeadline = "";

    private CommanderNights() {
    }

    // ---- saving ------------------------------------------------------------------------------------------------------------

    private static File file() {
        return file == null ? new File(ForgeConstants.USER_DIR, "commander-nights.json") : file;
    }

    /** Where the season is kept, for tests; null for the usual place. */
    static synchronized void setFile(final File where) {
        file = where;
        loaded = false;
        season = null;
    }

    public static synchronized Season season() {
        if (!loaded) {
            loaded = true;
            try {
                if (file().exists()) {
                    season = GSON.fromJson(String.join("\n", FileUtil.readFile(file())), Season.class);
                    if (season != null && (season.you == null || season.rivals.size() < Season.GUESTS)) {
                        season = null;
                    }
                }
            } catch (final RuntimeException e) {
                System.err.println("Commander Nights: the season could not be read: " + e);
                file().renameTo(new File(file().getPath() + ".broken")); // not overwritten: somebody may want to repair it
            }
        }
        return season;
    }

    public static synchronized void save() {
        if (season == null) {
            return;
        }
        try {
            file().getAbsoluteFile().getParentFile().mkdirs();
            final File next = new File(file().getPath() + ".new");
            FileUtil.writeFile(next, List.of(GSON.toJson(season)));
            Files.move(next.toPath(), file().toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (final IOException | RuntimeException e) {
            System.err.println("Commander Nights: the season could not be saved: " + e);
        }
    }

    /** Called, on any thread, when something about the season has changed. */
    public static void setListener(final Runnable changed) {
        listener = changed;
    }

    private static void changed() {
        save();
        if (listener != null) {
            listener.run();
        }
    }

    // ---- a season ------------------------------------------------------------------------------------------------------------

    /** Why the deck cannot be played, or null. */
    public static String problemWith(final Deck deck) {
        if (deck == null) {
            return "Pick a deck first.";
        }
        return deck.getCommanders().isEmpty() ? "This deck has no commander." : DeckFormat.Commander.getDeckConformanceProblem(deck);
    }

    /** Starts a season with the deck; the champion of the one before comes back with the same deck. */
    public static synchronized Season start(final String yourName, final int avatar, final Deck deck, final RuleZero rule) {
        final Season before = season();
        final Random random = MyRandom.getRandom();
        final Season s = new Season();
        s.ruleZero = rule;
        s.you = new Season.Member();
        s.you.name = GROUP.contains(yourName) ? yourName + " (you)" : yourName;
        s.you.avatar = avatar;
        s.you.deck = DeckWorkshop.write(deck);
        s.you.commander = DeckWorkshop.commanderOf(deck);
        final Set<String> taken = new HashSet<>();
        deck.getCommanders().forEach(c -> taken.add(c.getName()));
        Season.Member champion = null;
        if (before != null) {
            s.hallOfFame.addAll(before.hallOfFame);
            s.number = before.number + 1;
            if (before.stage == Season.Stage.OVER && before.ruleZero == rule) {
                champion = before.standings().get(0);
            }
        }
        final int avatars = Math.max(1, GuiBase.getInterface() == null ? 1 : GuiBase.getInterface().getAvatarCount());
        for (int i = 0; i < GROUP.size(); i++) {
            final Season.Member m = new Season.Member();
            m.name = GROUP.get(i);
            m.character = m.name;
            m.avatar = (11 + 7 * i) % avatars; // always the same face
            final Season.Member old = before == null ? null : before.member(m.name);
            if (old != null) {
                m.avatar = old.avatar;
            }
            if (champion != null && champion.name.equals(m.name) && !taken.contains(champion.commander)) {
                m.deck = new ArrayList<>(champion.deck);
                m.plan = new ArrayList<>(champion.plan);
                m.planHave = champion.planHave;
                m.reigning = true;
            } else {
                final Deck theirs = DeckWorkshop.build(m.character, rule, taken, random);
                theirs.setName(m.name + "'s deck");
                m.deck = DeckWorkshop.write(theirs);
            }
            final Deck d = DeckWorkshop.read(m.deck);
            m.commander = DeckWorkshop.commanderOf(d);
            d.getCommanders().forEach(c -> taken.add(c.getName()));
            s.rivals.add(m);
        }
        season = s;
        loaded = true;
        s.tell("Season " + s.number + " begins. Rule zero: " + rule.title() + ". " + rule.text());
        for (final Season.Member m : s.rivals) {
            s.tell(m.name + (m.reigning ? " defends the title with " : " sits down with ") + m.commander + ".");
        }
        invite(s, random);
        changed();
        return s;
    }

    /** Three tables for the night: everybody at the first two or three, so that nobody can be avoided for long. */
    static void invite(final Season s, final Random random) {
        s.tables.clear();
        s.stage = Season.Stage.INVITATIONS;
        if (s.isFinal()) {
            final Season.Table t = new Season.Table();
            s.standings().stream().filter(m -> !m.isYou()).limit(Season.GUESTS).forEach(m -> t.guests.add(m.name));
            t.rule = HouseRule.NONE;
            t.goal = NightGoal.BOUNTY;
            t.target = t.guests.get(0);
            s.tables.add(t);
            return;
        }
        final List<HouseRule> rules = new ArrayList<>(List.of(HouseRule.values()));
        rules.remove(HouseRule.NONE);
        Collections.shuffle(rules, random);
        rules.add(random.nextInt(3), HouseRule.NONE); // one table where they just play
        final List<NightGoal> goals = new ArrayList<>(List.of(NightGoal.values()));
        Collections.shuffle(goals, random);
        final Set<Set<String>> seen = new HashSet<>();
        while (s.tables.size() < 3) {
            final List<String> names = new ArrayList<>();
            s.rivals.forEach(m -> names.add(m.name));
            Collections.shuffle(names, random);
            final Season.Table t = new Season.Table();
            t.guests.addAll(names.subList(0, Season.GUESTS));
            if (!seen.add(new HashSet<>(t.guests))) {
                continue;
            }
            t.rule = rules.get(s.tables.size());
            t.goal = goals.get(s.tables.size());
            if (t.goal.needsTarget()) {
                t.target = t.guests.stream().max(java.util.Comparator.comparingInt(n -> s.member(n).points)).orElse(t.guests.get(0));
            }
            s.tables.add(t);
        }
    }

    // ---- a night -------------------------------------------------------------------------------------------------------------

    /** The four players of a table, the person first. */
    static List<RegisteredPlayer> seats(final Season s, final Season.Table t, final LobbyPlayer you) {
        final List<RegisteredPlayer> players = new ArrayList<>();
        final List<Season.Member> members = new ArrayList<>(List.of(s.you));
        t.guests.forEach(n -> members.add(s.member(n)));
        for (final Season.Member m : members) {
            final RegisteredPlayer rp = RegisteredPlayer.forCommander(DeckWorkshop.read(m.deck));
            if (m.isYou()) {
                rp.setPlayer(you);
            } else {
                final LobbyPlayer ai = GamePlayerUtil.createAiPlayer(m.name, m.avatar, m.character);
                if (ai instanceof LobbyPlayerAi lobby) {
                    lobby.setComboFromTurn(s.ruleZero.comboFromTurn());
                }
                rp.setPlayer(ai);
            }
            rp.setTeamNumber(-1);
            if (t.rule.life() > 0) {
                rp.setStartingLife(t.rule.life());
            }
            final PaperCard rule = t.rule.card();
            if (rule != null) {
                rp.addExtraCardsInCommandZone(List.of(rule));
            }
            players.add(rp);
        }
        return players;
    }

    /** Sits down at the table. */
    public static void play(final Season.Table t) {
        final Season s = season();
        if (s == null || s.stage != Season.Stage.INVITATIONS) {
            return;
        }
        final LobbyPlayer you = GamePlayerUtil.getGuiPlayer();
        you.setName(s.you.name);
        you.setAvatarIndex(s.you.avatar);
        final List<RegisteredPlayer> players = seats(s, t, you);
        final GameRules rules = HostedMatch.getDefaultRules(GameType.Commander);
        rules.setGamesPerMatch(1);
        tonight = t;
        ledger = null;
        final HostedMatch hosted = GuiBase.getInterface().hostMatch();
        hosted.setStartGameHook(() -> {
            gameId = hosted.getGame().getId();
            ledger = new NightLedger(hosted.getGame());
        });
        hosted.setEndGameHook(CommanderNights::matchOver);
        hosted.startMatch(rules, EnumSet.of(GameType.Commander), players, players.get(0), GuiBase.getInterface().getNewGuiGame());
    }

    /** Counts the points of the game that just ended. The result screen and the end of the match both ask; the first one counts. */
    public static synchronized void matchOver() {
        if (ledger != null) {
            final NightReport report = ledger.report();
            ledger = null;
            finish(report);
        }
    }

    /** Whether this game is (or was, a moment ago) a night of the season. */
    public static boolean isNight(final int id) {
        return id == gameId;
    }

    /** Who won the night, for the result screen. */
    public static String lastHeadline() {
        return lastHeadline;
    }

    public static List<String> lastTally() {
        return lastTally;
    }

    private static void finish(final NightReport report) {
        final Season s = season();
        if (s != null && tonight != null) {
            settle(s, tonight, report, MyRandom.getRandom());
            tonight = null;
            changed();
        }
    }

    /** Points, stories, and what everybody does with their deck afterwards. */
    static void settle(final Season s, final Season.Table t, final NightReport report, final Random random) {
        final int factor = s.isFinal() ? 2 : 1;
        final List<String> tally = new ArrayList<>();
        for (final NightReport.Seat seat : report.seats) {
            final Season.Member m = s.member(seat.name);
            if (m == null) {
                continue;
            }
            final int place = PLACE_POINTS[Math.min(PLACE_POINTS.length, Math.max(1, seat.place)) - 1];
            final int knockouts = report.knockouts(m.name);
            int points = place + knockouts;
            String how = ordinal(seat.place) + " place " + place + (knockouts > 0 ? ", knockouts " + knockouts : "");
            if (m.isYou() && t.goal.reachedBy(report, seat, t.target)) {
                points += t.goal.points();
                how += ", " + t.goal.title() + " " + t.goal.points();
            }
            m.points += points * factor;
            m.knockouts += knockouts;
            m.nightsPlayed++;
            m.wins += seat.place == 1 ? 1 : 0;
            tally.add(m.name + ": +" + points * factor + " (" + how + (factor > 1 ? ", all of it twice" : "") + ")");
        }
        final NightReport.Seat winner = report.winner();
        if (winner != null) {
            final Season.Member w = s.member(winner.name);
            s.tell((s.isFinal() ? "The final" : "Night " + s.night) + " (" + t.rule.title() + "): " + winner.name + " wins with "
                    + (w == null ? "?" : w.commander) + (report.comboFinish ? ", with a combo nobody could answer" : "") + ", turn " + report.rounds + ".");
        }
        for (final NightReport.Seat seat : report.seats) {
            if (!seat.knockedOutBy.isEmpty() && (seat.knockedOutBy.equals(s.you.name) || seat.name.equals(s.you.name))) {
                s.tell(seat.knockedOutBy + " knocked " + seat.name + " out" + (seat.commanderDamage ? " with commander damage" : "") + ".");
            }
        }
        // the two who were not at the table played somewhere else
        for (final Season.Member m : s.rivals) {
            if (report.seat(m.name) == null && !s.isFinal()) {
                final int points = 1 + random.nextInt(4) + (m.planHave > 0 && m.planHave == m.plan.size() ? 1 : 0);
                m.points += points;
                tally.add(m.name + ": +" + points + " (played at another table)");
            }
        }
        lastTally = tally;
        lastHeadline = winner == null ? "Nobody wins" : winner.name.equals(s.you.name) ? "You win " + (s.isFinal() ? "the final!" : "the night!")
                : winner.name + " wins " + (s.isFinal() ? "the final" : "the night");
        if (s.isFinal()) {
            final Season.Member champion = s.standings().get(0);
            s.stage = Season.Stage.OVER;
            s.tables.clear();
            s.hallOfFame.add(0, "Season " + s.number + ": " + champion.name + " with " + champion.commander + ", " + champion.points + " points");
            s.tell(champion.name + " wins season " + s.number + " with " + champion.points + " points!");
            return;
        }
        for (final Season.Member m : s.rivals) {
            final NightReport.Seat seat = report.seat(m.name);
            final int before = m.planHave;
            // who lost has more to think about
            DeckWorkshop.tune(s, m, seat == null ? null : report, seat == null ? 1 : seat.place == 1 ? 1 : 3, random);
            if (m.planHave > before && !m.plan.isEmpty()) {
                final String piece = m.lastChanges.isEmpty() ? "" : m.lastChanges.get(0);
                if (m.plan.contains(piece)) {
                    s.tell(rumour(m, piece, random));
                }
            } else if (!m.lastChanges.isEmpty() && random.nextInt(3) == 0) {
                s.tell(m.name + " has been seen sleeving up " + m.lastChanges.get(0) + ".");
            }
        }
        final boolean won = winner != null && winner.name.equals(s.you.name);
        s.offers = new ArrayList<>(DeckWorkshop.offers(s, report, won ? 5 : 4, random));
        s.picks = won ? 2 : 1;
        s.stage = Season.Stage.SPOILS;
        s.tables.clear();
    }

    private static String rumour(final Season.Member m, final String piece, final Random random) {
        switch (random.nextInt(4)) {
            case 0: return "Rumour: " + m.name + " traded half a binder for " + piece + ".";
            case 1: return "Rumour: " + m.name + " was asking around for " + piece + " and will not say why.";
            case 2: return "Rumour: there is " + article(piece) + " in " + m.name + "'s deck now. It does not fit the rest of it at all.";
            default: return "Rumour: " + m.name + " has been practising alone, with " + piece + " on the table.";
        }
    }

    private static String article(final String name) {
        return ("AEIOU".indexOf(name.charAt(0)) >= 0 ? "an " : "a ") + name;
    }

    public static String ordinal(final int n) {
        return n == 1 ? "1st" : n == 2 ? "2nd" : n == 3 ? "3rd" : n + "th";
    }

    // ---- between two nights ----------------------------------------------------------------------------------------------------

    /** The cards of your deck, those it misses least first. */
    public static List<PaperCard> yourCuts() {
        return DeckWorkshop.cuts(DeckWorkshop.read(season().you.deck), season().you.lastChanges.stream().limit(8).collect(Collectors.toList()));
    }

    public static Deck yourDeck() {
        return DeckWorkshop.read(season().you.deck);
    }

    /** Takes an offered card into the deck in place of another. */
    public static synchronized void take(final Season.Offer offer, final String instead) {
        final Season s = season();
        if (s == null || s.stage != Season.Stage.SPOILS || s.picks < 1 || !s.offers.remove(offer)) {
            return;
        }
        final Deck deck = DeckWorkshop.read(s.you.deck);
        DeckWorkshop.swap(deck, instead, DeckWorkshop.card(offer.card));
        s.you.deck = DeckWorkshop.write(deck);
        s.you.lastChanges.add(0, offer.card);
        s.tell("You put " + offer.card + " in for " + instead + ".");
        s.picks--;
        if (s.picks < 1 || s.offers.isEmpty()) {
            nextNight(s);
        }
        changed();
    }

    /** Leaves what is left of the offers. */
    public static synchronized void skip() {
        final Season s = season();
        if (s != null && s.stage == Season.Stage.SPOILS) {
            nextNight(s);
            changed();
        }
    }

    private static void nextNight(final Season s) {
        s.offers.clear();
        s.picks = 0;
        s.night++;
        invite(s, MyRandom.getRandom());
        if (s.isFinal()) {
            s.tell("The final is on: the three best of the others wait for you, and everything counts twice.");
        }
    }

    /** Puts another version of the deck in, with the same commander: the deck editor is open to everybody between two nights. */
    public static synchronized String replaceDeck(final Deck deck) {
        final String problem = problemWith(deck);
        if (problem != null) {
            return problem;
        }
        final Season s = season();
        if (!DeckWorkshop.commanderOf(deck).equals(s.you.commander)) {
            return "The commander stays the same for the whole season.";
        }
        s.you.deck = DeckWorkshop.write(deck);
        changed();
        return null;
    }
}
