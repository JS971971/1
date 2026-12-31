package forge.gamemodes.nights;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import forge.LobbyPlayer;
import forge.ai.AITest;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameLogEntry;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.model.FModel;
import forge.player.GamePlayerUtil;

/** Not a test: whole nights, AI against AI, with decks that have a combo in them. {@code NightsSoak <games> <seed>} */
public class NightsSoak extends AITest {
    public static void main(final String[] args) throws Exception {
        final NightsSoak soak = new NightsSoak();
        soak.initializeModel();
        CommanderNights.setFile(File.createTempFile("soak", ".json"));
        final int games = Integer.parseInt(args[0]);
        final Random random = new Random(Long.parseLong(args[1]));
        forge.util.MyRandom.setRandom(random);
        final List<Deck> precons = new ArrayList<>();
        FModel.getDecks().getCommanderPrecons().forEach(d -> {
            if (CommanderNights.problemWith(d) == null) {
                precons.add(d);
            }
        });
        for (int g = 0; g < games; g++) {
            final Season s = CommanderNights.start("Tester", 0, precons.get(random.nextInt(precons.size())), RuleZero.NO_HOLDS_BARRED);
            for (int i = 0; i < 5; i++) {
                s.rivals.forEach(m -> DeckWorkshop.tune(s, m, null, 4, random));
            }
            final Season.Table t = s.tables.get(0);
            final LobbyPlayer you = GamePlayerUtil.createAiPlayer("Tester", 0, "Pod Balanced");
            final List<RegisteredPlayer> seats = CommanderNights.seats(s, t, you);
            final Match match = new Match(new GameRules(GameType.Commander), seats, "Night");
            final Game game = match.createGame();
            game.AI_FLAT_MONTE_CARLO = true;
            game.AI_TIMEOUT = 5;
            final String strength = System.getProperty("soak.ai", ""); // lite or strong: the levels of the Android app
            game.AI_FLAT_MONTE_CARLO_LITE = !strength.isEmpty();
            game.AI_FLAT_MONTE_CARLO_STRONG = "strong".equals(strength);
            game.AI_FLAT_MONTE_CARLO_MAX = "max".equals(strength);
            forge.ai.simulation.FlatMonteCarloStats.reset();
            final NightLedger[] ledger = new NightLedger[1];
            final long start = System.currentTimeMillis();
            final Thread run = new Thread(() -> {
                try {
                    match.startGame(game, () -> ledger[0] = new NightLedger(game));
                } catch (final Throwable e) {
                    System.out.println("SOAK CRASH " + e);
                    e.printStackTrace(System.out);
                }
            }, "Game soak");
            run.setDaemon(true);
            run.start();
            run.join(900000);
            final String state = run.isAlive() ? "STILL RUNNING" : "over";
            final NightReport r = ledger[0].report();
            System.out.println("SOAK game " + g + " " + t.rule + " " + state + " " + (System.currentTimeMillis() - start) / 1000 + "s, rounds " + r.rounds + ", combo finish "
                    + r.comboFinish + ", " + r.seats.stream().map(x -> x.name + ":" + x.life + (x.knockedOutBy.isEmpty() ? "" : " by " + x.knockedOutBy)).toList());
            System.out.println("SOAK stats " + strength + " " + forge.ai.simulation.FlatMonteCarloStats.summary());
            t.guests.forEach(n -> System.out.println("SOAK    " + n + " " + s.member(n).commander + " " + s.member(n).plan + " " + s.member(n).planHave));
            final List<GameLogEntry> log = new ArrayList<>(game.getGameLog().getLogEntries(null));
            java.util.Collections.reverse(log);
            final StringBuilder sb = new StringBuilder();
            log.forEach(e -> sb.append(e).append('\n'));
            java.nio.file.Files.writeString(new File("/tmp/soak-" + args[1] + "-" + g + ".log").toPath(), sb);
            if (run.isAlive()) {
                break;
            }
        }
        System.exit(0);
    }
}
